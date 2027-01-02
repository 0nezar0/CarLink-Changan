// Adapted from Open Headunit (AGPL-3.0), upstream commit 2b223f12fedef6498996c09b33b2d2bf1cc87739.
// See docs/AUTOKIT_TRIAL.md and docs/licenses/Open-Headunit-AGPL-3.0.txt.
package com.carlink.core.autokit

import android.os.SystemClock
import com.andrerinas.openheadunit.aap.protocol.Channel
import com.carlink.core.autokit.CarPlayBoxLinkSession.Action
import com.carlink.core.autokit.CarPlayBoxLinkSession.Event
import com.carlink.core.autokit.CarPlayBoxLinkSession.Phase
import com.carlink.core.diagnostics.EventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs one CarPlay box session: reads frames, feeds [CarPlayBoxLinkSession] and runs its actions.
 * Rules live in the pure objects; this class holds the I/O and the session's fields.
 */
class CarPlayBoxManager(
    private val scope: CoroutineScope,
    private val videoSink: BoxVideoSink,
    private val audioSink: BoxAudioSink,
    private val mic: BoxMic,
    private val aaSessionLive: () -> Boolean,
    private val displaySize: () -> Pair<Int, Int>,
    private val densityDpi: () -> Int,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val tickMs: Long = 250L,
    private val requestedFps: Int = 30,
    /** CarLink 10179: the Calls level (dB) from CarLink's settings, read at each session start. */
    private val callLevelDb: () -> Int = { 0 },
    /** CarLink 10179: the Microphone level (dB) from CarLink's settings, read at each session start. */
    private val micGainDb: () -> Int = { 0 },
    /** CarLink 10186: the CarPlay size (screen width in mm) to send this session, null for none. */
    private val carPlayWidthMm: () -> Int? = { null },
    private val nightModeChosen: () -> Int? = { null }, // CarLink 10188: command 16/17, null for automatic
    /** Optional explicit custom icon, already bounded/normalized and deduplicated by the Activity. */
    private val carPlayLogoPng: () -> ByteArray? = { null },
) {

    private val lifecycleLock = Any()
    private val reducerLock = Any()
    private val writeLock = java.util.concurrent.locks.ReentrantLock(true)
    private val skippedMic = java.util.concurrent.atomic.AtomicInteger()

    @Volatile private var connection: AutoKitUsbTransport? = null
    @Volatile private var live = false
    private var tickJob: Job? = null
    private var linkState = CarPlayBoxLinkSession.State()
    private var decoder = CarPlayBoxFrameCodec.Decoder()
    private val commandCounts = HashMap<Int, Int>()
    private val audioDecodeTypes = HashMap<Int, Int>()
    private val audioCommandCounts = HashMap<Int, Int>()
    private val settingsCounts = HashMap<Int, Int>()
    private val carPlayFrames = AutoKitCarPlayFrames() // CarLink 10181
    @Volatile private var boxStreaming = false // CarLink 10190: the box sent its video setup this session
    private val micGate = AutoKitMicGate() // CarLink 10184
    @Volatile private var micHeldLogged = false
    private val callAudio = AutoKitCallAudioReport() // CarLink 10177: diagnostic only
    private val micFormat = AutoKitMicFormat() // CarLink 10178: the format the box asks for
    @Volatile private var callLevel = AutoKitCallLevel(0) // CarLink 10179
    @Volatile private var micGain: ((ByteArray, Int, Int) -> Unit)? = null // CarLink 10179
    private var micGainLevel = 0
    @Volatile private var micOn = false
    private var encryptedLogged = false
    private var lastVideoSize: Pair<Int, Int>? = null
    private var streamCodec = AutoKitVideoCodec.AVC
    @Volatile private var touchFlags = 2
    @Volatile private var keyframeReason = "requested"
    private var readerThread: Thread? = null
    @Volatile private var failureScheduled = false

    private val phaseFlow = MutableStateFlow<Phase>(Phase.Idle)
    val state: StateFlow<Phase> get() = phaseFlow
    private val boxVersionFlow = MutableStateFlow<String?>(null)
    /** CarLink 10175: the box's software version, once it sends it. */
    val boxVersion: StateFlow<String?> get() = boxVersionFlow
    private val boxDetailsFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    /** CarLink 10186: the box's model, hardware version and type, for Settings' Box information. */
    val boxDetails: StateFlow<Map<String, String>> get() = boxDetailsFlow
    private val videoSizeFlow = MutableStateFlow<Pair<Int, Int>?>(null)
    val videoSize: StateFlow<Pair<Int, Int>?> get() = videoSizeFlow
    private val phoneTypeFlow = MutableStateFlow<Int?>(null)
    /** The phone type of the box's last Plugged frame (3 CarPlay, 5 Android Auto); null before one. */
    val phoneType: StateFlow<Int?> get() = phoneTypeFlow
    private val boxBtNameFlow = MutableStateFlow<String?>(null)
    /** The name a wireless box shows to phones over Bluetooth, once the box has sent it. */
    val boxBtName: StateFlow<String?> get() = boxBtNameFlow
    private val hostUiRequestsFlow = MutableStateFlow(0)
    /** Incremented when the user taps the OEM "Return to Car" icon inside CarPlay on the dongle. */
    val hostUiRequests: StateFlow<Int> get() = hostUiRequestsFlow

    val isLive: Boolean get() = live

    /** Set by a user exit; only [onBoxDetached] clears it, so the box is not reopened until it leaves the bus. */
    @Volatile var boxUserExited = false
        private set

    /** False, with nothing written, while a session is live or the arbiter refuses. */
    fun start(label: String, connection: AutoKitUsbTransport): Boolean {
        synchronized(lifecycleLock) {
            if (live) {
                log("CarPlayBoxManager: start refused, a session is live")
                return false
            }
            if (aaSessionLive()) return false
            live = true
            this.connection = connection
            synchronized(reducerLock) { linkState = CarPlayBoxLinkSession.State() }
            decoder = CarPlayBoxFrameCodec.Decoder()
            commandCounts.clear()
            audioDecodeTypes.clear()
            audioCommandCounts.clear()
            settingsCounts.clear()
            carPlayFrames.reset()
            boxStreaming = false // CarLink 10190
            micGate.reset()
            micHeldLogged = false
            callAudio.reset()
            micFormat.reset()
            callLevel = AutoKitCallLevel(runCatching { callLevelDb() }.getOrDefault(0))
            micGainLevel = runCatching { micGainDb() }.getOrDefault(0)
            micGain = com.carlink.core.settings.AudioLevels.pcmGain(micGainLevel)
            micOn = false
            encryptedLogged = false
            failureScheduled = false
            streamCodec = AutoKitVideoCodec.AVC
            lastVideoSize = null
            videoSizeFlow.value = null
            phoneTypeFlow.value = null
            boxBtNameFlow.value = null
            touchFlags = 2
            phaseFlow.value = Phase.Idle
        }
        log("CarPlayBox: session start on $label")
        if (callLevel.db != 0) log("CarPlayBox: call level ${callLevel.db}dB on the caller's voice")
        if (micGainLevel != 0) log("CarPlayBox: microphone level ${micGainLevel}dB")
        videoSink.hookKeyframeRequests { reason -> requestKeyframe(reason) }
        audioSink.open()
        scope.launch(Dispatchers.IO) {
            val opened = try { connection.connect() } catch (e: Exception) { log("CarPlayBox: USB open exception " + e.javaClass.simpleName); false }
            if (!opened) {
                stop("open failed")
                return@launch
            }
            if (!live) { connection.disconnect(); return@launch }
            feed(Event.Started)
            if (!live) { connection.disconnect(); return@launch }
            startReader(connection)
            tickJob = scope.launch { while (isActive) { delay(tickMs); feed(Event.Tick); carPlayFrameTick() } }
            if (!live) tickJob?.cancel()
        }
        return true
    }

    /** The one end path: unplug, user exit, a read error and a reducer End all come here. */
    fun stop(reason: String) {
        val closing: AutoKitUsbTransport?
        synchronized(lifecycleLock) {
            if (!live) return
            live = false
            closing = connection
            connection = null
            if (reason == "user exit") boxUserExited = true
        }
        synchronized(reducerLock) {
            if (linkState.phase !is Phase.Ended) linkState = linkState.copy(phase = Phase.Ended(reason))
        }
        tickJob?.cancel()
        tickJob = null
        closing?.disconnect()
        try {
            if (micOn) { micOn = false; mic.stop(); log("CarPlayBox: microphone off") }
            videoSink.unhookKeyframeRequests()
            audioSink.close()
            videoSink.stop("CarPlay box ended")
        } catch (e: Exception) {
            log("CarPlayBox: cleanup failed: " + e.javaClass.simpleName)
        }
        log("CarPlayBox: link lost ($reason)")
        phaseFlow.value = Phase.Ended(reason)
    }

    /** The box left the bus; it may be opened again when it returns. */
    fun onBoxDetached() {
        boxUserExited = false
    }

    fun onSurfaceReady(width: Int, height: Int) {
        log("CarPlayBox: surface ready ${width}x$height")
        keyframeReason = "surface ready"
        feed(Event.SurfaceReady)
    }

    fun sendTouch(action: Int, touch: CarPlayBoxTouchScaler.BoxTouch) {
        if (!live) return
        send(CarPlayBoxMessages.touch(action, touch.x, touch.y, touchFlags))
    }

    private val keyGuard = AutoKitKeyGuard() // CarLink 10174: one wheel press arrives by two paths

    /** A key delivered by the dedicated AutoKit screen. */
    fun sendKey(logicalCode: Int, isPress: Boolean) {
        if (!live) return
        val n = AutoKitKeys.commandFor(logicalCode, isPress) ?: return
        if (!keyGuard.allow(n, clock())) { log("CarPlayBox: key $logicalCode same press, not sent again"); return } // CarLink 10174
        log("CarPlayBox: TX key $logicalCode -> command $n")
        send(CarPlayBoxMessages.command(n))
    }

    /** CarLink 10188: day/night for CarPlay through the box (AutoKitNightMode), mid-session. */
    fun setNightMode(mode: Int) {
        if (!live) return
        val n = AutoKitNightMode.command(mode)
        if (n != null) { log("CarPlayBox: TX night mode command $n"); send(CarPlayBoxMessages.command(n)) }
        else { log("CarPlayBox: TX night mode 2 (automatic)"); send(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO)) }
    }

    /**
     * CarLink 10191: the driver's "Apply now" for the size. The box gives the phone its size only when its own
     * session starts, which a reconnect does not do (owner: only turning the screen off and on applied it). The
     * box restarts (about 10-15 s) and attaches again, and the new session carries the new size. Sent only on
     * the driver's press, never by CarLink itself.
     */
    fun restartBox(): Boolean {
        if (!live) return false
        log("CarPlayBox: TX box restart (the driver's Apply now)")
        return send(CarPlayBoxMessages.reboot())
    }

    private fun requestKeyframe(reason: String) {
        keyframeReason = reason
        feed(Event.DecoderAskedKeyframe)
    }

    private fun startReader(conn: AutoKitUsbTransport) {
        val thread = Thread({ readLoop(conn) }, "carplay_box_reader")
        thread.isDaemon = true
        readerThread = thread
        thread.start()
    }

    private fun readLoop(conn: AutoKitUsbTransport) {
        val buf = ByteArray(CarPlayBoxFrameCodec.WRITE_CHUNK)
        try {
            while (live && connection === conn) {
                // Timeout 0: a silent box is not an error, and a timed read would count as one.
                val n = conn.recvBlocking(buf, buf.size, 0, false)
                if (n < 0) {
                    if (!conn.isConnected) break
                    try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                    continue
                }
                if (n == 0) continue
                for (decoded in decoder.feed(buf, 0, n)) {
                    if (connection !== conn) return
                    when (decoded) {
                        is CarPlayBoxFrameCodec.Decoded.Message -> handle(decoded.frame)
                        is CarPlayBoxFrameCodec.Decoded.Encrypted -> {
                            if (!encryptedLogged) {
                                encryptedLogged = true
                                log("CarPlayBox: encrypted frame, unsupported")
                            }
                        }
                        is CarPlayBoxFrameCodec.Decoded.Overlong -> {
                            feed(Event.StreamEnded("bad frame length ${decoded.declared}"))
                            return
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (connection === conn) log("CarPlayBox: read failed: ${e.message}")
        }
        if (live && connection === conn) stop(if (conn.isConnected) "read error" else "USB detached")
    }

    private fun handle(frame: CarPlayBoxFrameCodec.Frame) {
        when (frame.type) {
            CarPlayBoxMessages.TYPE_VIDEO -> handleVideo(frame.payload)
            CarPlayBoxMessages.TYPE_AUDIO -> handleAudio(frame.payload)
            CarPlayBoxMessages.TYPE_OPEN -> feed(Event.OpenEchoed)
            CarPlayBoxMessages.TYPE_PLUGGED -> {
                val type = CarPlayBoxMessages.parsePluggedPhoneType(frame.payload)
                log("CarPlayBox: phone type=$type")
                phoneTypeFlow.value = type
                AutoKitRecovery.phoneTypeSeen(type) // CarLink 10173
                feed(Event.PhoneConnected)
            }
            CarPlayBoxMessages.TYPE_UNPLUGGED -> { log("CarPlayBox: RX phone unplugged"); AutoKitRecovery.phoneLeft(); videoSink.resetPicture(); feed(Event.PhoneGone) }
            CarPlayBoxMessages.TYPE_PHASE -> {
                val phase = CarPlayBoxMessages.parseCommand(frame.payload)
                log("CarPlayBox: RX connection phase=$phase")
                // CarLink 10186: from the third refusal, Home tells the driver to pair the iPhone again
                AutoKitRefusals.phase(phase)?.let { hint ->
                    log(if (hint) "CarPlayBox: the iPhone refused CarPlay ${AutoKitRefusals.refusals()} times; Home asks to pair again"
                        else "CarPlayBox: picture after refusals; pair-again note cleared")
                    BoxLink.pairAgain(BoxKind.AUTOKIT, hint)
                }
            }
            CarPlayBoxMessages.TYPE_BOX_SETTINGS -> {
                // CarLink 10180: diagnostic only, the keys of the first few of each size, nothing personal
                val k = (settingsCounts[frame.payload.size] ?: 0) + 1
                settingsCounts[frame.payload.size] = k
                log("CarPlayBox: RX box settings bytes=" + frame.payload.size +
                    (if (k <= SETTINGS_LOGGED) " " + AutoKitBoxSettingsLog.summary(frame.payload) else ""))
                AutoKitBoxInfo.details(frame.payload).takeIf { it.isNotEmpty() }?.let { boxDetailsFlow.value = it } // CarLink 10186
            }
            0x0A, 0x0B, 0x0C, 0x0E, 0x0F -> log("CarPlayBox: RX wireless status type=" + frame.type + " bytes=" + frame.payload.size)
            CarPlayBoxMessages.TYPE_SOFTWARE_VERSION -> {
                val version = CarPlayBoxMessages.parseSoftwareVersion(frame.payload)
                boxVersionFlow.value = version // CarLink 10175: shown in Settings
                feed(Event.VersionSeen(version))
            }
            CarPlayBoxMessages.TYPE_BOX_BT_NAME -> {
                val name = CarPlayBoxMessages.parseBoxName(frame.payload) ?: return
                log("CarPlayBox: box Bluetooth name received")
                boxBtNameFlow.value = name
            }
            CarPlayBoxMessages.TYPE_COMMAND -> {
                val n = CarPlayBoxMessages.parseCommand(frame.payload) ?: return
                if (n != CarPlayBoxLinkSession.BOX_CMD_MIC_ON && n != CarPlayBoxLinkSession.BOX_CMD_MIC_OFF) {
                    val k = (commandCounts[n] ?: 0) + 1
                    commandCounts[n] = k
                    log("CarPlayBox: box command $n (#$k)")
                }
                // CarLink 10177: diagnostic only, both directions of a call between record start and stop
                when (n) {
                    AutoKitCallAudioReport.BOX_CMD_RECORD_START -> callAudio.start(clock(), micOn, "box command 1")?.let { log("CarPlayBox: $it") }
                    AutoKitCallAudioReport.BOX_CMD_RECORD_STOP -> callAudio.stop(clock(), "box command 2")?.let { log("CarPlayBox: $it") }
                }
                // CarLink 10184: the microphone's sound follows the box's record start and stop
                when (n) {
                    AutoKitCallAudioReport.BOX_CMD_RECORD_START -> micGate.recordStart()
                    AutoKitCallAudioReport.BOX_CMD_RECORD_STOP -> micGate.recordStop()
                }
                feed(Event.BoxCommand(n))
            }
        }
    }

    private fun handleVideo(payload: ByteArray) {
        val header = CarPlayBoxMessages.parseVideo(payload) ?: return
        if (!AutoKitRecovery.validVideoSize(header.width, header.height)) return
        touchFlags = header.touchFlags
        val size = header.width to header.height
        val len = payload.size - CarPlayBoxMessages.VIDEO_HEADER_SIZE
        val codecType = AutoKitVideoCodec.detect(payload, CarPlayBoxMessages.VIDEO_HEADER_SIZE, len) ?: streamCodec
        if (size != lastVideoSize || codecType != streamCodec) {
            streamCodec = codecType
            videoSink.format(header.width, header.height, streamCodec)
            lastVideoSize = size
            videoSizeFlow.value = size
            log("CarPlayBox: video ${header.width}x${header.height} codec=$streamCodec")
            boxStreaming = true // CarLink 10190
        }
        if (len > 0) videoSink.decode(payload, CarPlayBoxMessages.VIDEO_HEADER_SIZE, len)
    }

    private fun handleAudio(payload: ByteArray) {
        val header = CarPlayBoxMessages.parseAudio(payload) ?: return
        if (header.command != null) {
            // CarLink 10177: diagnostic only; the box's audio commands (call start, input format) were dropped unlogged
            val k = (audioCommandCounts[header.command] ?: 0) + 1
            audioCommandCounts[header.command] = k
            if (k <= 20 || k % 50 == 0) log("CarPlayBox: audio command ${header.command} decodeType=${header.decodeType} " +
                "audioType=${header.audioType} (#$k)")
            // CarLink 10178: send the microphone in the format the box asks for; back to 16000Hz after the call
            when (header.command) {
                AutoKitMicFormat.AUDIO_CMD_INPUT_CONFIG -> if (micFormat.inputConfig(header.decodeType)) logMicFormat("box input config")
                AutoKitCallAudioReport.AUDIO_CMD_CALL_STOP -> if (micFormat.reset()) logMicFormat("call stop")
            }
            when (header.command) {
                AutoKitCallAudioReport.AUDIO_CMD_CALL_START -> callAudio.start(clock(), micOn, "audio command 4")?.let { log("CarPlayBox: $it") }
                AutoKitCallAudioReport.AUDIO_CMD_CALL_STOP -> callAudio.stop(clock(), "audio command 5")?.let { log("CarPlayBox: $it") }
            }
            return
        }
        val channel = CarPlayBoxAudioRouting.channelFor(header.decodeType, header.audioType) ?: return
        val format = CarPlayBoxAudioFormat.forDecodeType(header.decodeType) ?: return
        if (audioDecodeTypes[channel] != header.decodeType) {
            audioDecodeTypes[channel] = header.decodeType
            log("CarPlayBox: audio ${Channel.name(channel)} " +
                "${format.sampleRate}Hz/${format.channels}")
            audioSink.configure(channel, format)
        }
        val len = payload.size - CarPlayBoxMessages.AUDIO_HEADER_SIZE
        if (len > 0) {
            callLevel.apply(header.decodeType, payload, CarPlayBoxMessages.AUDIO_HEADER_SIZE, len) // CarLink 10179
            val written = audioSink.write(channel, payload, CarPlayBoxMessages.AUDIO_HEADER_SIZE, len)
            // CarLink 10177: diagnostic only (from 10179 the level is the one played, after the Calls level)
            if (callAudio.running) callAudio.heard("${Channel.name(channel)} ${format.sampleRate}Hz/${format.channels}", payload,
                CarPlayBoxMessages.AUDIO_HEADER_SIZE, len, written, clock())?.let { log("CarPlayBox: $it") }
        }
    }

    /**
     * CarLink 10181: while an iPhone (phone type 3) is connected, a picture request every
     * [AutoKitCarPlayFrames.EVERY_MS], as node-carplay does for CarPlay only; Android Auto gets none.
     */
    private fun carPlayFrameTick() {
        val linked = (phaseFlow.value as? Phase.Linked)?.phoneConnected == true
        // CarLink 10190: reopened while the box's CarPlay session went on (car log 2026-12-23 09:47:40 and
        // 09:48:06, after "box disconnected from the floating button"), the box sends its video setup but no
        // phone connected or phone type again, so the requests never started: no picture for 20 s, then 13 s.
        // The iPhone remembered from this process and the box's video under way count as connected.
        val resumed = !linked && boxStreaming && phoneTypeFlow.value == null &&
            AutoKitRecovery.phoneTypeOrRemembered(null) == AutoKitCarPlayFrames.CARPLAY
        val type = if (resumed) AutoKitCarPlayFrames.CARPLAY else phoneTypeFlow.value
        when (carPlayFrames.due(type, linked || resumed, clock())) {
            AutoKitCarPlayFrames.Due.FIRST -> { log("CarPlayBox: CarPlay picture requests every 5 s" + if (resumed) " (box session already running)" else ""); send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_KEYFRAME)) }
            AutoKitCarPlayFrames.Due.AGAIN -> send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_KEYFRAME))
            AutoKitCarPlayFrames.Due.NO -> {}
        }
    }

    private fun feed(event: Event) {
        val actions: List<Action>
        synchronized(reducerLock) {
            val result = CarPlayBoxLinkSession.reduce(linkState, event, clock())
            linkState = result.state
            actions = result.actions
            if (result.state.phase !is Phase.Ended) phaseFlow.value = result.state.phase
        }
        for (action in actions) { if (!live) break; run(action) }
    }

    private fun run(action: Action) {
        when (action) {
            Action.SendHeartBeat -> send(CarPlayBoxMessages.heartbeat())
            Action.SendInit -> {
                val dpi = densityDpi()
                log("CarPlayBox: TX screen dpi $dpi") // CarLink 10186: the Android Auto size
                send(CarPlayBoxMessages.sendFileInt("/tmp/screen_dpi", dpi))
                send(CarPlayBoxMessages.sendFileInt("/tmp/hand_drive_mode", CarPlayBoxMessages.HAND_DRIVE_LEFT)) // CarLink 10181, as node-carplay
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_MIC_CAR))
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_AUDIO_OVER_USB))
            }
            Action.SendOpen -> {
                val (w, h) = CarPlayBoxMessages.openSize(displaySize().first, displaySize().second)
                log("CarPlayBox: TX open ${w}x$h fps=$requestedFps")
                send(CarPlayBoxMessages.open(w, h, requestedFps, 5, 49152, 2))
                // CarLink 10185: view and safe area as the open size; the iPhone drops at phase 13 when they do not fit
                send(CarPlayBoxMessages.viewArea(w, h))
                send(CarPlayBoxMessages.safeArea(w, h))
                log("CarPlayBox: TX view area and safe area ${w}x$h")
            }
            Action.SendWirelessProfile -> {
                // CarLink 10182: the box's CarPlay setup, in the maker's app's order, before its box settings
                log("CarPlayBox: TX CarPlay setup (maker info, logo, airplay.conf)")
                send(CarPlayBoxMessages.manufacturerInfo(0, 0))
                send(CarPlayBoxMessages.carPlayLogo(CarPlayBoxMessages.CARPLAY_LOGO_BOX))
                // The manufacturer sends the optional OEM PNG with type 0x99 at setup, not on
                // every heartbeat or while projecting. No custom choice means no extra packet.
                runCatching { carPlayLogoPng() }.getOrNull()?.let { png ->
                    val sent = send(CarPlayBoxMessages.carPlayLogoPng(png))
                    log("CarPlayBox: TX selected OEM logo bytes=${png.size} sent=$sent")
                }
                send(CarPlayBoxMessages.airplayConf(boxBtNameFlow.value))
                log("CarPlayBox: TX night mode 2, charge mode 0, Wi-Fi 5 GHz (command 25)")
                send(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO))
                send(CarPlayBoxMessages.sendFileInt("/tmp/charge_mode", CarPlayBoxMessages.CHARGE_MODE_DEFAULT))
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_WIFI_5G))
                nightModeChosen()?.let { n -> log("CarPlayBox: TX night mode command $n (chosen)"); send(CarPlayBoxMessages.command(n)) } // CarLink 10188
                val (w, h) = displaySize()
                log("CarPlayBox: TX wireless profile AA viewport=" + w + "x" + h + " autoConn=1")
                // CarLink 10186: CarPlay size, only when chosen (or once to go back to automatic)
                val physical = carPlayWidthMm()?.let { AutoKitCarPlaySize.physical(it, w, h) }
                if (physical != null) log("CarPlayBox: TX CarPlay size " + physical.first + "x" + physical.second + " mm")
                send(CarPlayBoxMessages.wirelessProfile(w, h, System.currentTimeMillis() / 1000, physical)) // CarLink 10181: the box's clock
            }
            Action.ConnectWireless -> {
                if ((phaseFlow.value as? Phase.Linked)?.phoneConnected == false) {
                    log("CarPlayBox: TX wireless connect command 1002")
                    send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_WIFI_CONNECT))
                }
            }
            Action.SendKeyframeRequest -> {
                log("CarPlayBox: keyframe requested ($keyframeReason)")
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_KEYFRAME))
            }
            Action.MicOn -> if (!micOn) {
                micOn = true
                log("CarPlayBox: microphone on")
                mic.start { buf, len ->
                    // CarLink 10184: for an iPhone (or before a phone is known) only while the box records
                    if (!micGate.sends(phoneTypeFlow.value)) {
                        if (!micHeldLogged) { micHeldLogged = true; log("CarPlayBox: microphone held until the box records (command 1), as the maker's app") }
                        return@start
                    }
                    micGain?.invoke(buf, 0, len) // CarLink 10179: the Microphone level, calls and the assistant
                    val frame = micFormat.convert(buf, len) // CarLink 10178
                    val sent = send(CarPlayBoxMessages.micAudio(frame.pcm, frame.length, frame.decodeType), lowPriority = true)
                    callAudio.mic(buf, len, sent, clock())?.let { log("CarPlayBox: $it") } // CarLink 10177: diagnostic only
                }
            }
            Action.MicOff -> if (micOn) {
                micOn = false
                log("CarPlayBox: microphone off")
                mic.stop()
            }
            Action.RequestHostUi -> {
                log("CarPlayBox: box requested host UI (OEM icon tapped)")
                hostUiRequestsFlow.value = hostUiRequestsFlow.value + 1
            }
            is Action.End -> stop(action.reason)
            is Action.Log -> log("CarPlayBox: ${action.line}")
        }
    }

    /** True when the whole frame was written (CarLink 10177: the call microphone report counts it). */
    private fun send(frame: ByteArray, lowPriority: Boolean = false): Boolean {
        val conn = connection ?: return false
        if (lowPriority) {
            val locked = try { writeLock.tryLock(0, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { false }
            if (!locked) {
                val count = skippedMic.incrementAndGet()
                if (count % 100 == 1) log("AutoKit: microphone frames skipped for control traffic count=" + count)
                return false
            }
        } else writeLock.lock()
        try {
            if (!live || connection !== conn || failureScheduled) return false
            for (chunk in CarPlayBoxFrameCodec.chunks(frame)) {
                if (conn.sendBlocking(chunk, chunk.size, WRITE_TIMEOUT_MS) != chunk.size) {
                    failureScheduled = true
                    log("CarPlayBox: write failed; recovering USB session on a fresh link")
                    if (live) scope.launch { if (connection === conn) stop("USB write failed") }
                    return false
                }
            }
            return true
        } finally { writeLock.unlock() }
    }

    private fun log(message: String) = EventLog.add("AutoKit", message)

    private fun logMicFormat(cause: String) = log("CarPlayBox: microphone format " +
        AutoKitMicFormat.rate(micFormat.decodeType) + "Hz/1 decodeType=" + micFormat.decodeType + " ($cause)")

    private companion object {
        const val WRITE_TIMEOUT_MS = 2000
        const val SETTINGS_LOGGED = 4
    }
}

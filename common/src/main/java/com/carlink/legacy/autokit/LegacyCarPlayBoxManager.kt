// Adapted from Open Headunit (AGPL-3.0) and CarLink carlink-core.
package com.carlink.legacy.autokit

import android.os.SystemClock
import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Action
import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Event
import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Phase
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock

/**
 * Runs one AutoKit USB box session on API 19+ using plain threads (no coroutines dependency).
 * Feeds [CarPlayBoxLinkSession] and executes its actions for CarPlay and Android Auto dongles.
 */
class LegacyCarPlayBoxManager(
    private val videoSink: BoxVideoSink,
    private val audioSink: BoxAudioSink,
    private val mic: BoxMic,
    private val displaySize: () -> Pair<Int, Int>,
    private val densityDpi: () -> Int,
    private val onPhaseChanged: (Phase) -> Unit = {},
    private val onVideoSizeChanged: (Pair<Int, Int>) -> Unit = {},
    private val onPhoneTypeChanged: (Int?) -> Unit = {},
    private val onHostUiRequested: () -> Unit = {},
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val tickMs: Long = 250L,
    private val requestedFps: Int = 30,
    private val callLevelDb: () -> Int = { 0 },
    private val micGainDb: () -> Int = { 0 },
    private val carPlayWidthMm: () -> Int? = { null },
    private val nightModeChosen: () -> Int? = { null },
    private val appContext: android.content.Context? = null, // CarLink: keeps the box information for Settings
) {
    private val lifecycleLock = Any()
    private val reducerLock = Any()
    private val writeLock = ReentrantLock(true)
    private val skippedMic = AtomicInteger()

    @Volatile private var connection: AutoKitUsbTransport? = null
    @Volatile private var live = false
    @Volatile private var failureScheduled = false
    @Volatile private var currentPhase: Phase = Phase.Idle
    @Volatile private var currentPhoneType: Int? = null
    @Volatile var boxBtName: String? = null
        private set
    @Volatile var boxVersion: String? = null
        private set
    @Volatile var boxDetails: Map<String, String> = emptyMap()
        private set
    @Volatile private var boxStreaming = false
    @Volatile private var micOn = false
    @Volatile private var micHeldLogged = false
    @Volatile private var callLevel = AutoKitCallLevel(0)
    @Volatile private var micGain: ((ByteArray, Int, Int) -> Unit)? = null
    @Volatile private var touchFlags = 2
    @Volatile private var keyframeReason = "requested"
    @Volatile var boxUserExited = false
        private set

    private var linkState = CarPlayBoxLinkSession.State()
    private var decoder = CarPlayBoxFrameCodec.Decoder()
    private val audioDecodeTypes = HashMap<Int, Int>()
    private val commandCounts = HashMap<Int, Int>()
    private val settingsCounts = HashMap<Int, Int>()
    private val carPlayFrames = AutoKitCarPlayFrames()
    private val micGate = AutoKitMicGate()
    private val callAudio = AutoKitCallAudioReport()
    private val micFormat = AutoKitMicFormat()
    private val keyGuard = AutoKitKeyGuard()
    private var encryptedLogged = false
    private var lastVideoSize: Pair<Int, Int>? = null
    private var streamCodec = AutoKitVideoCodec.AVC
    private var readerThread: Thread? = null
    private var tickExecutor: ScheduledExecutorService? = null

    val isLive: Boolean get() = live
    val phase: Phase get() = currentPhase
    val phoneType: Int? get() = currentPhoneType

    fun start(label: String, conn: AutoKitUsbTransport): Boolean {
        synchronized(lifecycleLock) {
            if (live) return false
            live = true
            failureScheduled = false
            connection = conn
            synchronized(reducerLock) { linkState = CarPlayBoxLinkSession.State() }
            decoder = CarPlayBoxFrameCodec.Decoder()
            audioDecodeTypes.clear()
            commandCounts.clear()
            settingsCounts.clear()
            carPlayFrames.reset()
            boxStreaming = false
            micGate.reset()
            micHeldLogged = false
            callAudio.reset()
            micFormat.reset()
            callLevel = AutoKitCallLevel(runCatching { callLevelDb() }.getOrDefault(0))
            val micDb = runCatching { micGainDb() }.getOrDefault(0)
            micGain = LegacyAudioLevels.pcmGain(micDb)
            micOn = false
            encryptedLogged = false
            streamCodec = AutoKitVideoCodec.AVC
            lastVideoSize = null
            currentPhoneType = null
            boxBtName = null
            touchFlags = 2
            publishPhase(Phase.Idle)
        }
        LegacyBoxLog.add("AutoKit", "session start on $label")
        videoSink.hookKeyframeRequests { reason -> requestKeyframe(reason) }
        audioSink.open()

        val starter = Thread({
            val opened = try { conn.connect() } catch (e: Exception) {
                LegacyBoxLog.add("AutoKit", "USB open exception " + e.javaClass.simpleName)
                false
            }
            if (!opened) {
                stop("open failed")
                return@Thread
            }
            if (!live) {
                conn.disconnect()
                return@Thread
            }
            feed(Event.Started)
            if (!live) {
                conn.disconnect()
                return@Thread
            }
            startReader(conn)
            val exec = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "autokit-tick").apply { isDaemon = true }
            }
            tickExecutor = exec
            exec.scheduleAtFixedRate({
                if (live) {
                    feed(Event.Tick)
                    carPlayFrameTick()
                }
            }, tickMs, tickMs, TimeUnit.MILLISECONDS)
        }, "autokit-open").apply { isDaemon = true }
        starter.start()
        return true
    }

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
        tickExecutor?.shutdownNow()
        tickExecutor = null
        closing?.disconnect()
        try {
            if (micOn) { micOn = false; mic.stop() }
            videoSink.unhookKeyframeRequests()
            audioSink.close()
            videoSink.stop("AutoKit ended")
        } catch (e: Exception) {
            LegacyBoxLog.add("AutoKit", "cleanup failed: " + e.javaClass.simpleName)
        }
        LegacyBoxLog.add("AutoKit", "link lost ($reason)")
        publishPhase(Phase.Ended(reason))
    }

    fun onBoxDetached() { boxUserExited = false }

    fun onSurfaceReady(width: Int, height: Int) {
        LegacyBoxLog.add("AutoKit", "surface ready ${width}x$height")
        keyframeReason = "surface ready"
        feed(Event.SurfaceReady)
    }

    fun sendTouch(action: Int, touch: CarPlayBoxTouchScaler.BoxTouch) {
        if (!live) return
        send(CarPlayBoxMessages.touch(action, touch.x, touch.y, touchFlags))
    }

    fun sendKey(logicalCode: Int, isPress: Boolean) {
        if (!live) return
        val n = AutoKitKeys.commandFor(logicalCode, isPress) ?: return
        if (!keyGuard.allow(n, clock())) return
        LegacyBoxLog.add("AutoKit", "TX key $logicalCode -> command $n")
        send(CarPlayBoxMessages.command(n))
    }

    fun setNightMode(mode: Int) {
        if (!live) return
        val n = AutoKitNightMode.command(mode)
        LegacyBoxLog.add("AutoKit", "TX night mode " + (n?.let { "command $it" } ?: "automatic"))
        if (n != null) send(CarPlayBoxMessages.command(n))
        else send(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO))
    }

    /**
     * The driver's "Apply now" for the size, as in official CarLink Box: the box gives the phone its size only
     * when its own session starts, so it restarts and comes back on USB some 10 to 15 seconds later.
     */
    fun restartBox(): Boolean {
        if (!live) return false
        LegacyBoxLog.add("AutoKit", "box restart asked by the driver (new size)")
        return send(CarPlayBoxMessages.reboot())
    }

    fun requestKeyframe(reason: String) {
        if (!live) return
        keyframeReason = reason
        feed(Event.DecoderAskedKeyframe)
    }

    private fun startReader(conn: AutoKitUsbTransport) {
        val t = Thread({ readLoop(conn) }, "autokit-reader").apply { isDaemon = true }
        readerThread = t
        t.start()
    }

    private fun readLoop(conn: AutoKitUsbTransport) {
        val buf = ByteArray(16 * 1024)
        try {
            while (live && connection === conn) {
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
                                LegacyBoxLog.add("AutoKit", "encrypted frame, unsupported")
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
            if (connection === conn) LegacyBoxLog.add("AutoKit", "read failed: ${e.javaClass.simpleName}")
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
                LegacyBoxLog.add("AutoKit", "phone type=$type")
                currentPhoneType = type
                onPhoneTypeChanged(type)
                AutoKitRecovery.phoneTypeSeen(type)
                feed(Event.PhoneConnected)
            }
            CarPlayBoxMessages.TYPE_UNPLUGGED -> {
                LegacyBoxLog.add("AutoKit", "phone unplugged")
                AutoKitRecovery.phoneLeft()
                videoSink.resetPicture()
                feed(Event.PhoneGone)
            }
            CarPlayBoxMessages.TYPE_PHASE -> {
                val p = CarPlayBoxMessages.parseCommand(frame.payload)
                LegacyBoxLog.add("AutoKit", "connection phase=$p")
                AutoKitRefusals.phase(p)
            }
            CarPlayBoxMessages.TYPE_BOX_SETTINGS -> {
                val k = (settingsCounts[frame.payload.size] ?: 0) + 1
                settingsCounts[frame.payload.size] = k
                if (k <= 3) LegacyBoxLog.add("AutoKit", "box settings " + AutoKitBoxSettingsLog.summary(frame.payload))
                AutoKitBoxInfo.details(frame.payload).takeIf { it.isNotEmpty() }?.let { boxDetails = it }
                appContext?.let { AutoKitBoxInfo.saveDetails(it, AutoKitBoxInfo.details(frame.payload)) } // CarLink: kept for Settings' Box information
            }
            CarPlayBoxMessages.TYPE_SOFTWARE_VERSION -> {
                val ver = CarPlayBoxMessages.parseSoftwareVersion(frame.payload)
                boxVersion = ver
                appContext?.let { AutoKitBoxInfo.saveVersion(it, ver) } // CarLink: kept for Settings' Box information
                feed(Event.VersionSeen(ver))
            }
            CarPlayBoxMessages.TYPE_BOX_BT_NAME -> {
                CarPlayBoxMessages.parseBoxName(frame.payload)?.let { boxBtName = it }
            }
            CarPlayBoxMessages.TYPE_COMMAND -> {
                val n = CarPlayBoxMessages.parseCommand(frame.payload) ?: return
                if (n != CarPlayBoxLinkSession.BOX_CMD_MIC_ON && n != CarPlayBoxLinkSession.BOX_CMD_MIC_OFF) {
                    val k = (commandCounts[n] ?: 0) + 1
                    commandCounts[n] = k
                    LegacyBoxLog.add("AutoKit", "box command $n (#$k)")
                }
                when (n) {
                    AutoKitCallAudioReport.BOX_CMD_RECORD_START -> {
                        callAudio.start(clock(), micOn, "box command 1")?.let { LegacyBoxLog.add("AutoKit", it) }
                        micGate.recordStart()
                    }
                    AutoKitCallAudioReport.BOX_CMD_RECORD_STOP -> {
                        callAudio.stop(clock(), "box command 2")?.let { LegacyBoxLog.add("AutoKit", it) }
                        micGate.recordStop()
                    }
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
            onVideoSizeChanged(size)
            LegacyBoxLog.add("AutoKit", "video ${header.width}x${header.height} codec=$streamCodec")
            boxStreaming = true
        }
        if (len > 0) videoSink.decode(payload, CarPlayBoxMessages.VIDEO_HEADER_SIZE, len)
    }

    private fun handleAudio(payload: ByteArray) {
        val header = CarPlayBoxMessages.parseAudio(payload) ?: return
        if (header.command != null) {
            when (header.command) {
                AutoKitMicFormat.AUDIO_CMD_INPUT_CONFIG -> micFormat.inputConfig(header.decodeType)
                AutoKitCallAudioReport.AUDIO_CMD_CALL_STOP -> micFormat.reset()
            }
            when (header.command) {
                AutoKitCallAudioReport.AUDIO_CMD_CALL_START -> callAudio.start(clock(), micOn, "audio command 4")?.let { LegacyBoxLog.add("AutoKit", it) }
                AutoKitCallAudioReport.AUDIO_CMD_CALL_STOP -> callAudio.stop(clock(), "audio command 5")?.let { LegacyBoxLog.add("AutoKit", it) }
            }
            return
        }
        val channel = CarPlayBoxAudioRouting.channelFor(header.decodeType, header.audioType) ?: return
        val format = CarPlayBoxAudioFormat.forDecodeType(header.decodeType) ?: return
        if (audioDecodeTypes[channel] != header.decodeType) {
            audioDecodeTypes[channel] = header.decodeType
            LegacyBoxLog.add("AutoKit", "audio ${AutoKitAudioChannel.name(channel)} ${format.sampleRate}Hz/${format.channels}")
            audioSink.configure(channel, format)
        }
        val len = payload.size - CarPlayBoxMessages.AUDIO_HEADER_SIZE
        if (len > 0) {
            callLevel.apply(header.decodeType, payload, CarPlayBoxMessages.AUDIO_HEADER_SIZE, len)
            val written = audioSink.write(channel, payload, CarPlayBoxMessages.AUDIO_HEADER_SIZE, len)
            if (callAudio.running) {
                callAudio.heard("${AutoKitAudioChannel.name(channel)} ${format.sampleRate}Hz/${format.channels}", payload,
                    CarPlayBoxMessages.AUDIO_HEADER_SIZE, len, written, clock())?.let { LegacyBoxLog.add("AutoKit", it) }
            }
        }
    }

    private fun carPlayFrameTick() {
        val linked = (currentPhase as? Phase.Linked)?.phoneConnected == true
        val resumed = !linked && boxStreaming && currentPhoneType == null &&
            AutoKitRecovery.phoneTypeOrRemembered(null) == AutoKitCarPlayFrames.CARPLAY
        val type = if (resumed) AutoKitCarPlayFrames.CARPLAY else currentPhoneType
        when (carPlayFrames.due(type, linked || resumed, clock())) {
            AutoKitCarPlayFrames.Due.FIRST -> {
                LegacyBoxLog.add("AutoKit", "CarPlay picture requests every 5 s")
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_KEYFRAME))
            }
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
            if (result.state.phase !is Phase.Ended) publishPhase(result.state.phase)
        }
        for (action in actions) {
            if (!live) break
            run(action)
        }
    }

    private fun run(action: Action) {
        when (action) {
            Action.SendHeartBeat -> send(CarPlayBoxMessages.heartbeat())
            Action.SendInit -> {
                val dpi = densityDpi()
                LegacyBoxLog.add("AutoKit", "TX screen dpi $dpi")
                send(CarPlayBoxMessages.sendFileInt("/tmp/screen_dpi", dpi))
                send(CarPlayBoxMessages.sendFileInt("/tmp/hand_drive_mode", CarPlayBoxMessages.HAND_DRIVE_LEFT))
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_MIC_CAR))
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_AUDIO_OVER_USB))
            }
            Action.SendOpen -> {
                val (w, h) = CarPlayBoxMessages.openSize(displaySize().first, displaySize().second)
                LegacyBoxLog.add("AutoKit", "TX open ${w}x$h fps=$requestedFps")
                send(CarPlayBoxMessages.open(w, h, requestedFps, 5, 49152, 2))
                send(CarPlayBoxMessages.viewArea(w, h))
                send(CarPlayBoxMessages.safeArea(w, h))
                LegacyBoxLog.add("AutoKit", "TX view area and safe area ${w}x$h")
            }
            Action.SendWirelessProfile -> {
                send(CarPlayBoxMessages.manufacturerInfo(0, 0))
                send(CarPlayBoxMessages.carPlayLogo(CarPlayBoxMessages.CARPLAY_LOGO_BOX))
                send(CarPlayBoxMessages.airplayConf(boxBtName))
                send(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO))
                send(CarPlayBoxMessages.sendFileInt("/tmp/charge_mode", CarPlayBoxMessages.CHARGE_MODE_DEFAULT))
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_WIFI_5G))
                nightModeChosen()?.let { send(CarPlayBoxMessages.command(it)) }
                val (w, h) = displaySize()
                LegacyBoxLog.add("AutoKit", "TX wireless profile AA viewport=${w}x$h autoConn=1")
                val physical = carPlayWidthMm()?.let { AutoKitCarPlaySize.physical(it, w, h) }
                if (physical != null) LegacyBoxLog.add("AutoKit", "TX CarPlay size ${physical.first}x${physical.second} mm")
                send(CarPlayBoxMessages.wirelessProfile(w, h, System.currentTimeMillis() / 1000, physical))
            }
            Action.ConnectWireless -> {
                if ((currentPhase as? Phase.Linked)?.phoneConnected == false) {
                    LegacyBoxLog.add("AutoKit", "TX wireless connect command 1002")
                    send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_WIFI_CONNECT))
                }
            }
            Action.SendKeyframeRequest -> {
                LegacyBoxLog.add("AutoKit", "CarPlayBox: keyframe requested ($keyframeReason)")
                send(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_KEYFRAME))
            }
            Action.MicOn -> if (!micOn) {
                micOn = true
                mic.start { buf, len ->
                    if (!micGate.sends(currentPhoneType)) {
                        if (!micHeldLogged) { micHeldLogged = true; LegacyBoxLog.add("AutoKit", "mic held until record start") }
                        return@start
                    }
                    micGain?.invoke(buf, 0, len)
                    val frame = micFormat.convert(buf, len)
                    val sent = send(CarPlayBoxMessages.micAudio(frame.pcm, frame.length, frame.decodeType), lowPriority = true)
                    callAudio.mic(buf, len, sent, clock())?.let { LegacyBoxLog.add("AutoKit", it) }
                }
            }
            Action.MicOff -> if (micOn) { micOn = false; mic.stop() }
            Action.RequestHostUi -> onHostUiRequested()
            is Action.End -> stop(action.reason)
            is Action.Log -> LegacyBoxLog.add("AutoKit", action.line)
        }
    }

    private fun send(frame: ByteArray, lowPriority: Boolean = false): Boolean {
        val conn = connection ?: return false
        if (lowPriority) {
            if (!writeLock.tryLock()) {
                val count = skippedMic.incrementAndGet()
                if (count % 100 == 1) LegacyBoxLog.add("AutoKit", "microphone frames skipped for control traffic count=$count")
                return false
            }
        } else {
            writeLock.lock()
        }
        try {
            if (!live || connection !== conn || failureScheduled) return false
            for (chunk in CarPlayBoxFrameCodec.chunks(frame)) {
                if (conn.sendBlocking(chunk, chunk.size, WRITE_TIMEOUT_MS) != chunk.size) {
                    failureScheduled = true
                    LegacyBoxLog.add("AutoKit", "CarPlayBox: write failed; recovering USB session on a fresh link")
                    if (live) {
                        Thread({ if (connection === conn) stop("USB write failed") }, "autokit-write-fail")
                            .apply { isDaemon = true }.start()
                    }
                    return false
                }
            }
            return true
        } finally {
            writeLock.unlock()
        }
    }

    private fun publishPhase(p: Phase) {
        currentPhase = p
        onPhaseChanged(p)
    }

    private companion object {
        const val WRITE_TIMEOUT_MS = 2000
    }
}

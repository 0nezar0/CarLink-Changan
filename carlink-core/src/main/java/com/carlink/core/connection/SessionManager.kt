package com.carlink.core.connection

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executor

/** One session the driver or a trigger asked for. */
data class SessionRequest(
    val engine: Engine,
    val transport: Transport,
    val phoneAddress: String?,
    val phoneName: String?,
    val usbAttach: Intent? = null,
    /**
     * Experimental: Android Auto runs on this screen itself (DiAuto's Self Mode against Android
     * Auto's head unit server, 127.0.0.1:5277); no phone, no Bluetooth, no wireless path.
     * Carried as [Transport.WIRELESS] with no path, so USB unplug rules never end it.
     */
    val selfMode: Boolean = false,
    val automatic: Boolean = false,
    /**
     * A session this process took over from another CarLink process (the engine was already
     * projecting): no engine was started here, and the car source was not asked for again.
     */
    val adopted: Boolean = false,
    /**
     * USB Android Auto the driver started as, or confirmed to be, the AI Box: it gets the box's own
     * settings on every attempt of this request ([com.carlink.core.entry.AiBoxAndroidMode]).
     */
    val aiBox: Boolean = false,
)

/** Something that must be fixed before a session can start; each has a one-tap fix in the UI. */
enum class Problem {
    BLUETOOTH_OFF,
    PHONE_NOT_PAIRED,
    WIFI_OFF,
    LOCATION_OFF,
    PERMISSIONS,
    OVERLAY,
    VPN_CONSENT,
    CARPLAY_AUTH_MISSING,
    NO_IPHONE_SELECTED,
    /** Same Wi-Fi: no saved network, or no password for a secured one. */
    SAME_WIFI_DETAILS,
    /** Same Wi-Fi: this device is not on the saved network (another one, none, or two at once). */
    SAME_WIFI_NOT_JOINED,
    CAR_HOTSPOT_DETAILS,
    CAR_HOTSPOT_OFF,
    /**
     * Wireless only: this stereo's Bluetooth is an external module the app cannot reach
     * ([SessionManager.Environment.wirelessUnavailable] for the engine); USB works. No one-tap fix.
     */
    EXTERNAL_BLUETOOTH,
    /** Android 16+ lost this phone's Bluetooth key (`ACTION_KEY_MISSING`): pair again. See detect/PairingLoss. */
    PAIRING_LOST,
}

/** What CarLink shows. Exactly one session exists at a time. */
sealed interface SessionState {
    data object Idle : SessionState

    /** The request cannot start until the driver fixes [problems]. */
    data class Blocked(val request: SessionRequest, val problems: List<Problem>) : SessionState

    data class Active(
        val request: SessionRequest,
        val path: WirelessPath?,
        /** 1 for the first path, 2+ while trying the next path after a path-related failure. */
        val attempt: Int,
        val phase: Phase,
        /** Why the current phase takes long, or what the stall watchdog is doing about it; null while on time. */
        val notice: Notice? = null,
    ) : SessionState

    data class Failed(
        val request: SessionRequest,
        val path: WirelessPath?,
        val reason: FailureReason,
        val detail: String?,
        /** The step the attempt was on when it failed (Home names it); null when it never started. */
        val stage: ProgressStage? = null,
    ) : SessionState

    sealed interface Phase {
        data object Starting : Phase
        data class Progress(val step: Int, val stepCount: Int, val stage: ProgressStage) : Phase
        /**
         * Retrying after [reason], on the [stage] it happened in (not back to the start), with
         * [detail] in the driver's words ("the iPhone did not answer over Bluetooth").
         */
        data class Retrying(
            val attempt: Int,
            val reason: FailureReason,
            val stage: ProgressStage = ProgressStage.WAITING_FOR_PHONE,
            val detail: String? = null,
        ) : Phase
        data object Connected : Phase
    }

    val engine: Engine?
        get() = when (this) {
            Idle -> null
            is Blocked -> request.engine
            is Active -> request.engine
            is Failed -> request.engine
        }

    /** A session is running or being set up (not idle, blocked or failed). */
    val isActive: Boolean get() = this is Active
}

/** A phase is late: what the driver is told, and the recovery under way ([action]). */
data class Notice(
    val kind: Kind,
    val stage: ProgressStage?,
    val message: String,
    val action: RecoveryAction? = null,
) {
    enum class Kind {
        /** Still waiting for the phone after [AdaptiveDeadlines.HINT_MILLIS] (or its deadline). */
        PHONE_NOT_ANSWERING,
        /** A later phase is past [AdaptiveDeadlines.HINT_MILLIS] but not yet past its deadline. */
        SLOW,
        /** A phase passed its deadline and the watchdog applied [Notice.action]. */
        RECOVERING,
    }
}

/** CarLink 10173: an automatic wireless start while a box is on USB (the box connects the phone itself). */
internal fun boxHoldsAutomatic(request: SessionRequest, boxAttached: Boolean): Boolean =
    boxAttached && request.automatic && request.transport == Transport.WIRELESS

/**
 * The one place that runs sessions (design/REBUILD_V2.md §4). Main process, main thread.
 *
 * Rules, each from a failure seen on a real device or in the engine dissections:
 * - One engine at a time; a new session starts only after the previous one's stop completed
 *   (DP F14: starting early let the old teardown stop the new session's service).
 * - Wireless paths come from [WirelessPolicy], re-ordered by this phone's record
 *   ([ConnectionProfiles.rankPaths]); only a path-related failure moves to the next path, and the
 *   path that connected is remembered per phone.
 * - Automatic starts never interrupt a running session and respect the driver's pause.
 * - USB re-enumeration during a USB session is the engine's business, not a new session; a USB
 *   session ends when its phone stays unplugged past the engines' own re-enumeration.
 * - No silent waits (docs/RELIABILITY_AUDIT_2026-10-09.md K2, K4): each phase has a deadline
 *   learnt from this phone ([AdaptiveDeadlines]); the driver is told why it waits after at most
 *   [AdaptiveDeadlines.HINT_MILLIS], and a phase past its deadline gets the next recovery from
 *   [StallPlaybook] (nudge, USB re-switch, retry, fresh Wi-Fi Direct, next path, re-plug, fail).
 */
class SessionManager(
    private val adapters: Map<Engine, EngineAdapter>,
    private val environment: Environment,
    /** Writes the session's settings into the engine; may block (IPC to ":aa"). */
    private val applySettings: (SessionPlan) -> Unit,
    /** Runs [applySettings] off the main thread, in order. */
    private val worker: Executor,
    private val main: Handler = Handler(Looper.getMainLooper()),
    /** Per-phone history: path order, phase deadlines and [health]. */
    private val profiles: ConnectionProfiles = ConnectionProfiles(),
    /** Monotonic time for phase durations and deadlines. */
    private val clock: () -> Long = SystemClock::uptimeMillis,
    /**
     * The session shared by every CarLink process ([SharedOwner]); null keeps this manager on its own
     * (tests that do not need it). Automatic starts claim it in one locked step, #sN comes from it.
     */
    private val owners: SessionOwners? = null,
) {
    /** A timestamp is present only if the AP reported a continuous period with no clients. */
    data class CarHotspotClientReading(val count: Int, val emptySinceMs: Long?)

    interface CarHotspotClientWatch : AutoCloseable {
        fun reading(): CarHotspotClientReading?
    }

    /** Everything [SessionManager] reads from the device and the stored preferences. */
    interface Environment {
        val autoConnectUsb: Boolean
        val autoConnectBluetooth: Boolean
        var autoConnectPaused: Boolean

        /**
         * True when wireless [engine] cannot start on this device: its Bluetooth is an external
         * module the app cannot reach (detect/ExternalBluetoothProbe), and for Android Auto the
         * driver did not opt into the module route (CarPlay has none). Wireless requests are then
         * [Problem.EXTERNAL_BLUETOOTH] before any engine starts, and automatic wireless starts are
         * skipped. USB is never affected.
         */
        fun wirelessUnavailable(engine: Engine): Boolean = false

        /**
         * The stereo-Bluetooth probe may still change its answer (taken before the module started):
         * take it again until it is final or wireless becomes available for [engine], then call
         * [changed] on any thread. No-op when the probe is final.
         */
        fun recheckStereo(engine: Engine, changed: () -> Unit) {}

        /** Problems that prevent [request] on [path] (pre-flight; does not open anything). */
        fun preflight(request: SessionRequest, path: WirelessPath?): List<Problem>
        /** Wireless paths to try for [request], in order (see [WirelessPolicy]). */
        fun wirelessPaths(request: SessionRequest): List<WirelessPath>
        fun wirelessPathChoice(request: SessionRequest): WirelessPathChoice = WirelessPathChoice(wirelessPaths(request))
        /** A CarPlay attempt that never showed a picture is given up in the picture step ([CarPlayHevcMemory]). */
        fun carPlayPictureNeverCame() {}
        /** A CarPlay attempt showed its first picture ([CarPlayHevcMemory]). */
        fun carPlayPictureCame() {}
        /** Remembers that [path] connected for [phoneAddress]. */
        fun rememberWorkingPath(engine: Engine, phoneAddress: String, path: WirelessPath)
        /** A start that began with the remembered head unit server found no server ([PathMemory.headUnitServerMissed]). */
        fun headUnitServerMissed(engine: Engine, phoneAddress: String) {}
        /**
         * Remembers [phoneAddress] as the last phone, with its [name] and, when known for certain,
         * its [kind]. A null [kind] keeps whatever type is stored (a tap is not proof of the type).
         */
        fun rememberPhone(phoneAddress: String, kind: PhoneKind?, name: String? = null)

        /** The USB serial of the phone in [attach] (readable while CarLink has USB permission for it); null when unknown. */
        fun usbSerial(attach: Intent?): String? = null

        /** How long the stereo's Bluetooth module may take to reach the phone for [request]; null when Android's radio is used. */
        fun modulePhoneWaitMillis(request: SessionRequest): Long? = null

        /** Known phones whose Bluetooth is connected to this stereo now (PhoneChoice); none where unknown. */
        fun connectedPhones(): List<PhoneOption> = emptyList()

        /** The phone the stereo's Bluetooth module reported for [engine]'s last link (address, name), if any. */
        fun modulePhone(engine: Engine): Pair<String, String?>? = null
        fun usbPhonePresent(engine: Engine): Boolean
        /** A usable wired phone or enabled box has priority over automatic wireless starts of either engine. */
        fun usbPriorityPresent(): Boolean = autoConnectUsb && Engine.entries.any(::usbPhonePresent)
        /** A confirmed box is present and this attach is not its own USB link. */
        fun boxBlocksOtherUsb(attach: Intent?): Boolean = false
        /** The phone of a USB session was unplugged: bring CarLink's Home back in front. */
        fun returnHome()
        /** Called when an engine becomes engaged or none is (DiAuto's key receivers follow this). */
        fun onEngaged(engine: Engine?)
        fun log(message: String)

        /**
         * Work that gives [request] a head start while the previous engine stops and the engine
         * launches (wireless CarPlay: page the iPhone over Bluetooth, RELIABILITY_AUDIT K3). Calls
         * [done] (any thread) when finished; returns false when it started nothing. The engine is
         * not held for it: its own dial waits for the page ([BluetoothWarmup.awaitPage]).
         */
        fun warmUp(request: SessionRequest, done: () -> Unit): Boolean = false

        /**
         * The car hotspot is off and the driver asked CarLink to switch it on (Settings ›
         * Connection, #36): try once. Calls [done] (any thread) with whether it came on; returns
         * false when it cannot try.
         */
        fun turnOnCarHotspot(done: (Boolean) -> Unit): Boolean = false

        /** Unknown station state is treated as joined so we do not disrupt a phone hotspot. */
        fun stationJoined(): Boolean = true
        fun hasSavedCarHotspotDetails(): Boolean = false

        fun canCheckCarHotspotClients(): Boolean = false
        fun watchCarHotspotClients(): CarHotspotClientWatch? = null
        fun restartEmptyCarHotspot(stillEmpty: () -> Boolean, done: (Boolean) -> Unit): Boolean = false

        /**
         * An Android Auto engine holds a live link on the car hotspot now ([SharedOwner]): the hotspot is
         * on, whatever its reading says, and must never be switched on again under the link.
         */
        fun liveLinkOnCarHotspot(): Boolean = false

        /**
         * Another CarLink process owns the session now: stop this process's watchers of it (wheel keys,
         * car source) without giving the car's source back; the new owner keeps it.
         */
        fun onOwnershipLost() {}

        /** This process took over a running [engine] session from another process ([SessionRequest.adopted]). */
        fun onAdopted(engine: Engine) {}

        /** This screen is on an iPhone's Personal Hotspot now (WifiEnvironment.joinedIphoneHotspot). */
        fun onIphoneHotspot(): Boolean = false
    }

    private val _state = StateBox()
    val state: StateFlow<SessionState> = _state.flow.asStateFlow()

    /** The session state; each change also goes into the shared owner record while this process owns the session. */
    private inner class StateBox {
        val flow = MutableStateFlow<SessionState>(SessionState.Idle)
        var value: SessionState
            get() = flow.value
            set(v) {
                flow.value = v
                publishOwner()
            }
    }

    /** This process's token in the shared owner record while it owns the session; null otherwise. */
    var ownerToken: String? = null
        private set
    private var lastPublished: Pair<OwnerPhase, String?>? = null
    /** An automatic start that waits for another process's session to finish stopping, and who asked. */
    private data class DeferredStart(val request: SessionRequest, val by: String, val traceToResume: Int?)
    private var deferred: DeferredStart? = null

    /** Whether this process owns the running session (always, without a shared record). */
    fun ownsSession(): Boolean = owners == null || ownerToken != null

    /** The session's phase and path into the shared record, when they changed and this process owns it. */
    private fun publishOwner() {
        val o = owners ?: return
        val t = ownerToken ?: return
        val s = _state.value
        val phase = when {
            s is SessionState.Active && s.phase == SessionState.Phase.Connected -> OwnerPhase.CONNECTED
            s is SessionState.Active && s.phase == SessionState.Phase.Starting -> OwnerPhase.STARTING
            s is SessionState.Active -> OwnerPhase.CONNECTING
            running != null || stopping > 0 -> OwnerPhase.STOPPING
            s is SessionState.Blocked && hotspotResumePending -> OwnerPhase.CONNECTING
            else -> OwnerPhase.IDLE
        }
        val path = (s as? SessionState.Active)?.path?.name
        if (lastPublished == phase to path) return
        lastPublished = phase to path
        val owned = runCatching { o.publish(t, phase, path) }.getOrDefault(true)
        when {
            !owned -> {
                ownerToken = null
                lastPublished = null
                main.removeCallbacks(ownerBeat)
                // Another process took the session (the driver asked there): let go of it here.
                if (s.isActive) main.post { onOwnerRecordChanged() }
            }
            phase == OwnerPhase.IDLE -> {
                ownerToken = null
                lastPublished = null
                main.removeCallbacks(ownerBeat)
            }
            else -> {
                main.removeCallbacks(ownerBeat)
                main.postDelayed(ownerBeat, SessionOwners.BEAT_MILLIS)
            }
        }
    }

    /** The owner's sign of life every minute while its session runs. */
    private val ownerBeat: Runnable = Runnable {
        val o = owners ?: return@Runnable
        val t = ownerToken ?: return@Runnable
        if (runCatching { o.beat(t) }.getOrDefault(true)) main.postDelayed(ownerBeat, SessionOwners.BEAT_MILLIS)
        else onOwnerRecordChanged()
    }

    /** Set before [ownerToken] is known: a lost session must be let go once its owner is no longer this process. */
    private var lettingGo = false

    /**
     * The shared record changed (another process announced it, or this one found it lost): run a
     * start that waited for a stop, or let go of a session another process owns now.
     */
    fun onOwnerRecordChanged() {
        val o = owners ?: return
        val r = runCatching { o.read() }.getOrNull() ?: return
        deferred?.let { (request, by, traceToResume) ->
            if (!(r.phase == OwnerPhase.STOPPING && o.live(r))) {
                deferred = null
                main.removeCallbacks(deferredRetry)
                start(request, by, traceToResume)
                return
            }
        }
        val current = _state.value
        if (current.isActive && !lettingGo && ownedElsewhere(current)) return letGo(r)
        // A followed session whose owner gave it up, or an adopted one whose link went: look again now.
        if ((current as? SessionState.Active)?.request?.adopted == true) {
            main.removeCallbacks(adoptedCheck)
            if (ownerToken == null && (r.token.isEmpty() || !o.live(r))) {
                note("the followed session ended in its owner process")
                followerEnded()
            } else {
                main.postDelayed(adoptedCheck, if (ownerToken != null && !o.linkLive(r)) ADOPTED_LINK_GRACE_MILLIS else SessionOwners.BEAT_MILLIS)
            }
        }
    }

    /** This process ran the session (it is not a follower) and the record names another owner now. */
    private fun ownedElsewhere(current: SessionState): Boolean {
        val active = current as? SessionState.Active ?: return false
        if (active.request.adopted && ownerToken == null) return false
        val o = owners ?: return false
        val r = o.read()
        return r.token.isNotEmpty() && r.token != ownerToken && r.ownerPid != o.pid
    }

    /**
     * Another process owns the session now (the driver started one there): this process stops its
     * own watchers without giving the car's source back and goes idle. The Android Auto engine is
     * left running for its new owner; CarPlay's engine lives in this process, so it stops.
     */
    private fun letGo(r: OwnerRecord) {
        lettingGo = true
        try {
            note("session now belongs to pid=${r.ownerPid} #s${r.session}; this process lets go of it")
            environment.onOwnershipLost()
            ownerToken = null
            lastPublished = null
            main.removeCallbacks(ownerBeat)
            clearAutomaticTimeout()
            offeredThisSession.clear()
            token++
            earlyHotspotStart = null
            hotspotResumePending = false
            endAttempt("another process owns the session")
            if (r.session == claimSessionId) traceOpen = false // An ownership handoff, not an ended link.
            else endTrace("ownership transferred to #s${r.session}")
            main.removeCallbacks(usbGoneCheck)
            val engine = running
            running = null
            _state.value = SessionState.Idle
            when (engine) {
                null -> Unit
                Engine.ANDROID_AUTO -> adapters.getValue(engine).forget()
                else -> stopEngine(engine)
            }
        } finally {
            lettingGo = false
        }
    }

    private val deferredRetry = Runnable {
        val (request, by, traceToResume) = deferred ?: return@Runnable
        deferred = null
        start(request, by, traceToResume)
    }

    private val _pendingSwitch = MutableStateFlow<SessionRequest?>(null)

    /** Bluetooth phones already offered during the current session (one offer each). */
    private val offeredThisSession = mutableSetOf<String>()
    /**
     * A second phone was plugged in while another session runs: the driver is asked
     * "Switch to <phone>?" (user decision, 2026-10-09) instead of it taking over by itself.
     */
    val pendingSwitch: StateFlow<SessionRequest?> = _pendingSwitch.asStateFlow()

    /** Each known phone's connection health (success rate, time to picture, last problems). */
    val health: StateFlow<List<PhoneHealth>> get() = profiles.health

    /** Increases with every new session or stop; events from older sessions are ignored. */
    private var token = 0
    /** The request that already tried to switch the car hotspot on: once per start, not per re-check. */
    private var hotspotTriedFor: SessionRequest? = null
    private class EarlyHotspotStart(val token: Int) {
        var resume: (() -> Unit)? = null
    }
    private var earlyHotspotStart: EarlyHotspotStart? = null
    private var hotspotRestartedFor: SessionRequest? = null
    /**
     * The session is blocked on the car hotspot being off and waits for CarLink to switch it on.
     * It is still live then, so the shared record must not go idle and drop [ownerToken] when the
     * previous engine finishes stopping (CS75 2026-12-18: after the hotspot came on, the session
     * connected without owning itself, so the car's source and the wheel keys never followed).
     */
    private var hotspotResumePending = false
    private var running: Engine? = null
    private var stopping = 0
    private val afterStop = ArrayDeque<() -> Unit>()

    /** carlink.log tags each session's lines `#s<n>`. */
    private var sessionId = 0
    private var traceOpen = false
    private var claimSessionId: Int? = null
    /** The engine attempt that currently reports; its events alone count. */
    private var attempt: Attempt? = null
    private var nextAttemptId = 0
    /** Recoveries used in this request, per (path index, phase); a null phase is the whole attempt. */
    private val recoveries = mutableMapOf<Pair<Int, ProgressStage?>, Int>()
    /** The current request has shown a picture at least once. */
    private var everConnected = false
    /** [AdapterEvent.Stalled] restarts used by the current request ([MAX_QUICK_RETRIES]). */
    private var quickRetries = 0
    /** Fresh starts used in this request after the phone's head unit server went silent ([MAX_SERVER_STUCK_RETRIES]). */
    private var serverStuckRetries = 0

    /** When the driver last stopped a session (uptime); see [onUsbPhone]. */
    private var driverStoppedAt = -REENUMERATION_WINDOW_MILLIS
    /** The engine of the USB session the driver last stopped; only its phone re-enumerates. */
    private var driverStoppedUsbEngine: Engine? = null

    /** One engine start on one path, with its phase clock. */
    private class Attempt(
        val request: SessionRequest,
        val plan: SessionPlan,
        val paths: List<WirelessPath?>,
        val index: Int,
        val id: Int,
        now: Long,
    ) {
        /** Adapter start (or the last loss of the picture): the whole-attempt deadline counts from here. */
        var startedAt = now
        var hotspotClients: CarHotspotClientWatch? = null
        var hotspotCheck: Runnable? = null
        var hotspotRestartPending = false
        var failureDuringHotspotRestart: AdapterEvent? = null
        var stage = ProgressStage.WAITING_FOR_PHONE
        var stageSince = now
        var projectionSince: Long? = null
        var step = 1
        var stepCount = 4
        /** Deadlines passed in the current phase. */
        var expiries = 0
        var hinted = false
        var totalFired = false
        var phoneSilent = false
        var connectedOnce = false
        var headUnitServerDetected = false
        /** Avoid disrupting a dedicated discovery run or a connection already accepted by the phone. */
        val viaHeadUnitServer get() = plan.path == WirelessPath.HEADUNIT_SERVER || headUnitServerDetected

        fun failureWithServerGuidance(reason: FailureReason): FailureReason =
            if (headUnitServerDetected && !connectedOnce &&
                (reason == FailureReason.PHONE_DID_NOT_ANSWER || reason == FailureReason.LINK_TOO_WEAK)
            ) FailureReason.HEAD_UNIT_SERVER_STUCK else reason
    }

    /**
     * Remembers a driver stop; only a USB session's stop makes its phone re-enumerate, and only
     * when the phone was still plugged in. A phone that was already unplugged (tablet 2026-10-20:
     * unplugged, Disconnect, plugged in again) is plugged in for real next time.
     */
    private fun markDriverStop(stopped: SessionState) {
        val active = stopped as? SessionState.Active
        driverStoppedUsbEngine = active?.request?.engine
            ?.takeIf { active.request.transport == Transport.USB && environment.usbPhonePresent(it) }
        driverStoppedAt = SystemClock.uptimeMillis()
    }

    private val watchdog = Runnable { onWatchdog() }
    private var automaticStartedAt: Long? = null
    private var automaticPath: WirelessPath? = null
    private var automaticTransitionFrom: WirelessPath? = null
    private val automaticTimeout = Runnable { onAutomaticTimeout() }

    private fun clearAutomaticTimeout() {
        main.removeCallbacks(automaticTimeout)
        automaticStartedAt = null
        automaticPath = null
        automaticTransitionFrom = null
    }

    private fun onAutomaticTimeout() {
        val started = automaticStartedAt ?: return
        val request = when (val state = _state.value) {
            is SessionState.Active -> state.request
            is SessionState.Blocked -> state.request
            else -> return
        }
        val current = attempt
        val previousPath = automaticTransitionFrom
        val path = previousPath ?: automaticPath
        val stage = current?.stage ?: ProgressStage.JOINING_WIFI
        val step = when {
            previousPath != null -> "switching connection paths"
            current == null -> "preparing the network"
            else -> StallPlaybook.phaseName(stage).lowercase()
        }
        val detail = "Automatic connection timed out while $step on ${where(path, request.selfMode)}"
        note("$detail in ${clock() - started} ms")
        stop()
        _state.value = SessionState.Failed(request, path, FailureReason.LINK_TOO_WEAK, detail, stage)
    }

    private val usbGoneCheck = Runnable {
        val current = _state.value as? SessionState.Active ?: return@Runnable
        if (current.request.transport != Transport.USB) return@Runnable
        if (environment.usbPhonePresent(current.request.engine)) return@Runnable
        note("USB phone for ${current.request.engine} unplugged; ending the session")
        // Unplugging is the driver stopping: no automatic start right after (it started the
        // last wireless phone instead on the tablet, 2026-10-09).
        environment.autoConnectPaused = true
        stop()
        environment.returnHome()
    }

    init {
        // A session nobody shows (e.g. Android Auto left running in ":aa" after this process
        // restarted) is stopped: the driver must always see what runs (DA§10.6.1).
        // One still showing a picture is the driver's projection, outliving a main process the
        // system killed on a small stereo: it is kept, not cut off mid-drive (lifecycle audit #1).
        adapters.values.filter { it.hasSession() }.forEach { adapter ->
            stopping++
            adapter.whenOrphanKnown { projecting ->
                main.post {
                    if (projecting) {
                        note("kept a running ${adapter.engine} session after a restart of this process")
                        stopping--
                        adoptRunning(adapter.engine)
                        drainAfterStop()
                    } else if (!adapter.hasSession()) {
                        // Only the engine's process was alive (e.g. prewarmed): nothing to stop.
                        stopping--; drainAfterStop()
                    } else {
                        note("stopping an orphaned ${adapter.engine} session")
                        adapter.stop { stopping--; drainAfterStop() }
                    }
                }
            }
        }
    }

    /**
     * The engine still projects a session this process did not start (the main process restarted,
     * or a quick boot left two of them, CS75 2026-12-16): Home shows it as it is instead of idle, and
     * a driver's stop or switch stops it properly. A live owner elsewhere keeps it and this process
     * follows ([ownsSession] false: no wheel keys, source or watchers here); a dead or unknown owner's
     * session is taken over with its #sN ([SessionOwners.adopt]).
     */
    private fun adoptRunning(engine: Engine) {
        val o = owners ?: return
        if (_state.value !is SessionState.Idle) return
        val r = runCatching { o.read() }.getOrNull() ?: return
        val follow = r.ownerPid > 0 && r.ownerPid != o.pid && o.ownerLive(r) && r.token.isNotEmpty()
        val record = if (follow) r else runCatching { o.adopt(engine.name) }.getOrNull() ?: return
        sessionId = record.session
        claimSessionId = record.session
        traceOpen = !follow
        val path = runCatching { WirelessPath.valueOf(record.path) }.getOrNull()
        val transport = runCatching { Transport.valueOf(record.transport) }.getOrDefault(Transport.WIRELESS)
        val request = SessionRequest(engine, transport, record.phone.ifEmpty { null }, null, adopted = true)
        running = engine
        if (follow) {
            note("following the running $engine session on ${path ?: "an unknown path"}, owned by pid=${r.ownerPid}")
            _state.value = SessionState.Active(request, path, 1, SessionState.Phase.Connected)
            return
        }
        ownerToken = record.token
        lastPublished = OwnerPhase.CONNECTED to record.path.ifEmpty { null }
        note("adopted the running $engine session on ${path ?: "an unknown path"}${if (r.ownerPid > 0 && r.ownerPid != o.pid) " (its owner pid=${r.ownerPid} is gone)" else ""}")
        _state.value = SessionState.Active(request, path, 1, SessionState.Phase.Connected)
        environment.onEngaged(engine)
        environment.onAdopted(engine)
        main.postDelayed(ownerBeat, SessionOwners.BEAT_MILLIS)
        main.postDelayed(adoptedCheck, SessionOwners.BEAT_MILLIS)
    }

    /**
     * An adopted or followed session has no engine events here: the shared record says when it is over.
     * A follower whose owner died takes the session over; an adopted session whose link stayed gone
     * for a minute is stopped (a driver's tap or the phone's Bluetooth starts the next one).
     */
    private val adoptedCheck: Runnable = Runnable {
        val o = owners ?: return@Runnable
        val current = _state.value as? SessionState.Active ?: return@Runnable
        if (!current.request.adopted) return@Runnable
        val r = runCatching { o.read() }.getOrNull() ?: return@Runnable
        when {
            ownerToken == null && (r.token.isEmpty() || !o.live(r)) -> {
                note("the followed session ended in its owner process")
                followerEnded()
            }
            ownerToken == null && !o.ownerLive(r) -> {
                running = null
                _state.value = SessionState.Idle
                adoptRunning(current.request.engine)
            }
            ownerToken != null && !o.linkLive(r) -> {
                note("the adopted ${current.request.engine} session has no live link any more; stopping it")
                stop()
            }
            else -> main.postDelayed(adoptedCheck, SessionOwners.BEAT_MILLIS)
        }
    }

    /** A followed session ended in its owner process: idle here, without touching the engine. */
    private fun followerEnded() {
        val engine = running
        running = null
        _state.value = SessionState.Idle
        engine?.let { adapters.getValue(it).forget() }
    }

    // --- Triggers ------------------------------------------------------------------------------

    /** A phone was plugged in. USB is a deliberate act, so it may replace a wireless session. */
    fun onUsbPhone(kind: PhoneKind, phoneName: String?, attach: Intent?) {
        val engine = kind.engine ?: return
        if (!environment.autoConnectUsb) return note("USB $engine phone: automatic USB start is off")
        if (environment.boxBlocksOtherUsb(attach)) return note("USB $engine phone: an attached box has exclusive automatic priority")
        val current = _state.value
        clearAutomaticWirelessOffers()
        // Both engines re-enumerate the phone on purpose while connecting (CarPlay's
        // configuration switch, Android Auto's accessory switch); each is a new attach.
        if (current is SessionState.Active && current.request.engine == engine && current.request.transport == Transport.USB) {
            // A different phone (another serial) swapped onto the cable is not a re-enumeration:
            // the driver is offered it, and the old phone's session ends when it is found gone.
            val was = environment.usbSerial(current.request.usbAttach)
            val now = environment.usbSerial(attach)
            if (was != null && now != null && was != now) {
                note("USB $engine phone with another serial during the $engine session; asking the driver")
                _pendingSwitch.value = SessionRequest(engine, Transport.USB, null, phoneName, attach)
                return
            }
            main.removeCallbacks(usbGoneCheck)
            return note("USB re-attach during the $engine session; left to the engine")
        }
        // Stopping a USB session re-enumerates the phone too; that is not the driver plugging in.
        // A real re-plug after stopping a wireless session (or the other phone) is honoured at once.
        if (driverStoppedUsbEngine == engine && SystemClock.uptimeMillis() - driverStoppedAt < REENUMERATION_WINDOW_MILLIS) {
            return note("USB $engine attach right after the driver stopped; not restarting")
        }
        val request = SessionRequest(engine, Transport.USB, null, phoneName, attach)
        if (current is SessionState.Active) {
            // The driver's cable has priority over an automatically selected wireless projection,
            // even when the cable is the other engine. start() still serializes engine teardown.
            if (current.request.automatic && current.request.transport == Transport.WIRELESS) {
                note("USB $engine phone takes priority over automatic wireless ${current.request.engine}")
                _pendingSwitch.value = null
                return start(request)
            }
            // Plugging in the phone a wireless attempt of the same engine is still reaching is the
            // driver choosing the cable: no question (RELIABILITY_AUDIT K14: 2.5-3 s and a tap).
            // Only the same phone, by name where both sides know it: a passenger's phone plugged in to
            // charge is a different phone and is offered instead (connection audit #6).
            val sameName = phoneName == null || current.request.phoneName == null ||
                phoneName.trim().equals(current.request.phoneName.trim(), ignoreCase = true)
            if (current.request.engine == engine && current.request.transport == Transport.WIRELESS &&
                current.phase != SessionState.Phase.Connected && sameName) {
                note("USB $engine phone while the wireless $engine attempt is still connecting; switching to USB")
                _pendingSwitch.value = null
                return start(request)
            }
            note("USB $engine phone while a ${current.request.engine} session runs; asking the driver")
            _pendingSwitch.value = request
            return
        }
        start(request)
    }

    /** The driver answered "Switch" to [pendingSwitch]. */
    fun acceptSwitch() {
        val request = _pendingSwitch.value ?: return
        _pendingSwitch.value = null
        environment.autoConnectPaused = false
        start(request)
    }

    /** The driver answered "Not now": the running session stays; the phone waits until picked. */
    fun declineSwitch() {
        _pendingSwitch.value?.let { note("driver kept the ${_state.value.engine} session") }
        _pendingSwitch.value = null
    }

    /** A USB device left. A USB session whose phone does not come back within the grace ends. */
    fun onUsbDetached() {
        _pendingSwitch.value?.let { pending ->
            main.postDelayed({
                if (_pendingSwitch.value === pending && !environment.usbPhonePresent(pending.engine)) _pendingSwitch.value = null
            }, USB_GONE_GRACE_MILLIS)
        }
        // A USB request that was blocked or failed belongs to the phone that left: once it stays
        // unplugged, Home shows its normal screen again instead of the old problem.
        val shown = _state.value
        val usbRequest = (shown as? SessionState.Blocked)?.request ?: (shown as? SessionState.Failed)?.request
        if (usbRequest?.transport == Transport.USB) {
            main.postDelayed({
                if (_state.value === shown && !environment.usbPhonePresent(usbRequest.engine)) {
                    note("USB phone for ${usbRequest.engine} unplugged; clearing its ${shown.javaClass.simpleName.lowercase()} state")
                    stop()
                }
            }, USB_GONE_GRACE_MILLIS)
            return
        }
        val current = shown as? SessionState.Active ?: return
        if (current.request.transport != Transport.USB) return
        main.removeCallbacks(usbGoneCheck)
        // While connecting, the engines re-enumerate the phone on purpose; once projecting they do
        // not, so an unplug then returns to Home almost at once (user request, 2026-10-09). A
        // session that showed a picture and is now retrying is past its re-enumeration too (K15).
        val grace = when {
            current.phase == SessionState.Phase.Connected || everConnected -> USB_GONE_CONNECTED_GRACE_MILLIS
            // The AA accessory can disappear for 5–6 s when an AI Box reconnects (10208,
            // 2026-12-26, #s4/#s8/#s10/#s14). Its Android IDs also belong to ordinary phones.
            // Keep the first wired AA session alive for the same window as USB priority.
            // Never extend a disconnect after a picture, or change CarPlay's grace.
            current.request.engine == Engine.ANDROID_AUTO -> USB_GONE_AA_START_GRACE_MILLIS
            else -> USB_GONE_GRACE_MILLIS
        }
        main.postDelayed(usbGoneCheck, grace)
    }

    /** A paired phone's Bluetooth link came up. Never interrupts a running session. */
    fun onBluetoothPhone(address: String, kind: PhoneKind, phoneName: String?) {
        val engine = kind.engine ?: return
        when {
            !environment.autoConnectBluetooth -> note("Bluetooth $engine phone: automatic start is off")
            // Nothing wireless can start here; neither a start nor a switch offer would help.
            environment.wirelessUnavailable(engine) -> note("Bluetooth $engine phone: wireless is not available on this stereo")
            environment.autoConnectPaused -> note("Bluetooth $engine phone: paused by the driver")
            usbHoldsAutomatic() -> {
                clearAutomaticWirelessOffers()
                note("Bluetooth $engine phone: USB has priority; automatic wireless skipped")
            }
            _state.value.isActive -> {
                // Another phone reached the car while one is projecting: offer it, never take over
                // (user request, 2026-10-09: "show that a device is available to switch").
                val current = (_state.value as SessionState.Active).request
                val samePhone = current.phoneAddress?.equals(address, ignoreCase = true) == true
                if (!samePhone && _pendingSwitch.value?.phoneAddress?.equals(address, ignoreCase = true) != true &&
                    address !in offeredThisSession) {
                    offeredThisSession += address
                    note("Bluetooth $engine phone while a ${current.engine} session runs; offering a switch")
                    _pendingSwitch.value = SessionRequest(engine, Transport.WIRELESS, address, phoneName)
                }
            }
            else -> {
                // Another phone of the other kind connected too (both phones in the car): ask, as Home does.
                val others = environment.connectedPhones().filterNot { it.address.equals(address, ignoreCase = true) }
                val decision = PhoneChoice.decide(others + PhoneOption(address, phoneName, kind, present = true), address)
                if (decision is PhoneChoice.Decision.Ask) {
                    note("Bluetooth $engine phone while a phone of the other kind is connected too; asking the driver")
                    _pendingChoice.value = decision.phones
                } else start(SessionRequest(engine, Transport.WIRELESS, address, phoneName, automatic = true), "bluetooth")
            }
        }
    }

    /**
     * A phone of [engine] is plugged in and USB starts by itself: an automatic wireless start would
     * put it on Wi-Fi Direct or the car hotspot while it is on the cable (issue #4). The driver can
     * still choose wireless with Connect.
     */
    private fun usbHoldsAutomatic(): Boolean = environment.usbPriorityPresent() ||
        com.carlink.core.autokit.AutoKitRoute.holdsSession() ||
        (_state.value as? SessionState.Active)?.request?.transport == Transport.USB

    private fun clearAutomaticWirelessOffers() {
        _pendingChoice.value = null
        if (_pendingSwitch.value?.transport == Transport.WIRELESS) _pendingSwitch.value = null
    }

    /** Observe the inventory before routing attaches; the real environment retains a short re-enumeration hold. */
    fun onUsbInventoryChanged() {
        if (usbHoldsAutomatic()) clearAutomaticWirelessOffers()
    }

    /** AutoKit owns a separate activity. Yield only an automatically selected wireless request. */
    fun yieldAutomaticWirelessToBox(open: () -> Unit): Boolean {
        val request = when (val current = _state.value) {
            is SessionState.Active -> current.request
            is SessionState.Blocked -> current.request
            else -> return false
        }
        if (!request.automatic || request.transport != Transport.WIRELESS) return false
        note("USB box takes priority over automatic wireless ${request.engine}")
        clearAutomaticWirelessOffers()
        stop()
        val expected = token
        whenEnginesStopped {
            main.post {
                if (token == expected && _state.value == SessionState.Idle) open()
            }
        }
        return true
    }

    /**
     * This screen lost [address]'s Bluetooth pairing (detect/PairingLoss). Shown on Home as a
     * blocked request; an attempt still connecting that phone stops, since it cannot succeed.
     */
    fun onPairingLost(address: String, kind: PhoneKind, phoneName: String?) {
        val engine = kind.engine ?: return
        val current = _state.value
        if (current is SessionState.Active) {
            val samePhone = current.request.phoneAddress?.equals(address, ignoreCase = true) == true
            if (!samePhone || current.phase == SessionState.Phase.Connected) return note("Bluetooth pairing lost for another or a connected phone")
            stop()
        }
        note("$engine blocked: this screen's Bluetooth pairing with the phone was lost")
        _state.value = SessionState.Blocked(SessionRequest(engine, Transport.WIRELESS, address, phoneName), listOf(Problem.PAIRING_LOST))
    }

    /**
     * Home came to the front (app opened, screen woke): start the last-used phone wirelessly, as a
     * car head unit does on power-up, so the driver does not wait for a tap. A tablet is not a
     * Bluetooth car kit, so the phone never connects to it by itself (DA§11.3). Same rules as a
     * Bluetooth wake, plus: only from idle, at most once per [HOME_AUTO_START_COOLDOWN_MILLIS].
     */
    fun onHomeShown(address: String?, kind: PhoneKind?, phoneName: String?, by: String = "home") {
        val engine = kind?.engine ?: return
        if (address == null) return
        val now = SystemClock.uptimeMillis()
        when {
            !environment.autoConnectBluetooth || environment.autoConnectPaused -> return
            _state.value !is SessionState.Idle -> return
            // No Bluetooth attempt and no Wi-Fi Direct churn on a stereo where wireless cannot start.
            environment.wirelessUnavailable(engine) -> return note("Home shown: wireless is not available on this stereo; not connecting")
            usbHoldsAutomatic() -> {
                clearAutomaticWirelessOffers()
                return note("Home shown: USB has priority; automatic wireless skipped")
            }
            now - lastHomeAutoStart < HOME_AUTO_START_COOLDOWN_MILLIS -> return
            // Home coming back because a session just ended is not "the car started".
            now - lastSessionEndedAt < HOME_AUTO_START_COOLDOWN_MILLIS -> return
            else -> {
                lastHomeAutoStart = now
                note("Home shown: connecting the last phone ($engine)")
                start(SessionRequest(engine, Transport.WIRELESS, address, phoneName, automatic = true), by)
            }
        }
    }

    private val _pendingChoice = MutableStateFlow<List<PhoneOption>?>(null)

    /** Phones of both kinds could connect: Home asks the driver which one (PhoneChoice). */
    val pendingChoice: StateFlow<List<PhoneOption>?> = _pendingChoice.asStateFlow()

    /**
     * Home's automatic start with every phone it could connect: one phone (or the last phone) starts
     * as in [onHomeShown]; an iPhone and an Android phone both in reach make Home ask instead.
     */
    fun onHomeShown(options: List<PhoneOption>, lastPhone: String?, by: String = "home") {
        val now = SystemClock.uptimeMillis()
        if (!environment.autoConnectBluetooth || environment.autoConnectPaused || _state.value !is SessionState.Idle) return
        // Phones that cannot start wirelessly here (or are on USB) are no candidates.
        if (usbHoldsAutomatic()) {
            clearAutomaticWirelessOffers()
            return note("Home shown: USB has priority; automatic wireless skipped")
        }
        val usable = options.filter { o -> o.kind.engine?.let { !environment.wirelessUnavailable(it) } == true }
        when (val decision = PhoneChoice.decide(usable, lastPhone)) {
            is PhoneChoice.Decision.Start -> onHomeShown(decision.phone.address, decision.phone.kind, decision.phone.name, by)
            is PhoneChoice.Decision.Ask -> {
                if (now - lastHomeAutoStart < HOME_AUTO_START_COOLDOWN_MILLIS) return
                if (now - lastSessionEndedAt < HOME_AUTO_START_COOLDOWN_MILLIS) return
                lastHomeAutoStart = now
                note("Home shown: ${decision.phones.size} phones of both kinds could connect; asking the driver")
                _pendingChoice.value = decision.phones
            }
            PhoneChoice.Decision.Nothing -> Unit
        }
    }

    /** The driver picked [phone] in Home's "Which phone?" question. */
    fun choosePhone(phone: PhoneOption) {
        _pendingChoice.value = null
        connect(phone.address, phone.kind, phone.name)
    }

    /** The driver closed the question: nothing starts until they pick a phone. */
    fun dismissChoice() {
        _pendingChoice.value = null
    }

    private var lastHomeAutoStart = -HOME_AUTO_START_COOLDOWN_MILLIS
    private var lastSessionEndedAt = -HOME_AUTO_START_COOLDOWN_MILLIS

    /**
     * The stereo reported ACC on (HeadUnitSignals): the car did start, so the next Home-shown start
     * is not held back by the cooldowns, which only guess that (uptime stops while the stereo sleeps,
     * so the session that ended at ACC off still looks recent). The driver's pause still holds.
     */
    fun onCarStarted() {
        lastHomeAutoStart = -HOME_AUTO_START_COOLDOWN_MILLIS
        lastSessionEndedAt = -HOME_AUTO_START_COOLDOWN_MILLIS
        note("the stereo reported ACC on")
    }

    /**
     * The driver asked for Android Auto on this screen ([SessionRequest.selfMode]); experimental.
     * Needs no phone, Bluetooth or Wi-Fi, so pre-flight is skipped.
     */
    fun startSelf() {
        _pendingChoice.value = null
        environment.autoConnectPaused = false
        start(SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, null, null, selfMode = true))
    }

    /** The driver asked for this phone. Clears the pause and replaces any running session. */
    fun connect(address: String?, kind: PhoneKind, phoneName: String?, transport: Transport = Transport.WIRELESS,
                aiBox: Boolean = false) {
        val engine = kind.engine ?: return
        _pendingChoice.value = null // the driver chose
        environment.autoConnectPaused = false
        // The kind came from Home's list, which may be an old guess; saving it made the guess stick
        // (an iPhone on a module stereo started as Android Auto on every tap, 2026-11-08). The
        // driver's own type pick is saved by PhonesRepository.setKind; a connection saves proof.
        address?.let { environment.rememberPhone(it, null, phoneName) }
        // The same phone asked again (a second tap, Home's automatic start racing the tap): restarting
        // threw away an attempt 2 s from connected and paid a 6 s Bluetooth warm-up (tablet, 2026-10-20).
        val current = (_state.value as? SessionState.Active)?.request
        if (current != null && !current.selfMode && current.engine == engine && current.transport == transport &&
            current.phoneAddress.equals(address, ignoreCase = true) && (current.aiBox || !aiBox)) {
            return note("$engine already running for this phone; not restarting")
        }
        start(SessionRequest(engine, transport, address, phoneName, aiBox = aiBox))
    }

    /**
     * The driver confirmed that the running USB Android Auto session is the AI Box: starts it once more
     * with the box's settings. Without the attach, whose device is gone since the accessory switch; the
     * engine looks for the plugged-in one, as after Home's box button.
     */
    fun restartAsAiBox() {
        val request = (_state.value as? SessionState.Active)?.request ?: return
        if (request.engine != Engine.ANDROID_AUTO || request.transport != Transport.USB || request.aiBox) return
        note("the driver confirmed the AI Box; restarting USB Android Auto with its settings")
        start(request.copy(usbAttach = null, adopted = false, aiBox = true))
    }

    /**
     * Try the last request again (Home's "Try again", or after the driver fixed a problem). A
     * running attempt restarts, so a setting that applies at the next connection takes effect.
     */
    fun retry() {
        val request = when (val s = _state.value) {
            is SessionState.Blocked -> s.request
            is SessionState.Failed -> s.request
            is SessionState.Active -> s.request
            else -> return
        }
        environment.autoConnectPaused = false
        start(request)
    }

    /**
     * The driver changed a setting (a Wi-Fi password, the connection type): a blocked request
     * checks again at once, so the fix shows without a Try again.
     */
    /** "Forget and re-pair": the phone's connection record goes, so no stale path ranking survives. */
    fun forgetPhone(phoneAddress: String) = profiles.forget(phoneAddress)

    fun onSettingsChanged() {
        val blocked = _state.value as? SessionState.Blocked ?: return
        note("settings changed; checking the blocked request again")
        environment.autoConnectPaused = false // Preserve the existing retry policy.
        start(blocked.request, traceToResume = sessionId)
    }

    /** The stereo-Bluetooth probe changed: a start blocked on the external module starts once wireless is available. */
    fun onStereoProbe() {
        val s = _state.value as? SessionState.Blocked ?: return
        if (Problem.EXTERNAL_BLUETOOTH !in s.problems || environment.wirelessUnavailable(s.request.engine)) return
        note("stereo Bluetooth probe changed; starting the blocked request again")
        start(s.request, traceToResume = sessionId)
    }

    /** The driver cancelled or disconnected: stop, and pause automatic starts until they connect. */
    fun disconnect() {
        note("driver disconnect reason=USER initiator=driver")
        environment.autoConnectPaused = true
        val wasActive = _state.value.isActive
        markDriverStop(_state.value)
        stop()
        // Leave the driver on CarLink's Home, not the system launcher the projection returns to.
        if (wasActive) environment.returnHome()
    }

    /**
     * An automatic start that does not run: it takes no #sN, starts no timer and changes no state.
     * The line names the session that holds it, without this process's own #sN.
     */
    private fun ignoredStart(request: SessionRequest, by: String, why: String, ownerPid: Int?) {
        val owner = ownerPid?.takeIf { it > 0 }?.let { ", owner pid=$it" }.orEmpty()
        val line = if (why.startsWith("deferred")) "start ${request.engine} $why (requested by $by$owner)"
            else "start ${request.engine} ignored: $why (requested by $by$owner)"
        Log.i(TAG, line)
        environment.log(line)
    }

    /** Stops whatever runs and goes idle. */
    fun stop() = stopInternal()

    private fun stopInternal(replacedBy: Int? = null, continueTrace: Boolean = false) {
        if (!continueTrace) {
            if (replacedBy == null) endTrace("stopped") else endTrace("replaced by #s$replacedBy")
        }
        deferred = null
        main.removeCallbacks(deferredRetry)
        clearAutomaticTimeout()
        if (_state.value.isActive) lastSessionEndedAt = SystemClock.uptimeMillis()
        // An offer from a Bluetooth phone must not outlive the session (a late tap started a phone that left);
        // a USB phone still plugged in is offered again on its next attach.
        if (_pendingSwitch.value?.transport != Transport.USB) _pendingSwitch.value = null
        offeredThisSession.clear()
        token++
        earlyHotspotStart = null
        hotspotResumePending = false
        endAttempt("stopped")
        main.removeCallbacks(usbGoneCheck)
        val engine = running
        _state.value = SessionState.Idle
        if (engine != null) {
            running = null
            environment.onEngaged(null)
            stopEngine(engine)
        }
        drainAfterStop()
    }

    // --- Sessions ------------------------------------------------------------------------------

    private fun start(
        request: SessionRequest,
        by: String = if (request.automatic) "auto" else "driver",
        traceToResume: Int? = null,
    ) {
        // Keep the separate AutoKit screen isolated without changing the original AI Box route.
        if (com.carlink.core.autokit.AutoKitRoute.holdsSession()) return ignoredStart(request, by, "AutoKit screen owns the projection; close it first", null)
        // CarLink 10173 (owner's choice): a box on USB connects the phone itself; no automatic wireless start
        // competes with it for the same phone. The box's own USB start and the driver's starts are unchanged.
        if (boxHoldsAutomatic(request, usbHoldsAutomatic())) {
            clearAutomaticWirelessOffers()
            return ignoredStart(request, by, "USB has priority (automatic wireless start skipped)", null)
        }
        val resume = traceOpen && traceToResume == sessionId &&
            (_state.value as? SessionState.Blocked)?.request === request
        val previousClaim = claimSessionId.takeIf { resume }
        // One session for every CarLink process: an automatic start reads, decides and writes "starting"
        // in one locked step (three requests within a second after a quick boot, CS75 2026-12-16).
        val claimed = owners?.let { o ->
            val engine = request.engine.name
            val transport = request.transport.name
            if (!request.automatic) return@let o.claimUser(engine, transport, request.phoneAddress, previousClaim)
            when (val c = runCatching { o.claimAutomatic(engine, transport, request.phoneAddress, previousClaim) }.getOrNull()) {
                is SessionOwners.Claim.Started -> c
                is SessionOwners.Claim.Ignored -> return ignoredStart(request, by,
                    "session #s${c.record.session} already ${c.record.describe()}", c.record.ownerPid)
                is SessionOwners.Claim.Deferred -> {
                    ignoredStart(request, by, "deferred until session #s${c.record.session} has stopped", c.record.ownerPid)
                    deferred = DeferredStart(request, by, traceToResume)
                    main.removeCallbacks(deferredRetry)
                    main.postDelayed(deferredRetry, DEFERRED_RETRY_MILLIS)
                    return
                }
                SessionOwners.Claim.Paused -> return ignoredStart(request, by, "automatic starts are paused by the driver", null)
                // The record could not be read: decide as before (this process's own state).
                null -> null
            }
        }
        _pendingChoice.value = null // a phone is starting: an open "Which phone?" is answered
        val nextTrace = if (resume) sessionId else claimed?.session ?: (sessionId + 1)
        if (!resume) {
            note("start ${request.engine} ${request.transport} known=${request.phoneAddress != null}" +
                (if (owners != null && request.automatic) " (requested by $by)" else ""), nextTrace)
        }
        stopInternal(replacedBy = nextTrace, continueTrace = resume)
        sessionId = nextTrace
        traceOpen = true
        claimSessionId = claimed?.session
        if (claimed != null) {
            if (resume && claimed.session != sessionId && claimed.session != previousClaim) {
                writeNote("trace #s$sessionId now holds claim #s${claimed.session}")
            }
            ownerToken = claimed.token
            lastPublished = null
        }
        recoveries.clear()
        everConnected = false
        quickRetries = 0
        serverStuckRetries = 0
        fixedWirelessOrderNote = null
        // Before any engine, warm-up or path: a wireless start cannot work on this stereo.
        if (request.transport == Transport.WIRELESS && !request.selfMode && environment.wirelessUnavailable(request.engine)) {
            note("${request.engine} blocked: wireless is not available on this stereo (external Bluetooth module)")
            _state.value = SessionState.Blocked(request, listOf(Problem.EXTERNAL_BLUETOOTH))
            // A probe taken while the car woke said "external module"; the next one, a second later,
            // did not, and the start stayed blocked for 20 min (a contributor's log, 2026-11-15).
            val blockedToken = token
            environment.recheckStereo(request.engine) { main.post { if (blockedToken == token) onStereoProbe() } }
            return
        }
        val paths = if (request.transport == Transport.WIRELESS && !request.selfMode) {
            val choice = environment.wirelessPathChoice(request)
            val policy = choice.paths
            fixedWirelessOrderNote = choice.fixedOrderNote
            if (choice.fixedOrderNote != null) policy
            else profiles.rankPaths(request, policy).also {
                if (it != policy) note("wireless paths $policy re-ordered by this phone's record: $it")
            }
        } else listOf(null)
        if (request.automatic && request.transport == Transport.WIRELESS && !request.selfMode) {
            automaticStartedAt = clock()
            main.postDelayed(automaticTimeout, AUTOMATIC_TIMEOUT_MS)
        }
        begin(request, paths, index = 0, token, warm = true)
    }

    /** Fixed route diagnostics for the current request, retained across its fallback attempts. */
    private var fixedWirelessOrderNote: String? = null

    /**
     * Pages an iPhone over Bluetooth from the moment wireless CarPlay is chosen (RELIABILITY_AUDIT
     * plan item 7), in parallel with the previous engine's stop and the projection's launch.
     */
    private fun warmUp(request: SessionRequest) {
        if (request.engine != Engine.CARPLAY || request.transport != Transport.WIRELESS || request.phoneAddress == null) return
        val sessionToken = token
        val started = clock()
        val began = environment.warmUp(request) {
            main.post { if (sessionToken == token) note("Bluetooth warm-up finished in ${clock() - started} ms") }
        }
        if (began) note("paging the iPhone over Bluetooth while CarPlay starts")
    }

    private fun begin(
        request: SessionRequest,
        paths: List<WirelessPath?>,
        index: Int,
        sessionToken: Int,
        phase: SessionState.Phase = SessionState.Phase.Starting,
        notice: Notice? = null,
        warm: Boolean = false,
    ) {
        if (boxHoldsAutomatic(request, usbHoldsAutomatic())) {
            note("USB has priority; abandoning automatic wireless before preparing a path")
            stop()
            return
        }
        val path = paths[index]
        if (automaticStartedAt != null) automaticPath = path
        val problems = if (request.selfMode) emptyList() else environment.preflight(request, path)
        if (problems.isNotEmpty()) {
            note("${request.engine} blocked on ${where(path, request.selfMode)}: $problems")
            // The hotspot was the only thing missing: switch it on and start again (once per start).
            // The CS75 (Android 9) read the hotspot "off" under a connected session on it, and switching
            // tethering on again could cut that link (2026-12-16).
            val heldByLink = Problem.CAR_HOTSPOT_OFF in problems && environment.liveLinkOnCarHotspot()
            val willTryHotspot = problems == listOf(Problem.CAR_HOTSPOT_OFF) && hotspotTriedFor !== request && !heldByLink
            // Setting Blocked publishes the owner record at once. With no engine running or stopping it
            // would go idle and drop the token before the hotspot try starts, so the wait is marked first.
            val canTryNext = request.automatic && fixedWirelessOrderNote != null && index + 1 < paths.size &&
                problems.all { it == Problem.CAR_HOTSPOT_OFF || it == Problem.CAR_HOTSPOT_DETAILS ||
                    it == Problem.SAME_WIFI_DETAILS || it == Problem.SAME_WIFI_NOT_JOINED }
            val waitingForEarly = earlyHotspotStart?.takeIf {
                it.token == sessionToken && hotspotTriedFor === request && !heldByLink &&
                    path == WirelessPath.CAR_HOTSPOT && problems == listOf(Problem.CAR_HOTSPOT_OFF)
            }
            if (canTryNext && !willTryHotspot && waitingForEarly == null) {
                note("automatic path $path unavailable; trying ${paths[index + 1]}")
                begin(request, paths, index + 1, sessionToken, phase, notice, warm)
                return
            }
            if (willTryHotspot || waitingForEarly != null) hotspotResumePending = true
            _state.value = SessionState.Blocked(request, problems)
            if (waitingForEarly != null) {
                waitingForEarly.resume = { begin(request, paths, index, sessionToken, phase, notice, warm) }
                note("waiting for the early car hotspot start")
                return
            }
            if (heldByLink) note("car hotspot reads off, but a live link runs on it; not switching it on")
            if (willTryHotspot) {
                hotspotTriedFor = request
                val trying = environment.turnOnCarHotspot { on ->
                    main.post {
                        if (sessionToken != token) return@post
                        hotspotResumePending = false
                        if (_state.value !is SessionState.Blocked) return@post
                        note(if (on) "car hotspot is on; starting again" else "could not switch the car hotspot on")
                        if (on) begin(request, paths, index, sessionToken, phase, notice, warm)
                        else if (canTryNext) begin(request, paths, index + 1, sessionToken, phase, notice, warm)
                        else publishOwner() // Not waiting any more: idle, as before.
                    }
                }
                if (trying) {
                    hotspotResumePending = true
                    note("switching the car hotspot on")
                    return
                }
                // The device cannot switch the hotspot on: not waiting, so idle as before.
                hotspotResumePending = false
                if (canTryNext) {
                    begin(request, paths, index + 1, sessionToken, phase, notice, warm)
                    return
                }
                publishOwner()
            }
            clearAutomaticTimeout()
            return
        }
        // Only past the preflight: paging a blocked iPhone brought its Bluetooth link up, which
        // started the same blocked session again, several times a second (issue #20).
        if (warm) warmUp(request)
        val plan = SessionPlan(request.engine, request.transport, path, request.phoneAddress, request.phoneName,
            request.usbAttach, attempt = index + 1, selfMode = request.selfMode, ownerToken = ownerToken, diagnosticSession = sessionId,
            aiBox = request.aiBox)
        _state.value = SessionState.Active(request, path, index + 1, phase, notice)
        running = request.engine
        environment.onEngaged(request.engine)
        main.removeCallbacks(usbGoneCheck)
        whenEnginesStopped {
            if (sessionToken != token) return@whenEnginesStopped
            if (boxHoldsAutomatic(request, usbHoldsAutomatic())) {
                note("USB has priority; abandoning automatic wireless before settings")
                stop()
                return@whenEnginesStopped
            }
            worker.execute {
                runCatching { applySettings(plan) }.onFailure { Log.w(TAG, "could not apply settings", it) }
                main.post {
                    if (sessionToken != token) return@post
                    if (boxHoldsAutomatic(request, usbHoldsAutomatic())) {
                        note("USB has priority; abandoning automatic wireless before engine start")
                        stop()
                        return@post
                    }
                    val a = Attempt(request, plan, paths, index, ++nextAttemptId, clock())
                    automaticTransitionFrom = null
                    attempt = a
                    automaticStartedAt?.let { note("automatic attempt ${a.id} preparation took ${a.startedAt - it} ms from start") }
                    fixedWirelessOrderNote?.let { note(it) }
                    note("${plan.engine} starting on ${where(path, plan.selfMode)} (attempt ${plan.attempt})")
                    adapters.getValue(plan.engine).start(plan) { event -> main.post { onEvent(a, event) } }
                    armWatchdog()
                    checkCarHotspotClients(a)
                    // The remembered head unit server goes first with the usual paths behind it.
                    if (path == WirelessPath.HEADUNIT_SERVER && index + 1 < paths.size) {
                        main.postDelayed({ onServerFirstTimeout(a) }, SERVER_FIRST_MILLIS)
                        startCarHotspotEarly(request, paths, index, sessionToken)
                    }
                }
            }
        }
    }

    private fun startCarHotspotEarly(request: SessionRequest, paths: List<WirelessPath?>, index: Int, sessionToken: Int) {
        if (request.engine != Engine.ANDROID_AUTO || request.transport != Transport.WIRELESS || request.selfMode ||
            WirelessPath.CAR_HOTSPOT !in paths.drop(index + 1) || hotspotTriedFor === request ||
            environment.stationJoined() || environment.liveLinkOnCarHotspot() || !environment.hasSavedCarHotspotDetails() ||
            environment.preflight(request, WirelessPath.CAR_HOTSPOT) != listOf(Problem.CAR_HOTSPOT_OFF)) return

        val start = EarlyHotspotStart(sessionToken)
        earlyHotspotStart = start
        hotspotTriedFor = request
        note("switching the car hotspot on early (this unit is on no Wi-Fi)")
        val trying = environment.turnOnCarHotspot { on ->
            main.post {
                if (sessionToken != token || earlyHotspotStart !== start) return@post
                earlyHotspotStart = null
                note(if (on) "car hotspot is on (early)" else "could not switch the car hotspot on (early)")
                // Do not disturb the server attempt. Resume only if its fallback is already waiting.
                start.resume?.let { resume ->
                    hotspotResumePending = false
                    if (_state.value is SessionState.Blocked) resume()
                    publishOwner()
                }
            }
        }
        if (!trying) {
            // Permission or the automatic-start setting may forbid this. Keep the normal fallback.
            earlyHotspotStart = null
            hotspotTriedFor = null
            note("could not switch the car hotspot on (early)")
        }
    }

    private fun checkCarHotspotClients(a: Attempt) {
        if (a.plan.engine != Engine.ANDROID_AUTO || a.plan.path != WirelessPath.CAR_HOTSPOT ||
            hotspotRestartedFor === a.request || !environment.canCheckCarHotspotClients() ||
            environment.liveLinkOnCarHotspot()) return
        val watch = environment.watchCarHotspotClients()
        a.hotspotClients = watch
        if (watch == null) {
            note("car hotspot associated clients=unknown; not restarting")
            return
        }
        fun stillEmpty(): Boolean {
            val reading = watch.reading() ?: return false
            val since = reading.emptySinceMs ?: return false
            return attempt === a && !a.connectedOnce && !a.headUnitServerDetected &&
                !environment.liveLinkOnCarHotspot() && reading.count == 0 &&
                clock() - maxOf(a.startedAt, since) >= HOTSPOT_EMPTY_MILLIS
        }
        val check = object : Runnable {
            override fun run() {
                if (attempt !== a || a.connectedOnce || a.headUnitServerDetected) return
                val reading = watch.reading()
                val count = reading?.count
                note("car hotspot associated clients=${count ?: "unknown"}")
                val since = reading?.emptySinceMs
                val now = clock()
                if (since != null) {
                    val due = maxOf(a.startedAt, since) + HOTSPOT_EMPTY_MILLIS
                    if (due > now) {
                        main.postDelayed(this, due - now)
                        return
                    }
                }
                if (!stillEmpty()) {
                    releaseHotspotWatch(a)
                    return
                }
                hotspotRestartedFor = a.request
                val accepted = environment.restartEmptyCarHotspot(::stillEmpty) { on ->
                    main.post {
                        if (attempt !== a) return@post
                        a.hotspotRestartPending = false
                        note(if (on) "car hotspot restarted: on" else "car hotspot restarted: failed")
                        if (_state.value !is SessionState.Active) return@post
                        if (on && !a.connectedOnce && !a.headUnitServerDetected) {
                            // A fresh attempt gives the phone its ordinary full window, only once.
                            if (automaticStartedAt != null) {
                                main.removeCallbacks(automaticTimeout)
                                main.postDelayed(automaticTimeout, HOTSPOT_RETRY_MILLIS)
                            }
                            recoveries.keys.removeAll { it.first == a.index }
                            replaceAttempt(a, a.index, SessionState.Phase.Starting, notice = null)
                        } else {
                            val failure = a.failureDuringHotspotRestart
                            if (failure != null) onEvent(a, failure) else armWatchdog()
                        }
                    }
                }
                releaseHotspotWatch(a)
                if (accepted) {
                    a.hotspotRestartPending = true
                    main.removeCallbacks(watchdog)
                    note("car hotspot is on but nobody joined in 20 s; restarting it")
                }
            }
        }
        a.hotspotCheck = check
        main.postDelayed(check, HOTSPOT_EMPTY_MILLIS)
    }

    private fun releaseHotspotWatch(a: Attempt) {
        a.hotspotCheck?.let { main.removeCallbacks(it) }
        a.hotspotCheck = null
        a.hotspotClients?.close()
        a.hotspotClients = null
    }

    private fun onEvent(a: Attempt, event: AdapterEvent) {
        if (attempt !== a) return ignored(a, event, "attempt ${attempt?.id ?: "none"} is current")
        val current = _state.value as? SessionState.Active ?: return ignored(a, event, "the session is ${_state.value.javaClass.simpleName}")
        if (a.hotspotRestartPending && (event is AdapterEvent.Failed || event is AdapterEvent.Stalled ||
                event is AdapterEvent.Restart || (event is AdapterEvent.Ended && !event.byUser))) {
            // The original engine can time out while the AP cycles. Keep its failure if the
            // restart fails, but do not let it terminate a successful, fresh attempt.
            a.failureDuringHotspotRestart = event
            return
        }
        val request = a.request
        val plan = a.plan
        when (event) {
            is AdapterEvent.Progress -> onProgress(a, current, event)
            is AdapterEvent.Retrying -> {
                val now = clock()
                val next = a.index + 1
                if (wifiDirectGroupFailed(plan, current, event) && next < a.paths.size) {
                    // CarPlay on Wi-Fi Direct could not make its group: DiPlay would retry it without
                    // end while the watchdog nudged and gave up as "did not answer" (CS75 logs,
                    // 2026-12-15). The next path is tried in the same session instead.
                    recordFailure(a, event.reason.name, a.stage, event.detail)
                    note("${plan.engine} on ${plan.path} could not set up its Wi-Fi (${event.reason}); trying ${a.paths[next]}")
                    replaceAttempt(a, next, SessionState.Phase.Retrying(next + 1, event.reason, a.stage,
                        event.detail ?: event.reason.retryText(plan.engine)), notice = null)
                    return
                }
                if (current.phase == SessionState.Phase.Connected) {
                    // The picture was lost and the engine reconnects: a new wait, with fresh deadlines.
                    a.startedAt = now
                    a.totalFired = false
                    enterStage(a, ProgressStage.WAITING_FOR_PHONE, now)
                }
                val detail = event.detail ?: event.reason.retryText(plan.engine)
                note("${plan.engine} retrying at ${a.stage} (attempt ${event.attempt}, ${event.reason}: $detail)")
                _state.value = current.copy(phase = SessionState.Phase.Retrying(event.attempt, event.reason, a.stage, detail))
                armWatchdog()
            }
            AdapterEvent.Connected -> {
                releaseHotspotWatch(a)
                val now = clock()
                main.removeCallbacks(watchdog)
                val took = now - a.startedAt
                automaticStartedAt?.let { note("automatic attempt ${a.id} first frame in ${now - it} ms from start") }
                clearAutomaticTimeout()
                // Wi-Fi Direct was selected but the phone's own head unit server answered: the P2P
                // link was never proven, so neither the profile nor the remembered path credit Direct.
                val directViaPhoneServer = plan.engine == Engine.ANDROID_AUTO &&
                    plan.path == WirelessPath.WIFI_DIRECT && a.viaHeadUnitServer
                if (!a.connectedOnce) {
                    a.connectedOnce = true
                    if (plan.engine == Engine.CARPLAY) environment.carPlayPictureCame()
                    profiles.recordStage(request, plan.path, a.stage, now - a.stageSince)
                    if (!directViaPhoneServer) profiles.recordSuccess(request, plan.path, took)
                }
                everConnected = true
                if (directViaPhoneServer) {
                    note("${plan.engine} connected via phone's head unit server in $took ms (Wi-Fi Direct selected; P2P not verified)")
                    // The server is what works for this phone: the next start begins with it alone.
                    request.phoneAddress?.let { environment.rememberWorkingPath(plan.engine, it, WirelessPath.HEADUNIT_SERVER) }
                } else {
                    note("${plan.engine} connected on ${where(plan.path, plan.selfMode)} in $took ms")
                    if (plan.path != null && request.phoneAddress != null) {
                        // Android Auto that went through the phone's head unit server on a shared
                        // network or hotspot: the server, not the path, is what worked.
                        val worked = if (plan.engine == Engine.ANDROID_AUTO && a.headUnitServerDetected)
                            WirelessPath.HEADUNIT_SERVER else plan.path
                        environment.rememberWorkingPath(plan.engine, request.phoneAddress, worked)
                    }
                }
                val kind = if (plan.engine == Engine.CARPLAY) PhoneKind.IPHONE else PhoneKind.ANDROID
                request.phoneAddress?.let { environment.rememberPhone(it, kind, request.phoneName) }
                // A phone reached through the stereo's module is remembered with the module's own report.
                environment.modulePhone(plan.engine)?.let { (address, name) ->
                    if (address != request.phoneAddress) environment.rememberPhone(address, kind, name)
                }
                _state.value = current.copy(phase = SessionState.Phase.Connected, notice = null)
            }
            AdapterEvent.ViaHeadUnitServer -> {
                if (!a.headUnitServerDetected) note("${plan.engine}: found the phone's head unit server on ${plan.path ?: "USB"}; connecting through it")
                a.headUnitServerDetected = true
                releaseHotspotWatch(a)
            }
            is AdapterEvent.Stalled -> {
                val now = clock()
                note("${plan.engine} stuck at ${a.stage} after ${now - a.stageSince} ms: ${event.detail}")
                noPicture(a)
                // A restart would drop the head unit server's only connection (it stays deaf after).
                if (a.viaHeadUnitServer) return
                if (quickRetries < MAX_QUICK_RETRIES) {
                    quickRetries++
                    recordFailure(a, event.reason.name, a.stage, event.detail)
                    replaceAttempt(a, a.index, SessionState.Phase.Retrying(a.index + 1, event.reason, a.stage, event.detail), notice = null)
                } else {
                    // Out of quick restarts: the phase's playbook decides now, not at its deadline.
                    a.expiries++
                    recover(a, a.stage, now - a.stageSince, stageDeadline(a))
                }
            }
            is AdapterEvent.Restart -> {
                note("${plan.engine} restarting on ${where(plan.path, plan.selfMode)}: ${event.detail}")
                // The session ran, so its Wi-Fi Direct group works: the restart reads it instead of making one.
                replaceAttempt(a, a.index, SessionState.Phase.Starting, notice = null, networkSuspect = false)
            }
            is AdapterEvent.Ended -> {
                note("${plan.engine} session ended${if (event.byUser) " by the driver" else ""}")
                // The phone left (unplugged, or gone from the car's Wi-Fi and Bluetooth): Home, not
                // the engine's waiting screen.
                if (!event.byUser && (request.transport == Transport.WIRELESS || !environment.usbPhonePresent(plan.engine))) {
                    environment.returnHome()
                }
                if (event.byUser) environment.autoConnectPaused = true
                // Stopping re-enumerates a phone still on USB; that attach is not a new plug-in, by
                // the driver's stop or the engine's own end alike (else: restart loop).
                markDriverStop(current)
                stop()
            }
            is AdapterEvent.Refused -> {
                // Another session holds a live link in the engine: drop this start, leave that one alone.
                note("${plan.engine} start refused by the engine: ${event.detail}; ignored, the running session stays")
                clearAutomaticTimeout()
                token++
                earlyHotspotStart = null
                hotspotResumePending = false
                endTrace("refused by the engine")
                endAttempt("refused by the engine")
                running = null
                adapters.getValue(plan.engine).forget()
                _state.value = SessionState.Idle
                ownerToken?.let { t -> runCatching { owners?.publish(t, OwnerPhase.IDLE, null) } }
                ownerToken = null
                lastPublished = null
                main.removeCallbacks(ownerBeat)
            }
            is AdapterEvent.Failed -> {
                val reason = a.failureWithServerGuidance(event.reason)
                recordFailure(a, reason.name, a.stage, event.detail)
                val next = a.index + 1
                if (retryStuckServer(a, reason, event.detail)) return
                if (reason.pathRelated && next < a.paths.size) {
                    note("${plan.engine} on ${plan.path} failed (${event.reason}${event.detail?.let { ": $it" } ?: ""}); trying ${a.paths[next]}")
                    // Same session for the driver: keep showing progress, not a failure.
                    replaceAttempt(a, next, SessionState.Phase.Retrying(next + 1, event.reason, a.stage,
                        event.detail ?: event.reason.retryText(plan.engine)), notice = null)
                } else {
                    failSession(a, reason, event.detail)
                }
            }
        }
    }

    /**
     * An attempt on [a]'s path ended without a picture: it counts in this phone's record (the path
     * ranking), except CarPlay on Same Wi-Fi over an iPhone's Personal Hotspot. That failure is the
     * network's (5 of 5 in the owner's car), not the path's, and would push Same Wi-Fi down on the
     * networks where it works.
     */
    private fun recordFailure(a: Attempt, kind: String, stage: ProgressStage?, detail: String?) {
        if (a.plan.engine == Engine.CARPLAY && a.plan.path == WirelessPath.SAME_WIFI && environment.onIphoneHotspot()) {
            note("${a.plan.engine} on SAME_WIFI failed on an iPhone Personal Hotspot ($kind); not counted against Same Wi-Fi")
            return
        }
        profiles.recordFailure(a.request, a.plan.path, kind, stage, detail)
    }

    /** A CarPlay Wi-Fi Direct start whose group could not be made, before any picture. */
    private fun wifiDirectGroupFailed(plan: SessionPlan, current: SessionState.Active, event: AdapterEvent.Retrying): Boolean =
        plan.engine == Engine.CARPLAY && plan.path == WirelessPath.WIFI_DIRECT &&
            event.reason == FailureReason.WIFI_SETUP_FAILED && current.phase != SessionState.Phase.Connected

    /**
     * Diagnostics only: an engine event for an attempt that is no longer current. A CS75 log
     * (2026-12-09) showed CarPlay lines for a session after it had failed; this says which.
     */
    private fun ignored(a: Attempt, event: AdapterEvent, why: String) {
        if (event is AdapterEvent.Progress) return
        note("${a.plan.engine} ignored ${event.javaClass.simpleName} from attempt ${a.id}: $why", a.plan.diagnosticSession ?: sessionId)
    }

    private fun onProgress(a: Attempt, current: SessionState.Active, event: AdapterEvent.Progress) {
        val now = clock()
        val stage = ConnectionProfiles.normalize(event.stage)
        a.step = event.step
        a.stepCount = event.stepCount
        var notice = current.notice
        if (stage != a.stage) {
            if (order(stage) > order(a.stage)) {
                // Real progress: the phase that ended is a sample for this phone's deadlines, and
                // whatever the driver was told about it no longer applies.
                if (!a.connectedOnce) profiles.recordStage(a.request, a.plan.path, a.stage, now - a.stageSince)
                notice = null
                a.phoneSilent = false
            }
            enterStage(a, stage, now)
            armWatchdog()
        }
        val shown = if (a.phoneSilent && stage == ProgressStage.WAITING_FOR_PHONE) ProgressStage.PHONE_NOT_ANSWERING else event.stage
        _state.value = current.copy(phase = SessionState.Phase.Progress(event.step, event.stepCount, shown), notice = notice)
    }

    private fun enterStage(a: Attempt, stage: ProgressStage, now: Long) {
        a.stage = stage
        a.stageSince = now
        if (stage == ProgressStage.STARTING_PROJECTION && a.projectionSince == null) {
            a.projectionSince = now
            note("attempt ${a.id} starting projection ${now - a.startedAt} ms after adapter start")
        }
        a.expiries = 0
        a.hinted = false
    }

    // --- Stall watchdog ------------------------------------------------------------------------

    private fun stageDeadline(a: Attempt): Long {
        val usual = profiles.deadline(a.request, a.plan.path, a.stage)
        return moduleWait(a)?.let { maxOf(usual, it) } ?: usual
    }

    /**
     * A stereo's Bluetooth module pages the phone itself and takes up to its own wait (a cold page
     * took 25 s): saying "not answering" at 10 s made drivers tap again and restart it.
     */
    private fun moduleWait(a: Attempt): Long? {
        val wait = environment.modulePhoneWaitMillis(a.request) ?: return null
        return when (a.stage) {
            ProgressStage.WAITING_FOR_PHONE, ProgressStage.PHONE_NOT_ANSWERING -> wait
            // Over the module the engine repeats its opener while the phone is silent and ends a
            // dead attempt itself (15 s); a restart at the 6 s floor only redid Wi-Fi Direct (2026-11-04).
            ProgressStage.HANDSHAKE -> MODULE_HANDSHAKE_MILLIS
            else -> null
        }
    }

    private fun hintAfter(a: Attempt, deadline: Long) =
        moduleWait(a)?.takeIf { a.stage != ProgressStage.HANDSHAKE } ?: minOf(AdaptiveDeadlines.HINT_MILLIS, deadline)
    private fun totalDeadline(a: Attempt) = profiles.deadline(a.request, a.plan.path, null)

    private fun armWatchdog() {
        main.removeCallbacks(watchdog)
        val a = attempt ?: return
        if (a.hotspotRestartPending || (_state.value as? SessionState.Active)?.phase == SessionState.Phase.Connected) return
        val deadline = stageDeadline(a)
        var due = a.stageSince + deadline * (a.expiries + 1)
        if (!a.hinted) due = minOf(due, a.stageSince + hintAfter(a, deadline))
        if (!a.totalFired) due = minOf(due, a.startedAt + totalDeadline(a))
        if (automaticStartedAt != null) {
            a.projectionSince?.let { due = minOf(due, it + AUTOMATIC_PROJECTION_TIMEOUT_MS) }
        }
        main.postDelayed(watchdog, (due - clock()).coerceAtLeast(0))
    }

    private fun onWatchdog() {
        val a = attempt ?: return
        val current = _state.value as? SessionState.Active ?: return
        if (current.phase == SessionState.Phase.Connected) return
        val now = clock()
        val projectionSince = a.projectionSince
        if (automaticStartedAt != null && projectionSince != null && now - projectionSince >= AUTOMATIC_PROJECTION_TIMEOUT_MS) {
            noPicture(a)
            onEvent(a, AdapterEvent.Failed(FailureReason.LINK_TOO_WEAK, "Timed out waiting for the first displayed frame"))
            return
        }
        val deadline = stageDeadline(a)
        val inStage = now - a.stageSince
        if (!a.hinted && inStage >= hintAfter(a, deadline)) {
            a.hinted = true
            hint(a, inStage)
        }
        if (inStage >= deadline * (a.expiries + 1)) {
            a.expiries++
            recover(a, a.stage, inStage, deadline)
        }
        if (attempt === a && !a.totalFired && now - a.startedAt >= totalDeadline(a)) {
            a.totalFired = true
            recover(a, null, now - a.startedAt, totalDeadline(a))
        }
        if (attempt === a) armWatchdog()
    }

    /** Tells the driver why it waits (the audit's "never a silent wait over ~10 s"). */
    private fun hint(a: Attempt, waited: Long) {
        val current = _state.value as? SessionState.Active ?: return
        if (a.stage == ProgressStage.WAITING_FOR_PHONE && !a.request.selfMode) {
            a.phoneSilent = true
            note("${a.plan.engine}: the phone has not answered for ${waited / 1000} s")
            val phase = (current.phase as? SessionState.Phase.Progress)
                ?.takeIf { it.stage == ProgressStage.WAITING_FOR_PHONE }?.copy(stage = ProgressStage.PHONE_NOT_ANSWERING)
                ?: current.phase
            _state.value = current.copy(phase = phase, notice = Notice(Notice.Kind.PHONE_NOT_ANSWERING, a.stage,
                "The phone has not answered for ${waited / 1000} s"))
        } else {
            val usual = profiles.usualMillis(a.request, a.plan.path, a.stage)
            val message = "${StallPlaybook.phaseName(a.stage)} is taking longer than usual" +
                (usual?.let { " (usually ${seconds(it)})" } ?: "")
            note("${a.plan.engine}: ${message.replaceFirstChar { it.lowercase() }}, ${waited / 1000} s so far")
            _state.value = current.copy(notice = Notice(Notice.Kind.SLOW, a.stage, message))
        }
    }

    /** Applies the playbook's next action for [stage] (null: the whole attempt). */
    private fun recover(a: Attempt, stage: ProgressStage?, waited: Long, deadline: Long) {
        val plan = a.plan
        val request = a.request
        // Self Mode: a phase deadline only says it is slow, it never tears down (open-headunit
        // SelfLaunchTimeoutPolicy: a link dropped before the version exchange leaves Android Auto's
        // head unit server deaf until restarted by hand). The whole-attempt backstop still gives up.
        if (request.selfMode && stage != null) return note("stall: Android Auto on this screen, ${StallPlaybook.phaseName(stage).lowercase()} has taken $waited ms; still waiting")
        // The phone's head unit server (#70) is the same server Self Mode dials, with the same
        // weakness: a link torn down mid-handshake leaves it deaf until the driver restarts it.
        if (a.viaHeadUnitServer && stage != null) return note("stall: head unit server, ${StallPlaybook.phaseName(stage).lowercase()} has taken $waited ms; still waiting")
        val key = a.index to stage
        val (action, used) = StallPlaybook.next(StallPlaybook.actions(plan.engine, plan.transport, stage),
            recoveries[key] ?: 0, a.index + 1 < a.paths.size)
        recoveries[key] = used
        val usual = profiles.usualMillis(request, plan.path, stage)
        val phaseName = StallPlaybook.phaseName(stage)
        note("stall: ${plan.engine} ${phaseName.lowercase()} on ${where(plan.path, plan.selfMode)} has taken $waited ms " +
            "(deadline $deadline ms${usual?.let { ", usual $it ms" } ?: ""}); $action")
        // Before the restart below writes the next attempt's settings.
        if (action != RecoveryAction.NUDGE && action != RecoveryAction.RESWITCH_USB) noPicture(a)
        val kind = AttemptOutcome.stallKind(stage)
        val what = "$phaseName took ${waited / 1000} s"
        val message = "$what: ${StallPlaybook.actionText(action)}"
        when (action) {
            RecoveryAction.NUDGE, RecoveryAction.RESWITCH_USB -> {
                val applied = adapters.getValue(plan.engine).recover(action)
                profiles.recordProblem(request, plan.path, stage, kind, if (applied) message else "$what; still waiting")
                val current = _state.value as? SessionState.Active ?: return
                // Waiting for the phone: Home keeps saying what to check on it.
                if (current.notice?.kind != Notice.Kind.PHONE_NOT_ANSWERING) {
                    _state.value = current.copy(notice = Notice(Notice.Kind.RECOVERING, stage,
                        if (applied) message else "$what; still waiting", action))
                }
            }
            RecoveryAction.RETRY_STEP, RecoveryAction.RESET_WIFI_DIRECT, RecoveryAction.NEXT_PATH -> {
                recordFailure(a, kind, stage, message)
                val (reason, _) = StallPlaybook.failure(plan.engine, plan.transport, stage, waited)
                val index = if (action == RecoveryAction.NEXT_PATH) a.index + 1 else a.index
                replaceAttempt(a, index, SessionState.Phase.Retrying(index + 1, reason, a.stage, message),
                    Notice(Notice.Kind.RECOVERING, stage, message, action),
                    networkSuspect = action != RecoveryAction.RETRY_STEP || !StallPlaybook.beforeNetwork(stage))
            }
            RecoveryAction.ASK_REPLUG -> {
                recordFailure(a, kind, stage, message)
                failSession(a, FailureReason.USB, "unplug the phone and plug it in again ($what)")
            }
            RecoveryAction.GIVE_UP -> {
                recordFailure(a, kind, stage, message)
                val (reason, detail) = StallPlaybook.failure(plan.engine, plan.transport, stage, waited)
                val guided = a.failureWithServerGuidance(reason)
                if (retryStuckServer(a, guided, detail)) return
                failSession(a, guided, detail)
            }
        }
    }

    /** [a] is given up stalled in CarPlay's picture step, never having shown a frame. */
    private fun noPicture(a: Attempt) {
        if (a.plan.engine == Engine.CARPLAY && a.stage == ProgressStage.STARTING_PROJECTION && !a.connectedOnce) {
            environment.carPlayPictureNeverCame()
        }
    }

    /**
     * The remembered head unit server did not answer: no socket reached it, so nothing on the phone
     * is left half-open (unlike a server that took the connection, which [recover] never tears
     * down). Go on with the usual paths, which still look for the server beside Wi-Fi Direct.
     */
    private fun onServerFirstTimeout(a: Attempt) {
        if (attempt !== a || a.headUnitServerDetected || a.connectedOnce) return
        if (_state.value !is SessionState.Active) return
        val next = a.paths[a.index + 1]
        note("${a.plan.engine}: the head unit server did not answer in ${SERVER_FIRST_MILLIS / 1000} s; trying $next")
        a.request.phoneAddress?.let { environment.headUnitServerMissed(a.plan.engine, it) }
        replaceAttempt(a, a.index + 1, SessionState.Phase.Retrying(a.index + 2, FailureReason.HEAD_UNIT_SERVER_OFF, a.stage,
            "the head unit server did not answer"), notice = null)
    }

    /** Stops [a]'s engine and starts path [index] (the same one, or the next) once it has stopped. */
    private fun replaceAttempt(a: Attempt, index: Int, phase: SessionState.Phase, notice: Notice?, networkSuspect: Boolean = true) {
        endAttempt("replaced by a new attempt")
        if (automaticStartedAt != null) automaticTransitionFrom = a.plan.path
        val current = _state.value as? SessionState.Active ?: return
        _state.value = current.copy(phase = phase, notice = notice)
        running = null
        // The same Wi-Fi Direct attempt again, with the network not in doubt: Android Auto keeps its
        // group (open-headunit NativeGroupKeepPolicy), so the phone rejoins the network it just used.
        stopEngine(a.plan.engine, keepWirelessNetwork = index == a.index && !networkSuspect &&
            a.plan.path == WirelessPath.WIFI_DIRECT)
        begin(a.request, a.paths, index, token, phase, notice)
    }

    /**
     * CarLink CS75: the phone's head unit server that took the connection and went silent usually
     * answers a fresh start a few seconds later (a CS75 log, 2026-12-05: the driver's third manual
     * try connected without touching the phone). Start again on the same path before showing the
     * failure, [MAX_SERVER_STUCK_RETRIES] times per request. Self Mode keeps failing at once: its
     * server is on this unit and needs the restart the failure screen explains.
     */
    private fun retryStuckServer(a: Attempt, reason: FailureReason, detail: String?): Boolean {
        if (reason != FailureReason.HEAD_UNIT_SERVER_STUCK || a.plan.selfMode) return false
        if (serverStuckRetries >= MAX_SERVER_STUCK_RETRIES) return false
        serverStuckRetries++
        note("${a.plan.engine}: the head unit server did not answer; starting again " +
            "($serverStuckRetries of $MAX_SERVER_STUCK_RETRIES)")
        // The server was found, so the network works: keep it for the fresh start.
        replaceAttempt(a, a.index, SessionState.Phase.Retrying(a.index + 1, reason, a.stage,
            detail ?: reason.retryText(a.plan.engine)), notice = null, networkSuspect = false)
        return true
    }

    private fun failSession(a: Attempt, reason: FailureReason, detail: String?) {
        clearAutomaticTimeout()
        note("${a.plan.engine} failed: $reason${detail?.let { " ($it)" } ?: ""}")
        // The engine's stop re-enumerates a USB phone; that attach must not restart the failed
        // session over and over while the failure ("unplug and plug in again") is on screen.
        markDriverStop(_state.value)
        token++
        earlyHotspotStart = null
        hotspotResumePending = false
        endTrace("failed ($reason)")
        endAttempt("failed")
        running = null
        environment.onEngaged(null)
        stopEngine(a.plan.engine)
        _state.value = SessionState.Failed(a.request, a.plan.path, reason, detail, a.stage)
    }

    private fun endAttempt(why: String) {
        // Diagnostics: the attempt's id, so a later line about it shows it was already closed.
        attempt?.let { note("${it.plan.engine} attempt ${it.id} closed: $why", it.plan.diagnosticSession ?: sessionId) }
        attempt?.let(::releaseHotspotWatch)
        attempt = null
        main.removeCallbacks(watchdog)
    }

    // --- Engine stops --------------------------------------------------------------------------

    private fun stopEngine(engine: Engine, keepWirelessNetwork: Boolean = false) {
        stopping++
        val started = clock()
        val stoppingTrace = sessionId
        adapters.getValue(engine).stop(keepWirelessNetwork) {
            main.post {
                stopping--
                note("$engine stopped in ${clock() - started} ms", stoppingTrace)
                drainAfterStop()
            }
        }
    }

    /** Runs [action] once no engine is stopping and no warm-up runs. */
    private fun whenEnginesStopped(action: () -> Unit) {
        if (stopping == 0) action() else afterStop.addLast(action)
    }

    private fun drainAfterStop() {
        while (stopping == 0 && afterStop.isNotEmpty()) afterStop.removeFirst().invoke()
        // The engine finished stopping: "stopping" becomes "idle" in the shared record.
        if (stopping == 0) publishOwner()
    }

    private fun endTrace(reason: String) {
        if (!traceOpen) return
        traceOpen = false
        writeNote("#s$sessionId ended: $reason (state=${_state.value.javaClass.simpleName})")
    }

    private fun note(message: String, trace: Int = sessionId) {
        writeNote(if (trace > 0) "$message #s$trace" else message)
    }

    private fun writeNote(line: String) {
        Log.i(TAG, line)
        environment.log(line)
    }

    companion object {
        private const val TAG = "CarLink-Session"

        /** A start deferred behind another process's stopping session tries again after this, if no change was announced. */
        const val DEFERRED_RETRY_MILLIS = 20_000L
        /** An adopted session whose engine link went is stopped when it does not come back within this. */
        const val ADOPTED_LINK_GRACE_MILLIS = 20_000L

        /** Longer than CarPlay's configuration switch and Android Auto's accessory switch. */
        const val USB_GONE_GRACE_MILLIS = 3_500L

        /** Initial wired Android Auto re-enumeration uses the same grace as automatic USB priority. */
        const val USB_GONE_AA_START_GRACE_MILLIS = UsbPriorityHold.ABSENT_GRACE_MS

        /** How long a phone may stay silent before Home says it is not answering (USB too). */
        const val NOT_ANSWERING_MILLIS = AdaptiveDeadlines.HINT_MILLIS

        /** The handshake's least deadline over a stereo's Bluetooth module: DiAuto's 15 s wait for the phone's request, plus a margin. */
        const val MODULE_HANDSHAKE_MILLIS = 16_000L
        /** How long a start that began with the remembered head unit server waits for it. */
        const val SERVER_FIRST_MILLIS = 15_000L
        const val HOTSPOT_EMPTY_MILLIS = 20_000L
        private const val HOTSPOT_RETRY_MILLIS = 30_000L

        /** A failed or cancelled automatic start is not retried every time Home reappears. */
        const val HOME_AUTO_START_COOLDOWN_MILLIS = 60_000L
        private const val AUTOMATIC_TIMEOUT_MS = 60_000L
        private const val AUTOMATIC_PROJECTION_TIMEOUT_MS = 20_000L

        /** After the picture is up: long enough for a cable wiggle, short enough to feel instant. */
        const val USB_GONE_CONNECTED_GRACE_MILLIS = 1_200L

        /** How long USB attaches after the driver's Disconnect count as re-enumeration. */
        const val REENUMERATION_WINDOW_MILLIS = 10_000L

        /**
         * Immediate restarts for [AdapterEvent.Stalled] per request. Tablet 2026-10-20: a start
         * stuck twice (no StartSession, then no TCP) and the third try connected in 4.0 s.
         */
        const val MAX_QUICK_RETRIES = 2

        /** Fresh starts after a silent head unit server before the failure shows ([retryStuckServer]). */
        const val MAX_SERVER_STUCK_RETRIES = 2

        private fun order(stage: ProgressStage) = when (stage) {
            ProgressStage.WAITING_FOR_PHONE, ProgressStage.PHONE_NOT_ANSWERING -> 0
            ProgressStage.HANDSHAKE -> 1
            ProgressStage.JOINING_WIFI -> 2
            ProgressStage.STARTING_PROJECTION -> 3
        }

        private fun seconds(millis: Long) = if (millis < 10_000) "%.1f s".format(millis / 1000.0) else "${millis / 1000} s"
    }
}

/** What the engine is retrying after, in the driver's words (for [SessionState.Phase.Retrying.detail]). */
fun FailureReason.retryText(engine: Engine): String {
    val phone = if (engine == Engine.CARPLAY) "iPhone" else "phone"
    return when (this) {
        FailureReason.PHONE_REFUSED_WIFI -> "the $phone refused the car's Wi-Fi"
        FailureReason.PHONE_NEVER_REACHED_CAR -> "the $phone did not connect over the car's Wi-Fi"
        FailureReason.PHONE_WIFI_OFF -> "the $phone's Wi-Fi is off"
        FailureReason.LINK_TOO_WEAK -> "the connection dropped"
        FailureReason.IDLE_TIMEOUT -> "the $phone sent nothing for 15 s"
        FailureReason.WIFI_SETUP_FAILED -> "the car's Wi-Fi link could not be set up"
        FailureReason.BLUETOOTH -> "the $phone did not answer over Bluetooth"
        FailureReason.EXTERNAL_BLUETOOTH -> "this stereo's Bluetooth cannot be used for wireless"
        FailureReason.EXTERNAL_MODULE -> "the stereo's Bluetooth module could not be reached"
        FailureReason.PHONE_DID_NOT_ANSWER -> "the $phone did not answer"
        FailureReason.USB -> "the USB link restarted"
        FailureReason.BLOCKED -> "a permission or switch is missing"
        FailureReason.AUTHENTICATION -> "authentication failed"
        FailureReason.HEAD_UNIT_SERVER_OFF -> "Android Auto's head unit server is not running"
        FailureReason.HEAD_UNIT_SERVER_STUCK -> "Android Auto's head unit server is stuck"
        FailureReason.ENGINE -> "the engine restarted"
    }
}

/** Where an attempt runs, for the log: the wireless path, "USB", or "SELF_MODE" (Android Auto on this screen; one word for report.py). */
internal fun where(path: WirelessPath?, selfMode: Boolean): String = if (selfMode) "SELF_MODE" else path?.name ?: "USB"

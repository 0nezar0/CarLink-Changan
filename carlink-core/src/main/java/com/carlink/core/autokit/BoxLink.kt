package com.carlink.core.autokit

import android.content.Context
import android.view.View
import com.carlink.core.core.Engine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A connection box the driver plugged in; its name is what the driver sees. */
enum class BoxKind(val label: String) { AUTOKIT("AutoKit"), AI_BOX("AI Box") }

/**
 * CarLink 10168: the box on USB and how far its connection got, for Home's box button and dial.
 * [step] is 1..4 (reaching the box, the box answered, the phone linked, the picture) while
 * [connecting]; [connected] once the picture came.
 */
data class BoxLinkState(
    val kind: BoxKind? = null,
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val step: Int = 0,
    val engine: Engine? = null,
    /** The box's own Bluetooth name, which the phone pairs with; null until the box sends it. */
    val boxName: String? = null,
    /** elapsedRealtime when the picture came, for Home's connected timer. */
    val connectedAt: Long? = null,
    /** CarLink 10173: the box's USB permission was refused or could not be asked; cleared by the next attempt. */
    val permissionRefused: Boolean = false,
    /** CarLink 10186: the iPhone refused the box's CarPlay 3 times (phase 13); kept across box sessions until a picture. */
    val pairAgain: Boolean = false,
) {
    val attached: Boolean get() = kind != null
    val inSession: Boolean get() = connecting || connected
}

object BoxLink {
    private val _state = MutableStateFlow(BoxLinkState())
    val state: StateFlow<BoxLinkState> = _state.asStateFlow()

    /** What the box screen shows until the picture appears: Home's own connecting screen (set by the app). */
    @Volatile var waitingView: ((Context) -> View)? = null

    /** Ends the box session the driver is looking at (Home's Cancel or Disconnect); set by the box screen. */
    @Volatile internal var cancel: (() -> Unit)? = null

    /** CarLink 10188: the box session's day/night (AutoKitNightMode), set by the box screen. */
    @Volatile internal var nightMode: ((Int) -> Unit)? = null

    /** CarLink 10191: restarts the box so a new size applies (AutoKit, the driver's Apply now); set by the box screen. */
    @Volatile internal var restart: (() -> Unit)? = null
    fun canRestart(): Boolean = _state.value.inSession && _state.value.kind == BoxKind.AUTOKIT && restart != null
    fun restartBox(): Boolean {
        if (!canRestart()) return false
        restart?.invoke() ?: return false
        return true
    }

    fun attached(kind: BoxKind) = _state.update { if (it.kind == kind) it else if (it.inSession) it else BoxLinkState(kind, pairAgain = it.pairAgain) }

    /** A detach in the middle of a session is the box restarting; the session decides when it ended. */
    fun detached(kind: BoxKind) = _state.update { if (it.kind == kind && !it.inSession) BoxLinkState(pairAgain = it.pairAgain) else it }

    fun step(kind: BoxKind, step: Int) = _state.update {
        it.copy(kind = kind, connecting = true, connected = false, step = step.coerceIn(1, 4), connectedAt = null,
            boxName = if (step <= 1) null else it.boxName, permissionRefused = false)
    }

    /**
     * CarLink 10173: the USB permission was refused (or could not be asked). The session stays open so
     * Home's Cancel still works; Home shows the reason instead of "connecting" (the box screen's own
     * text is hidden under Home's waiting screen since 10168). A reconnect starts a new attempt.
     */
    fun permissionRefused(kind: BoxKind) = _state.update {
        if (it.kind == kind && it.inSession) it.copy(permissionRefused = true) else it
    }

    fun connected(kind: BoxKind, now: Long = android.os.SystemClock.elapsedRealtime()) = _state.update {
        if (it.connected && it.kind == kind) it else it.copy(kind = kind, connecting = false, connected = true, step = 4, connectedAt = now)
    }

    fun engine(kind: BoxKind, engine: Engine?) = _state.update { if (it.kind == kind) it.copy(engine = engine) else it }

    fun boxName(kind: BoxKind, name: String?) = _state.update { if (it.kind == kind) it.copy(boxName = name) else it }

    /** The session ended; the box stays on Home if it is still plugged in. */
    fun ended(kind: BoxKind, stillAttached: Boolean) = _state.update {
        if (it.kind != kind) it else if (stillAttached) BoxLinkState(kind, pairAgain = it.pairAgain) else BoxLinkState()
    }

    /** CarLink 10186: see [BoxLinkState.pairAgain]. */
    fun pairAgain(kind: BoxKind, on: Boolean) = _state.update { if (it.kind == kind || it.kind == null) it.copy(pairAgain = on) else it }

    /** Home's Cancel/Disconnect for a box session; false when no box session is running. */
    fun cancelSession(): Boolean {
        if (!_state.value.inSession) return false
        val stop = cancel ?: return false
        stop()
        return true
    }

    /** The box's phone type (CPC200 plugged message): 3 is CarPlay, 5 is Android Auto. */
    fun engineForPhoneType(type: Int?): Engine? = when (type) {
        3 -> Engine.CARPLAY
        5 -> Engine.ANDROID_AUTO
        else -> null
    }

    internal fun resetForTest() { _state.value = BoxLinkState(); cancel = null; waitingView = null }
}

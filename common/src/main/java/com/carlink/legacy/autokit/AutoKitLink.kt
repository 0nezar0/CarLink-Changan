package com.carlink.legacy.autokit

/**
 * How far the AutoKit box's connection got, for Home's dial and buttons and for the screen that waits for
 * the picture: official CarLink Box's `BoxLink`.
 */
internal object AutoKitLink {
    const val NAME = "AutoKit"

    /** [step] is 1..4 (reaching the box, it answered, the phone linked, the picture), 0 without a session. */
    data class State(
        val step: Int = 0,
        val connected: Boolean = false,
        /** CarPlay or Android Auto, once the box said which phone it is. */
        val engine: String? = null,
        /** The box's own Bluetooth name, which the phone pairs with. */
        val boxName: String? = null,
        val permissionRefused: Boolean = false,
        /** elapsedRealtime of the first picture, for the floating panel. */
        val connectedAt: Long? = null,
    ) {
        val inSession: Boolean get() = step > 0
    }

    @Volatile var state = State()
        private set

    /** Ends the box session; set by the box screen. */
    @Volatile var cancel: (() -> Unit)? = null

    val inSession: Boolean get() = state.inSession

    /** AutoKit must not open over an active CarPlay or Android Auto session. */
    fun blockedByOtherSession(carPlayRunning: Boolean, androidAutoRunning: Boolean): Boolean =
        carPlayRunning || androidAutoRunning
    /** The iPhone refused the box's CarPlay again and again; it has to forget the box and pair it again. */
    val pairAgain: Boolean get() = AutoKitRefusals.refusals() >= AutoKitRefusals.HINT_AFTER

    @Synchronized fun step(step: Int) {
        state = if (step <= 1) State(1) else state.copy(step = step.coerceAtMost(4), connected = false, permissionRefused = false,
            connectedAt = null)
    }

    @Synchronized fun phase(phase: CarPlayBoxLinkSession.Phase) {
        val linked = phase as? CarPlayBoxLinkSession.Phase.Linked ?: return
        if (!linked.phoneConnected) step(2) else if (!state.connected) step(3)
    }

    @Synchronized fun phoneType(type: Int?) {
        if (inSession) state = state.copy(engine = when (type) {
            AutoKitCarPlayFrames.CARPLAY -> "CarPlay"
            AutoKitRecovery.PHONE_TYPE_ANDROID_AUTO -> "Android Auto"
            else -> null
        })
    }

    @Synchronized fun boxName(name: String?) { if (inSession && name != state.boxName) state = state.copy(boxName = name) }
    @Synchronized fun picture(now: Long) {
        if (inSession) state = state.copy(step = 4, connected = true, connectedAt = state.connectedAt ?: now)
    }
    @Synchronized fun permissionRefused() { state = State(1, permissionRefused = true) }
    @Synchronized fun ended() { state = State() }

    fun cancelSession(): Boolean {
        if (!inSession) return false
        (cancel ?: return false).invoke()
        return true
    }

    /**
     * When the driver leaves, the box restarts and comes back on USB some 13 seconds later; that must not
     * pull the driver back into it (official CarLink 10165).
     */
    @Volatile private var driverLeftAt = 0L
    private const val DRIVER_LEFT_HOLD_MILLIS = 60_000L
    fun driverLeft(now: Long) { driverLeftAt = now }
    fun openedByDriver() { driverLeftAt = 0L }
    fun held(now: Long): Boolean = heldAfterDriverLeft(now, driverLeftAt)
    fun heldAfterDriverLeft(now: Long, leftAt: Long) = leftAt != 0L && now - leftAt in 0L until DRIVER_LEFT_HOLD_MILLIS
}

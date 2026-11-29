package com.andrerinas.openheadunit.aap

/** Prevents a wireless start immediately after initialization from tearing down fresh listeners. */
object WirelessReinitPolicy {
    const val ARMED_JUST_NOW_MS = 5_000L

    fun armedJustNow(armedAtMs: Long, nowMs: Long): Boolean =
        armedAtMs > 0L && nowMs >= armedAtMs && nowMs - armedAtMs < ARMED_JUST_NOW_MS

    /**
     * Preserve an in-flight head unit server probe when a forced re-init is retrying the same
     * wireless route. This covers server, same-network/hotspot and Native AA; a mode or helper
     * strategy change starts clean, and Native AA also requires the same AP transport.
     */
    fun keepProbeScan(
        force: Boolean,
        newMode: Int,
        activeMode: Int,
        newStrategy: Int,
        activeStrategy: Int,
        sameTransport: Boolean,
        scanInFlight: Boolean,
    ): Boolean = force && newMode in 1..3 && newMode == activeMode &&
        newStrategy == activeStrategy && (newMode != 3 || sameTransport) && scanInFlight
}

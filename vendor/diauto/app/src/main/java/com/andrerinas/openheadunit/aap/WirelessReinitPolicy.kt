package com.andrerinas.openheadunit.aap

/** Prevents a wireless start immediately after initialization from tearing down fresh listeners. */
object WirelessReinitPolicy {
    const val ARMED_JUST_NOW_MS = 5_000L

    fun armedJustNow(armedAtMs: Long, nowMs: Long): Boolean =
        armedAtMs > 0L && nowMs >= armedAtMs && nowMs - armedAtMs < ARMED_JUST_NOW_MS
}

package com.andrerinas.openheadunit.aap

/**
 * CarLink: when a wireless re-init must NOT tear down what is already running.
 *
 * Seen in a v1.7.14 car log (Changan CS75 Plus, no native Android Auto, phone head unit server):
 * the car's Bluetooth drops the Android Auto listener the instant it opens, so on every start
 * the "listeners are not accepting" re-arm and the poke's "listeners are closed" re-arm each ran
 * [AapService.initWifiMode] with force, three times in half a second. Each one cancelled the
 * head unit server sweep, and the first sweep had already connected: its socket was closed
 * unused (`Handover of ...:5277 aborted`), leaving the phone's server holding a connection
 * nobody followed through, which wedges it until it is restarted on the phone.
 */
object WirelessReinitPolicy {

    /** A mode armed this recently has just opened its listeners; reopening them again helps nobody. */
    const val ARMED_JUST_NOW_MS = 5_000L

    fun armedJustNow(armedAtMs: Long, nowMs: Long): Boolean =
        armedAtMs > 0L && nowMs >= armedAtMs && nowMs - armedAtMs < ARMED_JUST_NOW_MS

    /**
     * Whether a forced re-init leaves an in-flight head unit server sweep running. Only the
     * Native AA ride-along sweep, and only when the re-init keeps the same mode and transport:
     * anything else really is a different route and starts clean.
     */
    fun keepProbeScan(
        force: Boolean,
        newMode: Int,
        activeMode: Int,
        sameTransport: Boolean,
        scanInFlight: Boolean,
    ): Boolean = force && newMode == 3 && activeMode == 3 && sameTransport && scanInFlight
}

package com.shilapi.xcertplay.orchestration

import android.os.SystemClock

/**
 * Drops a media button that repeats the same button within [windowMillis]. On the CS75 one wheel
 * press can reach CarPlay twice (through CarLink's key service and through the CarPlay window, or
 * DiPlay's media keys), 0 to 10 ms apart, and the car itself once sent two full presses 0.2 s apart
 * (2026-12-18). Different buttons never block each other.
 */
internal class MediaButtonGate(
    private val windowMillis: Long = WINDOW_MILLIS,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val lastSentAt = HashMap<Int, Long>()

    /**
     * Whether [index] may be sent now. Returns null when it may, and records it as sent; otherwise
     * the milliseconds since the same button was last sent.
     */
    @Synchronized
    fun repeatedAfterMillis(index: Int): Long? {
        val now = clock()
        val last = lastSentAt[index]
        if (last != null && now - last < windowMillis) return now - last
        lastSentAt[index] = now
        return null
    }

    companion object {
        const val WINDOW_MILLIS = 400L
    }
}

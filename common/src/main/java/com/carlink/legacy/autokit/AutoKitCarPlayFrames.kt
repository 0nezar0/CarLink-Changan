package com.carlink.legacy.autokit

/**
 * CarLink 10181: node-carplay asks the box for a picture every 5 s while a CarPlay phone is
 * plugged (its phoneConfig frameInterval for CarPlay; none for Android Auto). CarLink asked only on
 * its own events. An iPhone that worked with the maker's app dropped at the picture stage.
 */
class AutoKitCarPlayFrames(private val everyMs: Long = EVERY_MS) {
    enum class Due { NO, FIRST, AGAIN }

    private var since = -1L
    private var last = 0L

    /** Whether to ask now, for [phoneType] (3 is CarPlay) while the phone is [connected]. */
    @Synchronized fun due(phoneType: Int?, connected: Boolean, now: Long): Due {
        if (phoneType != CARPLAY || !connected) { since = -1L; return Due.NO }
        if (since < 0) { since = now; last = now; return Due.NO }
        if (now - last < everyMs) return Due.NO
        val first = last == since
        last = now
        return if (first) Due.FIRST else Due.AGAIN
    }

    @Synchronized fun reset() { since = -1L; last = 0L }

    companion object {
        const val EVERY_MS = 5_000L
        const val CARPLAY = 3
    }
}

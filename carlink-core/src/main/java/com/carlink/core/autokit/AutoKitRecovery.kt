package com.carlink.core.autokit

/** Pure policies for AutoKit only. All dimensions are in physical pixels. */
object AutoKitRecovery {
    const val WINDOW_MS = 25_000L
    const val RETRY_MS = 1_500L
    const val MAX_ATTEMPTS = 4
    fun recoverable(reason: String) = reason in setOf("USB detached", "USB write failed", "read error", "open failed", "screen destroyed")
    fun validVideoSize(w: Int, h: Int) = w in 16..4096 && h in 16..4096
    fun fit(cw: Int, ch: Int, vw: Int, vh: Int): Pair<Int, Int> {
        if (cw <= 0 || ch <= 0 || !validVideoSize(vw, vh)) return cw to ch
        return if (cw.toLong() * vh > ch.toLong() * vw)
            (ch.toLong() * vw / vh).toInt().coerceAtLeast(1) to ch
        else cw to (cw.toLong() * vh / vw).toInt().coerceAtLeast(1)
    }
    fun canRetry(now: Long, until: Long, attempts: Int) = now < until && attempts < MAX_ATTEMPTS
}

package com.andrerinas.openheadunit.connection

/**
 * CarLink: some head units switch Wi-Fi Direct off and on again as soon as a group is prepared. Preparing
 * the next one at once kept that going 4 to 5 times a second for minutes (car log 2026-12-30, 1026 times).
 * The first restart stays immediate; the next ones wait longer each time, until it was quiet for a while.
 */
internal class P2pRestartPolicy {
    private var restarts = 0
    private var lastAtMs = 0L

    /** How long to wait before preparing the group again. Wi-Fi Direct going off meanwhile cancels it. */
    fun delayMs(nowMs: Long): Long {
        if (restarts > 0 && nowMs - lastAtMs > QUIET_MS) restarts = 0
        return if (restarts == 0) 0 else (FIRST_WAIT_MS shl (restarts - 1).coerceAtMost(5)).coerceAtMost(MAX_WAIT_MS)
    }

    fun restarted(nowMs: Long) { restarts++; lastAtMs = nowMs }

    private var states = 0

    /** The first changes and then every hundredth: a flapping unit must not push all else out of the log. */
    fun shouldLog(): Boolean = ++states <= 10 || states % 100 == 0

    companion object {
        const val FIRST_WAIT_MS = 1_000L
        const val MAX_WAIT_MS = 30_000L
        const val QUIET_MS = 60_000L
    }
}

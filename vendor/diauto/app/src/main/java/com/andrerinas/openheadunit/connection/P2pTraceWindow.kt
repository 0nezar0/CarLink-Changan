package com.andrerinas.openheadunit.connection

// CarLink: diagnostic aggregation only. Its counters never gate a platform call.
internal class P2pTraceWindow {
    private var lastState: Int? = null
    private var stateLines = 0
    private var restarts = 0
    private var flips = 0
    private val downPredecessors = linkedMapOf<String, Int>()
    private val recentCalls = ArrayDeque<String>()
    private val transitions = ArrayDeque<Long>()

    fun call(name: String) {
        if (recentCalls.size >= 8) recentCalls.removeFirst()
        recentCalls.addLast(name)
    }

    fun state(value: Int, now: Long, downPredecessor: String): Boolean {
        while (transitions.isNotEmpty() && now - transitions.first() >= WINDOW_MS) {
            transitions.removeFirst()
        }
        if (value !in 1..2) return ++stateLines <= 5
        if (lastState != null && value != lastState) {
            flips++
            transitions.addLast(now)
            if (value == 1) downPredecessors[downPredecessor] = (downPredecessors[downPredecessor] ?: 0) + 1
        }
        lastState = value
        return ++stateLines <= 5
    }

    fun rollingFlips(now: Long): Int = transitions.count { now - it < WINDOW_MS }

    fun quietHostRestart() { restarts++ }

    fun finish(): String? {
        val suppressed = (stateLines - 5).coerceAtLeast(0)
        val summary = if (flips > 10 || suppressed > 0) {
            val kind = if (flips > 10) "flapping" else "repeated"
            "P2P state $kind flips=$flips quietHostRestarts=$restarts suppressedStates=$suppressed " +
                "downPredecessors=$downPredecessors lastCalls=$recentCalls"
        } else null
        flips = 0
        restarts = 0
        stateLines = 0
        downPredecessors.clear()
        return summary
    }

    companion object { const val WINDOW_MS = 10_000L }
}

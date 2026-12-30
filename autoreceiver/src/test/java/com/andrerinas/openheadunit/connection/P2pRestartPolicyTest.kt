package com.andrerinas.openheadunit.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pRestartPolicyTest {
    @Test
    fun aFlappingUnitIsLeftAloneLongerEachTime() {
        val policy = P2pRestartPolicy()
        var now = 1_000L
        val waits = List(8) {
            val wait = policy.delayMs(now)
            now += wait
            policy.restarted(now)
            now += 220
            wait
        }
        assertEquals(listOf(0L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), waits)
    }

    @Test
    fun afterAQuietMinuteTheNextRestartIsImmediate() {
        val policy = P2pRestartPolicy()
        policy.restarted(1_000)
        assertEquals(1_000L, policy.delayMs(1_200))
        assertEquals(0L, policy.delayMs(1_000 + P2pRestartPolicy.QUIET_MS + 1))
    }

    @Test
    fun theLogKeepsTheFirstChangesAndFewAfterwards() {
        val policy = P2pRestartPolicy()
        val logged = (1..2_052).count { policy.shouldLog() }
        assertTrue("$logged", logged == 30)
    }
}

package com.andrerinas.openheadunit.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink
class P2pTraceWindowTest {
    @Test fun stormRetainsFirstFiveAndSummarizesEveryDownTransition() {
        val window = P2pTraceWindow()
        window.call("requestGroupInfo")
        repeat(24) { index ->
            if (index % 2 == 0) window.quietHostRestart()
            assertEquals(index < 5, window.state(if (index % 2 == 0) 2 else 1, 250L * index,
                if (index < 12) "requestGroupInfo/no-net-change" else "no-call/ap-13"))
        }
        assertEquals(23, window.rollingFlips(6_000))
        val report = window.finish().orEmpty()
        assertTrue(report.contains("flapping flips=23 quietHostRestarts=12 suppressedStates=19"))
        assertTrue(report.contains("requestGroupInfo/no-net-change=6"))
        assertTrue(report.contains("no-call/ap-13=6"))
        assertTrue(report.contains("lastCalls=[requestGroupInfo]"))
        assertEquals(0, window.rollingFlips(16_000))
        assertNull(window.finish())
    }

    @Test fun repeatedStatesAreNotFlipsAndNewWindowRetainsStateBaseline() {
        val window = P2pTraceWindow()
        repeat(8) { window.state(2, it.toLong(), "none") }
        val report = window.finish().orEmpty()
        assertTrue(report.contains("repeated flips=0"))
        assertFalse(report.contains("flapping"))
        assertTrue(window.state(1, 10_001, "none"))
        assertEquals(1, window.rollingFlips(10_001))
        assertNull(window.finish())
    }
}

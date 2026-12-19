package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadUnitPingPolicyTest {
    @Test fun onlyASocketSessionPings() {
        assertTrue(HeadUnitPingPolicy.appliesTo(isSocket = true))
        assertFalse(HeadUnitPingPolicy.appliesTo(isSocket = false))
    }

    @Test fun onlyTheExplicitAiBoxUsbTrialAlsoPings() {
        assertFalse(HeadUnitPingPolicy.appliesTo(isSocket = false, aiBoxUsb = false))
        assertTrue(HeadUnitPingPolicy.appliesTo(isSocket = false, aiBoxUsb = true))
        assertTrue(HeadUnitPingPolicy.appliesTo(isSocket = true, aiBoxUsb = false))
    }

    @Test fun threePingsFitInsideTheReadTimeout() {
        assertEquals(3L, 15_000L / HeadUnitPingPolicy.INTERVAL_MS)
    }

    @Test fun aReplyClearsTheUnansweredCountAndMeasuresTheRoundTrip() {
        val p = HeadUnitPingPolicy().apply { reset(0) }
        val t1 = p.onSent(5_000)
        assertTrue("the session's first ping is logged", p.firstSent())
        val t2 = p.onSent(10_000)
        assertFalse(p.firstSent())
        assertEquals(2, p.pingsUnanswered())
        assertTrue("the session's first reply is logged", p.onReply(t1, 5_040))
        assertEquals(40L, p.lastRttMs())
        assertEquals(0, p.pingsUnanswered())
        assertFalse(p.onReply(t2, 10_025))
        assertNull(p.summaryIfDue(59_999))
        assertEquals("the slowest round trip, not the last", "sent=2;replies=2;maxRttMs=40", p.summaryIfDue(60_000))
        assertNull("once a minute", p.summaryIfDue(60_001))
    }

    @Test fun aForeignTimestampCountsAsAnAnswerWithoutARoundTrip() {
        val p = HeadUnitPingPolicy().apply { reset(0) }
        p.onSent(5_000)
        p.onReply(echoedTimestamp = 123_456_789_000L, nowMs = 5_050)
        assertNull(p.lastRttMs())
        assertEquals("sent=1;replies=1;maxRttMs=none", p.summaryIfDue(60_000))
    }

    @Test fun theTimeoutDetailSaysHowManyWentUnansweredAndHowOldTheLastMessageIs() {
        val p = HeadUnitPingPolicy().apply { reset(0) }
        repeat(3) { p.onSent(5_000L * (it + 1)) }
        assertEquals("pingsUnanswered=3;lastMessageAgeMs=15001", p.timeoutDetail(15_001))
        assertEquals("pingsUnanswered=3;lastMessageAgeMs=none", p.timeoutDetail(null))
    }

    @Test fun aNewSessionStartsFromZero() {
        val p = HeadUnitPingPolicy().apply { reset(0) }
        p.onReply(p.onSent(5_000), 5_030)
        p.reset(100_000)
        assertEquals(0, p.pingsUnanswered())
        assertNull(p.summaryIfDue(159_999))
        assertEquals("sent=0;replies=0;maxRttMs=none", p.summaryIfDue(160_000))
        assertTrue("first ping and first reply are logged again", p.onReply(p.onSent(105_000), 105_010) && p.firstSent())
    }
}

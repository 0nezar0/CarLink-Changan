package com.shilapi.xcertplay.network

// CarLink: new file (see docs/VENDOR_CHANGES.md).

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyChannelReplyTest {
    private var now = 0L
    private val logs = mutableListOf<String>()
    private fun reply() = LegacyChannelReply(6, logs::add) { now }

    @Test fun theWaitCoversTheAnswerTimesSeenOnTheCs75() {
        // 2026-12-15: the P2P service answered 3.4-4.4 s after the request; 2 s gave up before that.
        assertTrue(WifiP2pLegacyChannels.CALLBACK_TIMEOUT_MILLIS >= 8_000L)
    }

    @Test fun anAcceptedAnswerIsLoggedWithItsTime() {
        val r = reply()
        now = 3_400_000_000L
        r.onSuccess()
        assertTrue(r.await(1))
        assertTrue(r.accepted)
        assertEquals(listOf("Wi-Fi P2P legacy channel result=onSuccess elapsedMs=3400 requestedChannel=6"), logs)
    }

    @Test fun aRefusalIsLoggedWithItsReasonAndTime() {
        val r = reply()
        now = 4_400_000_000L
        r.onFailure(2)
        assertTrue(r.await(1))
        assertFalse(r.accepted)
        assertEquals(listOf("Wi-Fi P2P legacy channel rejected code=2 result=onFailure reason=BUSY elapsedMs=4400 requestedChannel=6"), logs)
    }

    @Test fun aLateAnswerIsMarkedAndNeverCountsAsAccepted() {
        val r = reply()
        assertFalse(r.await(1))
        now = 9_000_000_000L
        r.onSuccess()
        assertFalse(r.accepted)
        assertEquals(listOf("Wi-Fi P2P legacy channel result=onSuccess elapsedMs=9000 requestedChannel=6 late=true"), logs)
    }

    @Test fun onlyTheFirstAnswerCounts() {
        val r = reply()
        r.onFailure(0)
        r.onSuccess()
        assertFalse(r.accepted)
        assertEquals(1, logs.size)
        assertTrue(logs.single().contains("reason=ERROR"))
    }
}

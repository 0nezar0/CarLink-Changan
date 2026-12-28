package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class P2pChannelLogTest {
    @Test fun observedOpenCloseIsByIdentityAndDoesNotCountAttempts() {
        data class Example(val key: Int)
        val aa = Example(1)
        val query = Example(1)
        val channels = ObservedP2pChannels()
        assertEquals(0, channels.update("open", null, false))
        assertEquals(1, channels.update("open", aa, true))
        assertEquals(1, channels.update("open", aa, true))
        assertEquals(2, channels.update("open", query, true))
        assertEquals(2, channels.update("removeGroup", query, true))
        assertEquals(2, channels.update("close", query, false))
        assertEquals(1, channels.update("close", query, true))
        assertEquals(1, channels.update("close", query, true))
        assertEquals(0, channels.update("close", aa, true))
    }

    @Test fun shutdownPollingReturnsToThePreviousChannelCount() {
        val managerChannel = Any()
        val channels = ObservedP2pChannels()
        assertEquals(1, channels.update("open", managerChannel, true))
        repeat(20) {
            val query = Any()
            assertEquals(2, channels.update("open", query, true))
            assertEquals(1, channels.update("close", query, true))
        }
    }
}

package com.shilapi.xcertplay.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pExistingGroupWaitTest {
    @Test fun android9AndOlderWaitLongerAndContinueAfterATimeout() {
        for (sdk in listOf(26, 27, 28)) {
            assertTrue(P2pExistingGroupWait.isLegacy(sdk))
            assertEquals(3_000L, P2pExistingGroupWait.waitMillis(sdk))
            assertTrue(P2pExistingGroupWait.continuesAfterTimeout(sdk))
        }
    }

    @Test fun android10AndLaterKeepUpstreamsWaitAndFatalTimeout() {
        for (sdk in listOf(29, 30, 33, 35)) {
            assertFalse(P2pExistingGroupWait.isLegacy(sdk))
            assertEquals(500L, P2pExistingGroupWait.waitMillis(sdk))
            assertFalse(P2pExistingGroupWait.continuesAfterTimeout(sdk))
        }
    }

    @Test fun theTimeoutLogNamesTheBranch() {
        assertEquals("Wi-Fi P2P existingGroup=timeout, continuing to create", P2pExistingGroupWait.TIMEOUT_LOG)
    }
}

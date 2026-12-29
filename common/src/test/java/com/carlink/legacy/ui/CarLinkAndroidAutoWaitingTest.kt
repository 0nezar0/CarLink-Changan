package com.carlink.legacy.ui

import com.andrerinas.openheadunit.aap.AapProjectionActivity.OverlayState
import com.andrerinas.openheadunit.connection.CommManager.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CarLinkAndroidAutoWaitingTest {
    private fun attempt(state: OverlayState, self: Boolean) =
        CarLinkAndroidAutoWaiting.attempt(state, 0, wireless = !self, self = self) { "text" }

    @Test fun `the dial follows the receiver's connection`() {
        assertEquals(0, CarLinkAndroidAutoWaiting.stepOf(null))
        assertEquals(2, CarLinkAndroidAutoWaiting.stepOf(ConnectionState.StartingTransport))
        assertEquals(3, CarLinkAndroidAutoWaiting.stepOf(ConnectionState.TransportStarted))
    }

    @Test fun `a phone that does not answer offers another try`() {
        assertNull(attempt(OverlayState.STARTING, self = false).action)
        val gone = attempt(OverlayState.NO_CONNECTION, self = false)
        assertTrue(gone.notAnswering)
        assertNotNull(gone.action)
    }

    @Test fun `on this screen itself no phone is blamed`() {
        val failed = attempt(OverlayState.NO_CONNECTION, self = true)
        assertFalse(failed.notAnswering)
        assertNotNull(failed.problem)
    }
}

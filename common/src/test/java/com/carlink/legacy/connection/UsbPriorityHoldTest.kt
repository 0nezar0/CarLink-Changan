package com.carlink.legacy.connection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbPriorityHoldTest {
    @Test
    fun holdsFor20SecondsDuringBoxRestartThenReleases() {
        val hold = UsbPriorityHold()
        assertFalse(hold.update(false, 1_000L))
        assertTrue(hold.update(true, 2_000L))
        // Box disappears for ~13 s while restarting
        assertTrue(hold.update(false, 3_000L))
        assertTrue(hold.update(false, 16_000L))
        assertTrue(hold.update(false, 22_999L))
        // Releases once continuously absent for 20 s
        assertFalse(hold.update(false, 23_000L))
    }

    @Test
    fun unknownInventoryNeitherCreatesNorClearsHold() {
        val hold = UsbPriorityHold()
        assertFalse(hold.update(null, 1_000L))
        assertTrue(hold.update(true, 2_000L))
        assertTrue(hold.update(false, 10_000L))
        assertTrue(hold.update(null, 25_000L))
        assertTrue(hold.update(false, 30_000L))
        assertFalse(hold.update(false, 50_000L))
    }

    @Test
    fun clearReleasesImmediately() {
        val hold = UsbPriorityHold()
        assertTrue(hold.update(true, 1_000L))
        hold.clear()
        assertFalse(hold.update(false, 2_000L))
    }
}

package com.carlink.core.connection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbPriorityHoldTest {
    @Test fun noDeviceOrUnknownDoesNotCreateHold() {
        val guard = UsbPriorityHold()
        assertFalse(guard.update(null, 0))
        assertFalse(guard.update(false, 1))
    }

    @Test fun confirmedDeviceAndTemporaryDisappearanceKeepPriority() {
        val guard = UsbPriorityHold()
        assertTrue(guard.update(true, 1))
        assertTrue(guard.update(false, 100))
        assertTrue(guard.update(false, 13_100))
        assertTrue(guard.update(true, 13_200))
        assertTrue(guard.update(false, 30_000))
        assertTrue(guard.update(false, 49_999))
        assertFalse(guard.update(false, 50_000))
    }

    @Test fun unreadableInventoryDoesNotProveUnplug() {
        val guard = UsbPriorityHold()
        assertTrue(guard.update(true, 0))
        assertTrue(guard.update(false, 1))
        assertTrue(guard.update(null, 30_000))
        assertTrue(guard.update(false, 40_000))
        assertFalse(guard.update(false, 60_000))
    }
}

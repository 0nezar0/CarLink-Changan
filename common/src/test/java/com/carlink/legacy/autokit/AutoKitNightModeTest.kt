package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// CarLink 10188: the box's day and night from its floating button.
class AutoKitNightModeTest {
    @Test fun cyclesAutomaticDayNight() {
        assertEquals(AutoKitNightMode.DAY, AutoKitNightMode.next(AutoKitNightMode.AUTO))
        assertEquals(AutoKitNightMode.NIGHT, AutoKitNightMode.next(AutoKitNightMode.DAY))
        assertEquals(AutoKitNightMode.AUTO, AutoKitNightMode.next(AutoKitNightMode.NIGHT))
    }

    @Test fun theDocumentedCommands() {
        assertEquals(16, AutoKitNightMode.command(AutoKitNightMode.NIGHT))
        assertEquals(17, AutoKitNightMode.command(AutoKitNightMode.DAY))
        assertNull(AutoKitNightMode.command(AutoKitNightMode.AUTO))
    }
}

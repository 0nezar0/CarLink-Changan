package com.carlink.core.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10187: the box's Wi-Fi name, only safe characters, nothing when empty.
class AutoKitBoxWifiTest {
    @Test fun plainNamesAreKept() {
        assertEquals("CS75 Box", AutoKitBoxWifi.clean("  CS75 Box "))
        assertEquals("", AutoKitBoxWifi.clean("   "))
    }

    @Test fun namesTheBoxShellWouldRunAreRefused() {
        assertNull(AutoKitBoxWifi.clean("a\"; reboot; echo \""))
        assertNull(AutoKitBoxWifi.clean("name/with\$sign"))
        assertNull(AutoKitBoxWifi.clean("سيارتي"))
        assertNull(AutoKitBoxWifi.clean("x".repeat(33)))
    }

    @Test fun theBoxSettingsCarryTheNameOnlyWhenGiven() {
        val with = String(CarPlayBoxMessages.wirelessProfile(1920, 720, wifiName = "CS75 Box"), Charsets.UTF_8)
        val without = String(CarPlayBoxMessages.wirelessProfile(1920, 720), Charsets.UTF_8)
        assertTrue(with.contains("\"wifiName\":\"CS75 Box\""))
        assertFalse(without.contains("wifiName"))
    }
}

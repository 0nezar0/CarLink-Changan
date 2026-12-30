package com.carlink.legacy.aibox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBoxUsbGrantTest {
    private val own = "com.carlink.app.legacy"

    @Test
    fun onlyThisAppAndOnlyABoxAreServed() {
        assertTrue(AiBoxUsbGrant.allowed(own, 10_050, 0x18d1, 0x4ee1))
        assertTrue("after the accessory switch", AiBoxUsbGrant.allowed(own, 10_050, 0x18d1, 0x2d01))
        assertFalse(AiBoxUsbGrant.allowed("com.other.app", 10_050, 0x18d1, 0x4ee1))
        assertFalse(AiBoxUsbGrant.allowed("$own; reboot", 10_050, 0x18d1, 0x4ee1))
        assertFalse(AiBoxUsbGrant.allowed(own, 1000, 0x18d1, 0x4ee1))
        assertFalse(AiBoxUsbGrant.allowed(own, 10_050, 0x05ac, 0x12a8))
    }

    @Test
    fun theCommandQuotesThePathOfTheApk() {
        assertEquals("CLASSPATH='/data/app/a'\"'\"'b.apk' app_process /system/bin com.carlink.legacy.aibox.AiBoxUsbGrantTool $own 10050 6353 20193",
            AiBoxUsbGrant.command("/data/app/a'b.apk", own, 10_050, 0x18d1, 0x4ee1))
    }

    @Test
    fun android44To9() {
        assertTrue(AiBoxUsbGrant.supported(19))
        assertTrue(AiBoxUsbGrant.supported(28))
        assertFalse(AiBoxUsbGrant.supported(29))
    }
}

package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// CarLink 10175: the box's version is shown in Settings; only a readable one is kept.
class AutoKitBoxInfoTest {
    @Test fun theVersionFromTheCarLogIsKept() =
        assertEquals("2025.02.25.1521CAY", AutoKitBoxInfo.cleanVersion(" 2025.02.25.1521CAY "))

    @Test fun emptyOrUnreadableIsNotKept() {
        assertNull(AutoKitBoxInfo.cleanVersion(null))
        assertNull(AutoKitBoxInfo.cleanVersion("  "))
        assertNull(AutoKitBoxInfo.cleanVersion("2025\u0001x"))
        assertNull(AutoKitBoxInfo.cleanVersion("x".repeat(AutoKitBoxInfo.MAX_LENGTH + 1)))
    }
}

// CarLink 10186: Box information keeps the model, hardware version and type only, nothing personal.
class AutoKitBoxDetailsTest {
    @Test fun keepsOnlyTheShownKeys() {
        val json = """{"uuid":"0123456789abcdef","MFD":"20240101","boxType":"YA","OemName":"abc","productType":"A15W","hwVersion":"YMA0-WB58-0003","btMacAddr":"00:11:22:33:44:55"}"""
        org.junit.Assert.assertEquals(mapOf("productType" to "A15W", "hwVersion" to "YMA0-WB58-0003", "boxType" to "YA"),
            AutoKitBoxInfo.details(json.toByteArray()))
    }

    @Test fun dropsOddValues() {
        val json = """{"productType":"A15W <script>","hwVersion":"","boxType":"YA"}"""
        org.junit.Assert.assertEquals(mapOf("boxType" to "YA"), AutoKitBoxInfo.details(json.toByteArray()))
    }
}

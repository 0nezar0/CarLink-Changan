package com.carlink.core.autokit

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

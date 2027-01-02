package com.carlink.legacy.autokit

import com.andrerinas.openheadunit.utils.AutomaticDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoKitAndroidAutoDpiTest {
    @Test
    fun choicesIncludeWide100() {
        assertTrue(AutoKitAndroidAutoDpi.WIDE in AutoKitAndroidAutoDpi.CHOICES)
        assertEquals(100, AutoKitAndroidAutoDpi.effectiveDpi(AutoKitAndroidAutoDpi.WIDE, 160, 1920, 720, 135))
    }

    @Test
    fun autoMatchesDirectAndroidAutoDensity() {
        assertEquals(
            AutomaticDensity.of(160, 1920, 720, 100 / 135f),
            AutoKitAndroidAutoDpi.effectiveDpi(AutoKitAndroidAutoDpi.AUTO, 160, 1920, 720, 100),
        )
        assertEquals(
            AutomaticDensity.of(160, 1920, 720, 165 / 135f),
            AutoKitAndroidAutoDpi.effectiveDpi(AutoKitAndroidAutoDpi.AUTO, 160, 1920, 720, 165),
        )
        assertEquals(
            AutomaticDensity.of(160, 1024, 600, 135 / 135f),
            AutoKitAndroidAutoDpi.effectiveDpi(AutoKitAndroidAutoDpi.AUTO, 160, 1024, 600, 135),
        )
    }
}

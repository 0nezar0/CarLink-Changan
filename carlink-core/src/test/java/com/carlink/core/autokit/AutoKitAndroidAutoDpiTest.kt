package com.carlink.core.autokit

import org.junit.Assert.assertEquals
import org.junit.Test

// CarLink 10186: Android Auto size through the box, direct Android Auto's DPI choices.
class AutoKitAndroidAutoDpiTest {
    @Test fun automaticSendsTheScreensOwnDensity() {
        assertEquals(213, AutoKitAndroidAutoDpi.toSend(AutoKitAndroidAutoDpi.AUTO, 213))
    }

    @Test fun aChosenDensityIsSent() {
        assertEquals(240, AutoKitAndroidAutoDpi.toSend(240, 213))
        assertEquals(100, AutoKitAndroidAutoDpi.toSend(AutoKitAndroidAutoDpi.WIDE, 213))
    }

    @Test fun anUnknownStoredValueReadsAsAutomatic() {
        assertEquals(213, AutoKitAndroidAutoDpi.toSend(150, 213))
    }
}

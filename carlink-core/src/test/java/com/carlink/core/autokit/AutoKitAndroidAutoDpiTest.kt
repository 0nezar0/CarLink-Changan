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

// CarLink 10187: Automatic is direct Android Auto's density.
class AutoKitAndroidAutoDirectDpiTest {
    @Test fun directsChosenDpiWins() = assertEquals(200, AutoKitAndroidAutoDpi.directAutomatic(200, 100, 160, 1920, 720))
    @Test fun directsAutomaticKeepsTheCarLayout() {
        assertEquals(160, AutoKitAndroidAutoDpi.directAutomatic(0, 100, 160, 1920, 720))
        assertEquals(256, AutoKitAndroidAutoDpi.directAutomatic(0, 100, 320, 1920, 720))
        assertEquals(120, AutoKitAndroidAutoDpi.directAutomatic(0, 75, 160, 1920, 720))
    }
}

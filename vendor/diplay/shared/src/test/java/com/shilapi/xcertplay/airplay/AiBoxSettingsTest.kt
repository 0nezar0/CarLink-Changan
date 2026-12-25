package com.shilapi.xcertplay.airplay

import org.junit.Assert.*
import org.junit.Test

// CarLink: the wired AI Box profile must not mutate direct settings or the original geometry.
class AiBoxSettingsTest {
    private val direct = AirPlayConfig("car", "id", "bt", "version",
        AirPlayDisplayConfig(1920, 720, widthPhysicalMm = 250, heightPhysicalMm = 94, fps = 24),
        hevc = true, microphone = true)

    @Test fun explicitBoxSizeAndLevelsAreIndependentOfDirect() {
        val box = AiBoxSettings.apply(direct, AiBoxSettings.SMALL, 300, 6, -6)
        assertEquals(350, box.main.widthPhysicalMm)
        assertEquals(131, box.main.heightPhysicalMm)
        assertEquals(direct.main.widthPixels, box.main.widthPixels)
        assertEquals(direct.main.heightPixels, box.main.heightPixels)
        assertEquals(direct.main.fps, box.main.fps)
        assertEquals(direct.hevc, box.hevc)
        assertEquals(direct.microphone, box.microphone)
        assertEquals(6, box.aiBoxCallLevelDb)
        assertEquals(-6, box.aiBoxMicGainDb)
        assertEquals(250, direct.main.widthPhysicalMm)
        assertNull(direct.aiBoxCallLevelDb)
        assertNull(direct.aiBoxMicGainDb)
    }

    @Test fun automaticDoesNotBorrowDirectWidthAndNeutralIsNotDirect() {
        val box = AiBoxSettings.apply(direct, AiBoxSettings.AUTO, 300, 0, 0)
        assertEquals(300, box.main.widthPhysicalMm)
        assertEquals(0, box.aiBoxCallLevelDb)
        assertEquals(0, box.aiBoxMicGainDb)
        assertNull(direct.aiBoxCallLevelDb)
        assertNull(direct.aiBoxMicGainDb)
    }

    @Test fun activeViewAreaWidthIsPreservedAtTheChosenPhysicalSize() {
        val canvas = direct.copy(main = direct.main.copy(
            widthPixels = 1920, heightPixels = 1920,
            viewAreas = listOf(AirPlayViewArea(1600, 600)), initialViewArea = 0))
        val box = AiBoxSettings.apply(canvas, 250, 300, 99, -99)
        assertEquals(300, box.main.widthPhysicalMm)
        assertEquals(300, box.main.heightPhysicalMm)
        assertEquals(canvas.main.viewAreas, box.main.viewAreas)
        assertEquals(0, box.aiBoxCallLevelDb)
        assertEquals(0, box.aiBoxMicGainDb)
    }
}

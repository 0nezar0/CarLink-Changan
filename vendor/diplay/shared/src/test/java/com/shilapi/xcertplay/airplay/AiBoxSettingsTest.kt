package com.shilapi.xcertplay.airplay

import org.junit.Assert.*
import org.junit.Test

// CarLink: the wired AI Box profile must not mutate direct settings or the original geometry.
class AiBoxSettingsTest {
    private val direct = AirPlayConfig("car", "id", "bt", "version",
        AirPlayDisplayConfig(1920, 720, widthPhysicalMm = 240, heightPhysicalMm = 90, fps = 24),
        hevc = true, microphone = true)

    @Test fun chosenSizeAndLevelsAreIndependentOfDirect() {
        val box = AiBoxSettings.apply(direct, AiBoxSettings.MEDIUM, 6, -6)
        assertEquals(180, box.main.widthPhysicalMm)
        assertEquals(68, box.main.heightPhysicalMm)
        assertEquals(direct.main.widthPixels, box.main.widthPixels)
        assertEquals(direct.main.heightPixels, box.main.heightPixels)
        assertEquals(direct.main.fps, box.main.fps)
        assertEquals(6, box.aiBoxCallLevelDb)
        assertEquals(-6, box.aiBoxMicGainDb)
        assertEquals(240, direct.main.widthPhysicalMm)
        assertNull(direct.aiBoxCallLevelDb)
    }

    @Test fun nothingChosenKeepsDirectsValues() {
        assertEquals(direct, AiBoxSettings.apply(direct, AiBoxSettings.SAME_AS_DIRECT, null, null))
    }

    @Test fun neutralLevelIsNotDirects() {
        assertEquals(0, AiBoxSettings.apply(direct, AiBoxSettings.SAME_AS_DIRECT, 0, 0).aiBoxCallLevelDb)
    }

    @Test fun theChosenWidthIsTheVisibleAreas() {
        val canvas = direct.copy(main = direct.main.copy(widthPixels = 1920, heightPixels = 1920,
            viewAreas = listOf(AirPlayViewArea(1600, 600)), initialViewArea = 0))
        val box = AiBoxSettings.apply(canvas, 150, null, null)
        assertEquals(180, box.main.widthPhysicalMm)
        assertEquals(180, box.main.heightPhysicalMm)
        assertEquals(canvas.main.viewAreas, box.main.viewAreas)
    }
}

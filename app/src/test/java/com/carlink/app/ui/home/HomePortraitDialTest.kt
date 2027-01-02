package com.carlink.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePortraitDialTest {
    @Test fun narrowCarPortraitKeepsDialBelowFormer300DpMinimum() {
        val side = portraitDialSide(width = 340, viewport = 600, available = 35, maxDial = 560, minimum = 160)
        assertEquals(160, side)
        assertEquals(720, portraitStageHeight(stage = 510, copy = 540, dial = side, gap = 20))
    }

    @Test fun shortViewportUsesBoundedFloorAndScrollsWithoutOverlap() {
        val side = portraitDialSide(width = 340, viewport = 200, available = -300, maxDial = 560, minimum = 160)
        assertEquals(92, side)
        assertEquals(432, portraitStageHeight(stage = 140, copy = 320, dial = side, gap = 20))
    }

    @Test fun ordinaryPortraitKeepsOriginalSizeAndStage() {
        val side = portraitDialSide(width = 720, viewport = 1280, available = 480, maxDial = 560, minimum = 160)
        assertEquals(480, side)
        assertEquals(950, portraitStageHeight(stage = 950, copy = 430, dial = side, gap = 24))
    }

    @Test fun evenVeryNarrowViewportIsBoundedAndPositive() {
        val side = portraitDialSide(width = 100, viewport = 600, available = -100, maxDial = 520, minimum = 120)
        assertEquals(72, side)
        assertTrue(side > 0)
        assertEquals(0, portraitDialSide(0, 600, 100, 520, 120))
        assertEquals(0, portraitDialSide(100, 0, 100, 520, 120))
        assertEquals(50, portraitDialSide(100, 600, 100, 50, 120))
    }
}

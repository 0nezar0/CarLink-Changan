package com.carlink.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDialFitTest {
    @Test fun `a dial that already fits keeps its size and the copy stays full size`() {
        val fit = fitHomeDial(
            landscape = false, computedSide = 320, dialMin = 300, dialFloor = 120,
            dialMax = 560, stage = 700, copyHeight = 280, dialGap = 24,
        )
        assertEquals(320, fit.dialSide)
        assertEquals(1f, fit.copyScale, 0.001f)
    }

    @Test fun `a short stacked stage keeps the dial and shrinks the copy only as far as needed`() {
        val fit = fitHomeDial(
            landscape = false, computedSide = -16, dialMin = 300, dialFloor = 120,
            dialMax = 560, stage = 749, copyHeight = 717, dialGap = 48,
        )
        assertEquals(120, fit.dialSide)
        assertTrue(fit.copyScale < 1f)
        assertTrue(fit.copyScale >= 0.55f)
        val used = fit.dialSide + 48 + fit.copyHeight(717)
        assertTrue("copy and dial overflow by ${used - 749}", used <= 749 + 1)
    }

    @Test fun `the long not-answering copy on the split screen still fits above the status bar`() {
        // Measured on car-split-third: stage 749, copy 1289, gap 48, floor 160px.
        val fit = fitHomeDial(
            landscape = false, computedSide = -588, dialMin = 400, dialFloor = 160,
            dialMax = 746, stage = 749, copyHeight = 1289, dialGap = 48,
        )
        assertTrue("dial vanished", fit.dialSide > 0)
        val used = fit.dialSide + 48 + fit.copyHeight(1289)
        assertTrue("buttons would be clipped, overflow ${used - 749}", used <= 749 + 1)
    }

    @Test fun `landscape shrinks a tall copy to the stage height`() {
        val fit = fitHomeDial(
            landscape = true, computedSide = 524, dialMin = 176, dialFloor = 96,
            dialMax = 520, stage = 570, copyHeight = 1278, dialGap = 24,
        )
        assertEquals(520, fit.dialSide)
        assertEquals(570f / 1278f, fit.copyScale, 0.001f)
    }

    private fun HomeDialFit.copyHeight(copy: Int) = (copy * copyScale).toInt()
}

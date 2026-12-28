package com.carlink.app.switcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** The open navigation bar's pill shape: its gaps, height, rounded ends and inner padding. */
class NavigationBarPillTest {
    @Test
    fun gapIsTheSystemStatusBarHeightWhenThereIsOne() {
        assertEquals(24, NavigationBarPill.gap(24, 1f))
        assertEquals(36, NavigationBarPill.gap(36, 1.5f))
    }

    @Test
    fun gapFallsBackToTwentyFourDpWithoutASystemStatusBar() {
        assertEquals(24, NavigationBarPill.gap(0, 1f))
        assertEquals(36, NavigationBarPill.gap(0, 1.5f))
        assertEquals(24, NavigationBarPill.gap(-1, 1f))
    }

    @Test
    fun heightLeavesTheSameGapAboveAndBelow() {
        assertEquals(672, NavigationBarPill.height(720, 24, 83))
        assertEquals(720 - 2 * 24, NavigationBarPill.height(720, 24, 83))
    }

    @Test
    fun heightDoesNotGoBelowTheWidthOnAShortScreen() {
        assertEquals(83, NavigationBarPill.height(100, 24, 83))
        assertEquals(83, NavigationBarPill.height(40, 24, 83))
    }

    @Test
    fun radiusIsHalfTheWidth() {
        assertEquals(41.5f, NavigationBarPill.radius(83), 0f)
        assertEquals(40f, NavigationBarPill.radius(80), 0f)
    }

    @Test
    fun endPaddingIsAQuarterOfTheWidthButNotBelowTheMinimum() {
        assertEquals(21, NavigationBarPill.endPadding(83, 4))
        assertEquals(20, NavigationBarPill.endPadding(80, 4))
        assertEquals(4, NavigationBarPill.endPadding(12, 4))
    }
}

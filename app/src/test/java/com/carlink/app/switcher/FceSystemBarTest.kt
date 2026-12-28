package com.carlink.app.switcher

import com.carlink.core.settings.HideCarStatusBarMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FceSystemBarTest {
    @Test fun hidesOnlyWhenCs75ModeIsOnAndAProjectionIsInFront() {
        assertTrue(FceSystemBar.shouldHide(changanSelected = true, settingEnabled = true, projectionInFront = true))
        assertFalse(FceSystemBar.shouldHide(changanSelected = false, settingEnabled = true, projectionInFront = true))
        assertFalse(FceSystemBar.shouldHide(changanSelected = true, settingEnabled = false, projectionInFront = true))
        assertFalse(FceSystemBar.shouldHide(changanSelected = true, settingEnabled = true, projectionInFront = false))
    }

    @Test fun allExceptLauncherHidesEverywhereButTheCarHomeAndAlwaysHidesCarLink() {
        val own = "com.carlink.app.hudtest"
        fun hide(pkg: String) = FceSystemBar.shouldHideForPackage(
            pkg, HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER, emptySet(), own,
        )
        assertTrue(hide(own))
        assertTrue(hide("com.android.chrome"))
        assertFalse(hide("com.faurecia.app.in"))
        assertFalse(hide("com.incall.apps.in"))
        assertFalse(FceSystemBar.shouldHideForPackage(own, HideCarStatusBarMode.OFF, emptySet(), own))
    }

    @Test fun selectedAppsHidesOnlyTickedPackagesAndAlwaysHidesCarLink() {
        val own = "com.carlink.app.hudtest"
        val selected = setOf("com.example.nav")
        fun hide(pkg: String) = FceSystemBar.shouldHideForPackage(
            pkg, HideCarStatusBarMode.SELECTED_APPS, selected, own,
        )
        assertTrue(hide(own))
        assertTrue(hide("com.example.nav"))
        assertFalse(hide("com.android.chrome"))
        assertFalse(hide("com.faurecia.app.in"))
    }

    @Test fun rehideRunsAShortBurstThenOnlyTheSlowSafetyTimer() {
        // Absolute times after the first hide: 300 ms, 1 s, 2 s, then every 5 s.
        var at = 0L
        val times = (0 until 6).map { at += FceSystemBar.rehideDelay(it); at }
        assertEquals(listOf(300L, 1_000L, 2_000L, 7_000L, 12_000L, 17_000L), times)
        assertEquals("burst", FceSystemBar.rehideReason(0))
        assertEquals("burst", FceSystemBar.rehideReason(2))
        assertEquals("fallback", FceSystemBar.rehideReason(3))
    }

    @Test fun anHourWithTheSameAppInFrontSendsFarFewerThanTheOldTwoTimers() {
        var at = 0L
        var sent = 1 // the hide on the change itself
        var step = 0
        while (true) {
            at += FceSystemBar.rehideDelay(step++)
            if (at > 3_600_000L) break
            sent++
        }
        assertTrue("sent $sent", sent < 800)
        assertTrue("sent $sent", sent < 2 * 3_600_000L / FceSystemBar.REHIDE_INTERVAL_MS)
    }
}

package com.carlink.core.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CarLink 10157: Android Auto through AutoKit fills the screen; CarPlay keeps aspect-fit. */
class AutoKitAndroidAutoLayoutTest {
    private val aa = AutoKitRecovery.PHONE_TYPE_ANDROID_AUTO
    private val carPlay = 3

    @Test fun androidAutoTierFrameOnAWideScreenHidesTheBarsOffScreen() {
        // Car log 2026-12-20 (CS75 Plus, 1920x720): viewport 1920x720 asked, stream 1920x1080, view was 1280x720.
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1920, 720, 1920, 1080, aa))
        assertTrue(AutoKitRecovery.cropsAndroidAutoBars(1920, 720, 1920, 1080, aa))
        // Bars hidden: (1080 - 720) / 2 = 180 px above and below the screen; the 1920x720 viewport fills it.
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1920, 720, 1280, 720, aa))
    }

    @Test fun androidAutoOnATallerScreenOversizesTheWidthInstead() {
        // 16:9 frame on a square screen: full height, (1920 - 1080) / 2 = 420 px off each side.
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1080, 1080, 1280, 720, aa))
        assertTrue(AutoKitRecovery.cropsAndroidAutoBars(1080, 1080, 1280, 720, aa))
    }

    @Test fun sameShapeAsTheScreenIsUnchanged() {
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1920, 1080, 1920, 1080, aa))
        assertFalse(AutoKitRecovery.cropsAndroidAutoBars(1920, 1080, 1280, 720, aa))
    }

    @Test fun carPlayAndUnknownPhonesKeepAspectFit() {
        assertEquals(1280 to 720, AutoKitRecovery.layout(1920, 720, 1920, 1080, carPlay))
        assertEquals(1280 to 720, AutoKitRecovery.layout(1920, 720, 1920, 1080, null))
        assertEquals(1920 to 720, AutoKitRecovery.layout(1920, 720, 1920, 720, carPlay))
    }

    @Test fun nonTierAndroidAutoFrameKeepsAspectFit() {
        // Only the sizes Android Auto sends carry the box's bars; anything else is not cut.
        assertEquals(1920 to 720, AutoKitRecovery.layout(1920, 720, 1920, 720, aa))
        assertEquals(AutoKitRecovery.fit(1920, 720, 1600, 900), AutoKitRecovery.layout(1920, 720, 1600, 900, aa))
    }

    @Test fun touchMapsOverTheWholeOversizedView() {
        // The view is 1920x1080 with 180 px off-screen above; the screen's top-left is view y=180.
        val topLeftOfScreen = CarPlayBoxTouchScaler.scale(0f, 180f, 1920, 1080)
        assertEquals(0, topLeftOfScreen.x)
        assertEquals(1666, topLeftOfScreen.y)
        val bottomRightOfScreen = CarPlayBoxTouchScaler.scale(1920f, 900f, 1920, 1080)
        assertEquals(10000, bottomRightOfScreen.x)
        assertEquals(8333, bottomRightOfScreen.y)
    }

    @Test fun invalidSizesFallBackToFit() {
        assertEquals(0 to 720, AutoKitRecovery.layout(0, 720, 1920, 1080, aa))
        assertEquals(1920 to 720, AutoKitRecovery.layout(1920, 720, 8, 8, aa))
    }

    // CarLink 10172: Android Auto filled: from the visible screen's top-left, scaled by the 1920x1080 frame;
    // the view is 1920x1080 at top -180 on a 1920x720 screen.
    @Test fun androidAutoFillTouchStartsAtTheScreenAndScalesByTheFrame() {
        val screenTop = AutoKitRecovery.touch(960f, 180f, 0, -180, 1920, 1080, 1920, 720, androidAutoFill = true)
        assertEquals(5000, screenTop.x); assertEquals(0, screenTop.y)
        val screenBottom = AutoKitRecovery.touch(1920f, 900f, 0, -180, 1920, 1080, 1920, 720, androidAutoFill = true)
        assertEquals(10000, screenBottom.x); assertEquals(6666, screenBottom.y)
        val middle = AutoKitRecovery.touch(480f, 540f, 0, -180, 1920, 1080, 1920, 720, androidAutoFill = true)
        assertEquals(2500, middle.x); assertEquals(3333, middle.y)
    }

    @Test fun carPlayAndFitTouchStaysOverTheView() {
        // Aspect fit (no fill): unchanged, over the view.
        val t = AutoKitRecovery.touch(640f, 360f, 320, 0, 1280, 720, 1920, 720, androidAutoFill = false)
        assertEquals(5000, t.x); assertEquals(5000, t.y)
    }

    // CarLink 10165: the dongle's restart after the driver leaves does not reopen AutoKit for a minute.
    @Test fun autoKitIsHeldForAMinuteAfterTheDriverLeaves() {
        assertFalse(AutoKitRoute.heldAfterDriverLeft(now = 100_000L, leftAt = 0L))
        assertTrue(AutoKitRoute.heldAfterDriverLeft(now = 113_000L, leftAt = 100_000L))
        assertFalse(AutoKitRoute.heldAfterDriverLeft(now = 160_000L, leftAt = 100_000L))
    }
}

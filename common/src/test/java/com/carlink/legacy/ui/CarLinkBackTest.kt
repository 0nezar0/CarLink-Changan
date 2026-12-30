package com.carlink.legacy.ui

import android.content.Intent
import android.view.ViewGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Back goes one step towards CarLink's Home, and the app takes the swipe itself on every screen but Home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarLinkBackTest {
    @Test
    fun backFromSettingsReturnsToHomeInsteadOfLeavingTheApp() {
        val activity = Robolectric.buildActivity(CarLinkLegacyActivity::class.java, Intent().putExtra("page", "settings")).setup().get()
        fun shown() = activity.findViewById<ViewGroup>(android.R.id.content).let { it.getChildAt(it.childCount - 1) } // the one fading in
        assertTrue(shown() is CarLinkSettingsLayout)
        assertTrue(activity.back.handling)
        var steps = 0
        while (shown() !is CarLinkHomeLayout && steps++ < 3) {
            assertTrue(activity.back.handling)
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertFalse(activity.isFinishing)
        }
        assertTrue(shown() is CarLinkHomeLayout)
        @Suppress("DEPRECATION") activity.onBackPressed()
        assertTrue(activity.isFinishing)
    }
}

package com.carlink.legacy.ui

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CarLinkMotionTest {
    private var controller: ActivityController<out Activity>? = null

    @After fun close() { controller?.pause()?.stop()?.destroy() }

    /** Frame by frame, as a screen draws. */
    private fun pass(millis: Long) = repeat((millis / 10).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS) }

    private fun step(active: Int, still: Boolean = false) =
        LinkDialView.Reading(color = -1, segments = 4, active = active, armed = false, still = still)

    private fun dial(): LinkDialView {
        val c = Robolectric.buildActivity(Activity::class.java).also { controller = it }.setup()
        return LinkDialView(c.get()).also { c.get().setContentView(it, FrameLayout.LayoutParams(200, 200)); pass(20) }
    }

    @Test fun theDialMovesToTheNextStepAndStopsThere() {
        ShadowChoreographer.setPaused(true)
        val dial = dial()
        dial.reading = step(0)
        dial.reading = step(2)
        assertTrue("it does not jump: ${dial.filled}", dial.filled < 0.5f)
        pass(LinkDialView.FILL_MILLIS + 200)
        assertEquals(0.5f, dial.filled, 0.001f)
        dial.reading = step(0)
        assertEquals("a new attempt starts empty at once", 0f, dial.filled, 0f)
    }

    @Test fun simpleEffectsLightTheStepAtOnce() {
        val dial = dial()
        dial.reading = step(0, still = true)
        dial.reading = step(3, still = true)
        assertEquals(0.75f, dial.filled, 0f)
    }

    private fun home(simple: Boolean): CarLinkLegacyActivity {
        val app = RuntimeEnvironment.getApplication()
        LegacySettingsPrefs.setSetupDone(app, true)
        LegacySettingsPrefs.setLiteRendering(app, simple)
        return Robolectric.buildActivity(CarLinkLegacyActivity::class.java, Intent()).also { controller = it }.setup().get()
            .also { pass(50) }
    }

    private fun CarLinkLegacyActivity.screens(): List<View> =
        findViewById<ViewGroup>(android.R.id.content).let { c -> (0 until c.childCount).map(c::getChildAt) }

    private fun CarLinkLegacyActivity.open(page: String) =
        CarLinkLegacyActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }
            .invoke(this, Intent().putExtra("page", page))

    @Test fun anotherScreenFadesInAndLeavesOnlyItself() {
        ShadowChoreographer.setPaused(true)
        val activity = home(simple = false)
        val before = activity.screens().single()
        activity.open("settings")
        assertEquals("the old one stays below until the new one is there", 2, activity.screens().size)
        assertSame(before, activity.screens().first())
        pass(600)
        val now = activity.screens().single()
        assertNotSame(before, now)
        assertEquals(1f, now.alpha, 0f)
    }

    @Test fun simpleEffectsChangeTheScreenAtOnce() {
        val activity = home(simple = true)
        activity.open("settings")
        assertEquals(1, activity.screens().size)
        assertEquals(1f, activity.screens().single().alpha, 0f)
    }
}

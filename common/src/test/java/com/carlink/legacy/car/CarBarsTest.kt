package com.carlink.legacy.car

import android.app.Application
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.GridView
import android.widget.LinearLayout
import com.carlink.legacy.ui.LegacySettingsPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CarBarsTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private fun sent(action: String) = shadowOf(app).broadcastIntents.count { it.action == action }

    @Test
    fun theCarsBarIsHiddenWhereTheDriverChoseIt() {
        fun hidden(mode: String, pkg: String) = CarStatusBar.wantsHidden(mode, pkg, "own", "home", setOf("maps"))
        assertFalse(hidden(LegacySettingsPrefs.HIDE_BAR_OFF, "own"))
        assertTrue(hidden(LegacySettingsPrefs.HIDE_BAR_ALL, "music"))
        assertTrue(hidden(LegacySettingsPrefs.HIDE_BAR_ALL, "own"))
        assertFalse(hidden(LegacySettingsPrefs.HIDE_BAR_ALL, "home"))
        assertFalse("the CS75 Plus's own home", hidden(LegacySettingsPrefs.HIDE_BAR_ALL, "com.faurecia.app.in"))
        assertTrue(hidden(LegacySettingsPrefs.HIDE_BAR_SELECTED, "maps"))
        assertTrue(hidden(LegacySettingsPrefs.HIDE_BAR_SELECTED, "own"))
        assertFalse(hidden(LegacySettingsPrefs.HIDE_BAR_SELECTED, "music"))
    }

    @Test
    fun hideIsRepeatedWhileHiddenAndShowIsSentOnce() {
        CarStatusBar.inFront(app, app.packageName)
        assertEquals("nothing is sent while the driver has not asked", 0, sent(CarStatusBar.ACTION_HIDE))
        LegacySettingsPrefs.setHideBarMode(app, LegacySettingsPrefs.HIDE_BAR_ALL)
        CarStatusBar.inFront(app, app.packageName)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(2_100))
        assertEquals(4, sent(CarStatusBar.ACTION_HIDE))
        CarStatusBar.inFront(app, null)
        CarStatusBar.inFront(app, null)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertEquals(4, sent(CarStatusBar.ACTION_HIDE))
        assertEquals(1, sent(CarStatusBar.ACTION_SHOW))
    }

    @Test
    fun theEdgeAndTheProjectionDecideWhetherTheStripIsThere() {
        fun wanted(side: String, right: Boolean, projection: Boolean = false, hide: Boolean = false) =
            EdgeNavigationBar.wanted(true, side, right, projection, hide)
        assertTrue(wanted(LegacySettingsPrefs.SIDE_BOTH, right = true) && wanted(LegacySettingsPrefs.SIDE_BOTH, right = false))
        assertFalse(wanted(LegacySettingsPrefs.SIDE_LEFT, right = true))
        assertTrue(wanted(LegacySettingsPrefs.SIDE_RIGHT, right = true, projection = true))
        assertFalse(wanted(LegacySettingsPrefs.SIDE_RIGHT, right = true, projection = true, hide = true))
        assertFalse(EdgeNavigationBar.wanted(false, LegacySettingsPrefs.SIDE_BOTH, true, false, false))
    }

    @Test
    @Suppress("DEPRECATION")
    fun android44UsesAWindowItKnows() {
        assertEquals(WindowManager.LayoutParams.TYPE_PHONE, EdgeNavigationBar.windowType(19))
        assertEquals(WindowManager.LayoutParams.TYPE_PHONE, EdgeNavigationBar.windowType(21))
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, EdgeNavigationBar.windowType(22))
    }

    @Test
    fun aSwipeInwardOpensTheBarAndTheSameSwipeClosesIt() {
        val service = Robolectric.buildService(CarBarService::class.java).create().get()
        LegacySettingsPrefs.setNavigationBar(app, true)
        LegacySettingsPrefs.setNavigationBarSide(app, LegacySettingsPrefs.SIDE_LEFT)
        val bar = EdgeNavigationBar(service)
        bar.start()
        assertEquals(1, bar.shown.size)
        assertEquals("a closed strip has no buttons", 0, (bar.shown[0] as LinearLayout).childCount)
        swipe(bar.shown[0])
        assertEquals(5, (bar.shown[0] as LinearLayout).childCount)
        swipe(bar.shown[0])
        assertEquals(0, (bar.shown[0] as LinearLayout).childCount)
        LegacySettingsPrefs.setNavigationBar(app, false)
        assertEquals(0, bar.shown.size)
        bar.stop()
    }

    private fun swipe(view: View) {
        fun send(action: Int, x: Float, t: Long) = MotionEvent.obtain(0, t, action, x, 300f, 0).let(view::onTouchEvent)
        send(MotionEvent.ACTION_DOWN, 2f, 0)
        send(MotionEvent.ACTION_MOVE, 60f, 40)
        send(MotionEvent.ACTION_UP, 120f, 80)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun tickedAppsAreKept() {
        val screen = Robolectric.buildActivity(InstalledAppsActivity::class.java,
            android.content.Intent(app as Context, InstalledAppsActivity::class.java).putExtra(InstalledAppsActivity.EXTRA_PICK, true)).setup().get()
        fun grid(v: View): GridView? = v as? GridView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { grid(g.getChildAt(it)) } }
        assertNotNull(grid(screen.window.decorView))
        LegacySettingsPrefs.setHideBarApps(app, setOf("maps"))
        assertEquals(setOf("maps"), LegacySettingsPrefs.hideBarApps(app))
    }
}

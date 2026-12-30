package com.carlink.legacy.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.TurnedPicture
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.AppThemeMode
import com.shilapi.xcertplay.WheelZoomSettings
import com.shilapi.xcertplay.host.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "ar-w800dp-h480dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkFloatingPanelTest {
    private lateinit var activity: Activity
    private lateinit var window: ViewGroup

    @Before fun setUp() {
        RuntimeEnvironment.getApplication().applicationInfo.let {
            it.flags = it.flags or ApplicationInfo.FLAG_SUPPORTS_RTL // as in mobile's manifest
        }
        AirPlayPersistence.saveAppThemeMode(RuntimeEnvironment.getApplication(), AppThemeMode.DARK)
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setContentView(FrameLayout(activity).apply { setBackgroundColor(Color.rgb(40, 70, 110)) })
        window = activity.window.decorView as ViewGroup
        LegacySettingsPrefs.dimLevel = 0
        if (AapProjectionActivity.turned == null) CarLinkFloatingPanel.install(RuntimeEnvironment.getApplication())
        CarLinkFloatingPanel.attach(activity)
        layout()
    }

    private fun layout() {
        window.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY))
        window.layout(0, 0, 800, 480)
    }

    private fun views(v: View = window): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    private fun bubble() = views().first { it.contentDescription == activity.getString(R.string.carlink_switcher_bubble) }
    private fun row(text: Int) = views().filterIsInstance<TextView>().firstOrNull { it.text == activity.getString(text) }

    private fun touch(action: Int, x: Float, y: Float) = MotionEvent.obtain(0, 0, action, x, y, 0).let {
        val handled = window.dispatchTouchEvent(it); it.recycle(); handled
    }

    @Test fun tapOpensThePanelAndTheRestOfTheScreenStaysThePhones() {
        assertFalse(touch(MotionEvent.ACTION_DOWN, 300f, 300f))
        val bare = Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }
        save(bare, "floating-button-ar")
        val b = bubble()
        val x = b.x + b.width / 2
        val y = b.y + b.height / 2
        touch(MotionEvent.ACTION_DOWN, x, y)
        touch(MotionEvent.ACTION_UP, x, y)
        layout()
        assertNotNull(row(R.string.carlink_home_disconnect))
        val shot = Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)
        window.draw(Canvas(shot))
        save(shot, "floating-panel-ar")
    }

    private fun save(shot: Bitmap, name: String) = File("build/outputs/carlink-legacy-fit").apply { mkdirs() }
        .resolve("$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun aNewSizeIsSavedAndWaitsForTheDriversReconnect() {
        LegacySettingsPrefs.setInterfaceSize(activity, LegacySettingsPrefs.SIZE_MEDIUM)
        CarLinkFloatingPanel.toggle(activity)
        assertNull(row(R.string.carlink_switcher_size_reconnect))
        row(R.string.carlink_settings_size_large)!!.performClick()
        assertEquals(LegacySettingsPrefs.SIZE_LARGE, LegacySettingsPrefs.interfaceSize(activity))
        assertNotNull(row(R.string.carlink_switcher_size_reconnect))
        layout()
        val disconnect = row(R.string.carlink_home_disconnect)!!
        val at = IntArray(2).also(disconnect::getLocationInWindow)
        assertTrue("disconnect ends at ${at[1] + disconnect.height}", at[1] + disconnect.height <= 480)
        save(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }, "floating-size-ar")
    }

    @Test fun aCustomSizeIsPickedInStepsAndSaved() {
        LegacySettingsPrefs.setInterfaceSize(activity, LegacySettingsPrefs.SIZE_MEDIUM)
        CarLinkFloatingPanel.toggle(activity)
        layout()
        (row(R.string.carlink_switcher_custom_size)!!.parent as View).performClick()
        layout()
        assertNull("the page replaces the panel", row(R.string.carlink_switcher_home))
        fun step(by: String) = views().filterIsInstance<TextView>().first { it.text == by }.performClick()
        step("+10")
        layout()
        save(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }, "floating-custom-size")
        row(R.string.carlink_switcher_custom_size_apply)!!.performClick()
        layout()
        assertEquals(LegacySettingsPrefs.SIZE_CUSTOM, LegacySettingsPrefs.interfaceSize(activity))
        assertEquals(132, LegacySettingsPrefs.interfacePercent(activity))
        assertNotNull(row(R.string.carlink_switcher_size_reconnect))
        save(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }, "floating-custom-chosen")
    }

    @Test fun thePanelLeavesMostOfTheScreenToTheProjection() {
        CarLinkFloatingPanel.toggle(activity)
        layout()
        val card = generateSequence(row(R.string.carlink_home_disconnect)!! as View) { it.parent as? View }.first { it is android.widget.ScrollView }
        assertTrue("${card.width}x${card.height}", card.width <= 800 * 0.55 && card.height <= 480 * 0.7)
        assertTrue("room for a finger", (row(R.string.carlink_home_disconnect)!!.parent as View).height >= 38)
        assertTrue(bubble().layoutParams.width in 38..44)
    }

    @Test @Config(qualifiers = "ar-w360dp-h740dp-port-xxhdpi") fun aPhoneHeldUprightShowsEveryButton() = upright("ar")

    @Test @Config(qualifiers = "en-w360dp-h740dp-port-xxhdpi") fun aPhoneHeldUprightShowsEveryButtonInEnglish() = upright("en")

    private fun upright(name: String) {
        val layer = window.findViewWithTag<View>("carlink-floating")
        fun place(w: Int, h: Int) {
            layer.layoutParams = FrameLayout.LayoutParams(w, h)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        fun shot(name: String) = save(Bitmap.createBitmap(layer.width, layer.height, Bitmap.Config.ARGB_8888).also { layer.draw(Canvas(it)) }, name)
        place(1080, 2220)
        CarLinkFloatingPanel.toggle(activity)
        place(1080, 2220)
        shot("floating-upright-$name")
        assertEquals(1, row(R.string.carlink_home_disconnect)!!.lineCount)
        for (text in views().filterIsInstance<TextView>().filter { it.isShown && it.text.isNotEmpty() && it.layout != null })
            assertTrue("cut: ${text.text}", text.layout.height <= text.height - text.compoundPaddingTop - text.compoundPaddingBottom + 1)
        // Turned with the panel open: it is laid out again and still ends inside the screen.
        place(2220, 1080)
        val disconnect = row(R.string.carlink_home_disconnect)!!
        val at = IntArray(2).also(disconnect::getLocationInWindow)
        shot("floating-turned-$name")
        assertEquals(1, disconnect.lineCount)
        assertTrue("ends at ${at[1] + disconnect.height}", at[1] + disconnect.height <= 1080)
    }

    @Test fun aTurnedPictureReconnectsOnce() {
        assertNull(TurnedPicture.mismatch(1920, 1080, screenLandscape = true))
        assertNull(TurnedPicture.mismatch(1080, 1920, screenLandscape = false))
        assertNull("no picture yet", TurnedPicture.mismatch(0, 0, screenLandscape = false))
        assertNotNull(TurnedPicture.mismatch(1920, 1080, screenLandscape = false))
        AapProjectionActivity.turned!!.invoke(activity)
        val started: Intent = shadowOf(activity).nextStartedActivity
        assertEquals("reconnect", started.getStringExtra("page"))
    }

    @Test fun theButtonStaysWhereItWasLeft() {
        val b = bubble()
        val x = b.x + 5
        val y = b.y + 5
        touch(MotionEvent.ACTION_DOWN, x, y)
        touch(MotionEvent.ACTION_MOVE, x - 300, y + 100)
        touch(MotionEvent.ACTION_UP, x - 300, y + 100)
        val left = b.x
        assertNull(row(R.string.carlink_home_disconnect))
        CarLinkFloatingPanel.attach(activity)
        layout()
        assertEquals(left, bubble().x, 1.5f)
    }

    @Test fun withoutTheButtonTheMenuGestureStillOpensThePanel() {
        LegacySettingsPrefs.setFloatingButton(activity, false)
        CarLinkFloatingPanel.attach(activity)
        assertEquals(View.GONE, bubble().visibility)
        assertTrue(CarLinkFloatingPanel.toggle(activity))
        assertNotNull(row(R.string.carlink_home_disconnect))
        CarLinkFloatingPanel.toggle(activity)
        assertNull(row(R.string.carlink_home_disconnect))
        assertEquals(View.GONE, bubble().visibility)
    }

    @Test fun thePanelOpensCarLinksOwnSettings() {
        CarLinkFloatingPanel.toggle(activity)
        (row(R.string.carlink_settings_title)!!.parent as View).performClick()
        val started: Intent = shadowOf(activity).nextStartedActivity
        assertEquals(CarLinkLegacyActivity::class.java.name, started.component!!.className)
        assertEquals("settings", started.getStringExtra("page"))
    }

    @Test fun theStereoTileOpensTheStereosLauncher() {
        CarLinkFloatingPanel.toggle(activity)
        val stereo = row(R.string.carlink_switcher_stereo_home)!!
        assertNotNull(row(R.string.carlink_switcher_stereo_home_value))
        (stereo.parent as View).performClick()
        val started: Intent = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, started.action)
        assertTrue(started.categories.orEmpty().contains(Intent.CATEGORY_HOME))
    }

    @Test fun theConnectionTypeRowOpensTheSamePickerAsHome() {
        CarLinkFloatingPanel.toggle(activity)
        val title = row(R.string.carlink_home_network_sheet_title)!!
        var target: View = title
        while (!target.isClickable) target = target.parent as View
        target.performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(dialog != null && dialog.isShowing)
        val shown = views(dialog!!.window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(shown.toString(), shown.contains(activity.getString(R.string.carlink_settings_method_auto)))
        assertTrue(shown.toString(), shown.contains(activity.getString(R.string.carlink_settings_method_hotspot)))
    }

    @Test fun theEnginesOwnScreensCannotBeOpened() {
        val pm = activity.packageManager
        val receiverHome = pm.getActivityInfo(ComponentName(activity, "com.andrerinas.openheadunit.main.MainActivity"), 0)
        assertEquals(CarLinkLegacyActivity::class.java.name, receiverHome.targetActivity)
        assertFalse(pm.getActivityInfo(ComponentName(activity, "com.shilapi.xcertplay.DiPlayActivity"), 0).exported)
        assertTrue(runCatching { pm.getActivityInfo(ComponentName(activity, "com.andrerinas.openheadunit.main.SettingsActivity"), 0) }.isFailure)
    }

    @Test fun eachWheelKeyIsListedOnceWithWhatItDoes() {
        assertTrue(CarLinkWheelKeys.roles(zoom = false, joystick = false).isEmpty())
        val both = CarLinkWheelKeys.roles(zoom = true, joystick = true).toMap()
        assertEquals(2, both.getValue(WheelZoomSettings.Role.MODE).size)
        assertEquals(1, both.getValue(WheelZoomSettings.Role.SELECT).size)
        assertFalse(WheelZoomSettings.Role.SIRI in both)
    }

    /** The box's CarPlay had a panel with only the dimmer and the way out (owner, 2026-12-30). */
    @Test fun theBoxHasItsOwnDayNightSizeAndSession() {
        val box = Robolectric.buildActivity(com.carlink.legacy.autokit.LegacyAutoKitActivity::class.java).get()
        val link = com.carlink.legacy.autokit.AutoKitLink
        link.step(3)
        link.phoneType(3)
        link.picture(android.os.SystemClock.elapsedRealtime())
        try {
            box.setTheme(R.style.Theme_Xcertplay)
            activity = box
            window = box.window.decorView as ViewGroup
            CarLinkFloatingPanel.attach(box)
            layout()
            CarLinkFloatingPanel.toggle(box)
            layout()
            assertNotNull(views().filterIsInstance<TextView>().firstOrNull { it.text == "AutoKit" })
            assertNotNull(views().filterIsInstance<TextView>().firstOrNull { it.text == "CarPlay" })
            assertNull("nothing to apply yet", row(R.string.carlink_box_size_apply_now))
            (row(R.string.carlink_switcher_night)!!.parent as View).performClick()
            assertEquals(com.carlink.legacy.autokit.AutoKitNightMode.DAY,
                com.carlink.legacy.autokit.LegacyAutoKitActivity.savedNightMode(box))
            (row(R.string.carlink_box_floating_size)!!.parent as View).performClick()
            assertEquals(com.carlink.legacy.autokit.AutoKitCarPlaySize.LARGE,
                com.carlink.legacy.autokit.AutoKitCarPlaySize.widthMm(box))
            layout()
            assertNotNull(row(R.string.carlink_box_size_apply_now))
            val disconnect = row(R.string.carlink_home_disconnect)!!
            val at = IntArray(2).also(disconnect::getLocationInWindow)
            assertTrue("disconnect ends at ${at[1] + disconnect.height}", at[1] + disconnect.height <= 480)
            save(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }, "floating-box-ar")
        } finally {
            link.ended()
        }
    }
}

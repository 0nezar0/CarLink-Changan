package com.carlink.legacy.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.carlink.legacy.connection.LegacyWirelessPath
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.AppThemeMode
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.DiPlayUpdateDialogs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h700dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkDialogThemeTest {
    private lateinit var activity: Activity

    @Before fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE)
            .edit().remove("app_theme_mode").commit()
        // The device itself reports daytime; Lite must still use its own dark theme.
        activity.resources.configuration.uiMode =
            (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                Configuration.UI_MODE_NIGHT_NO
        AirPlayPersistence.saveAppThemeTimeWindow(activity, false)
    }

    private fun all(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    private fun draw(drawable: android.graphics.drawable.Drawable): Bitmap {
        val old = android.graphics.Rect(drawable.bounds)
        val bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 300, 200)
        drawable.draw(Canvas(bitmap))
        drawable.bounds = old
        return bitmap
    }

    private fun isDark(color: Int): Boolean =
        Color.alpha(color) == 255 && Color.red(color) < 80 && Color.green(color) < 80 && Color.blue(color) < 80

    private fun assertLatest(label: String, dark: Boolean = true) {
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("$label is not shown", dialog != null && dialog.isShowing)
        val panel = dialog.window!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val root = if (panel is android.widget.ScrollView && panel.childCount == 1 &&
            panel.background == null) panel.getChildAt(0) else panel
        val target = if (root.background != null) root else
            all(root).first { it.background != null }
        val bitmap = draw(target.background)
        val p = CarLinkPalette.of(activity)
        assertEquals("$label theme", dark, p.dark)
        val colors = (target.background as android.graphics.drawable.GradientDrawable).colors!!.toList()
        assertTrue("$label background does not use the app's colours: " + colors.map { Integer.toHexString(it) },
            colors.isNotEmpty() && colors.all { it == p.atmosphereFill || it == p.background } &&
                colors.first() == p.atmosphereFill)
        for ((x, y) in listOf(60 to 50, 150 to 100, 240 to 150)) {
            val color = bitmap.getPixel(x, y)
            if (dark) {
                assertTrue("$label background is not dark: " + Integer.toHexString(color), isDark(color))
            } else {
                assertTrue("$label should follow the chosen light theme", Color.red(color) > 150)
            }
        }
        val texts = all(root).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }
        assertTrue("$label has no text", texts.isNotEmpty())
        val allowed = setOf(p.textPrimary, p.textSecondary, p.textTertiary, p.primary, p.onPrimary,
            p.onPrimaryContainer, p.success, p.warning, p.error)
        for (text in texts) {
            assertTrue("$label: unexpected text colour for " + text.text + ": " + Integer.toHexString(text.currentTextColor),
                text.currentTextColor in allowed)
        }
        dialog.dismiss()
        ShadowDialog.reset()
    }

    @Test fun everyPopupDefaultsToTheDarkAppPaletteWhenTheDeviceIsLight() {
        CarLinkSheet(activity, "Title", "Body")
            .choice("Choice", selected = true) {}
            .choice("Other", selected = false) {}
            .apply { field("Hint", "Value") }
            .button("OK")
            .show()
        assertLatest("sheet")

        connectionTypeSheet(activity, LegacyWirelessPath.WIFI_DIRECT).show()
        assertLatest("connection")

        DiPlayPreferences.savePhone(activity, "AA:BB:CC:DD:EE:01", "Test phone")
        phonesSheet(activity, SavedPhones.list(activity), {}, {}, {}).show()
        assertLatest("phones")

        val qr = CarLinkQr.bitmap("https://github.com/0nezar0/CarLink-Changan", 240)
        CarLinkSheet(activity, "Report", "Body").qrContent(qr, "QR", listOf("Details")).show()
        assertLatest("report")

        CarLinkSheet(activity, "Log").qrContent(qr, "QR", listOf("Details"), logTitle = "Log", log = "Line").show()
        assertLatest("full log")
        assertEquals(Color.WHITE, qr.getPixel(0, 0))
        assertEquals(Color.WHITE, qr.getPixel(qr.width - 1, qr.height - 1))
        assertEquals("https://github.com/0nezar0/CarLink-Changan", decodeReportQr(qr))

        DiPlayUpdateDialogs.available(activity, "1.0.2", "- Notes", "Parked", "Download", "Cancel") {}
        assertLatest("update")

        val progress = DiPlayUpdateDialogs.progress(activity) {}
        progress.verifying(activity)
        assertLatest("update progress")
    }

    @Test fun popupsRespectTheAppearanceChosenInTheApp() {
        AirPlayPersistence.saveAppThemeMode(activity, AppThemeMode.DARK)
        CarLinkSheet(activity, "Dark").show()
        assertLatest("chosen dark")

        AirPlayPersistence.saveAppThemeMode(activity, AppThemeMode.LIGHT)
        CarLinkSheet(activity, "Light").show()
        assertLatest("chosen light", dark = false)
        DiPlayUpdateDialogs.available(activity, "1.0.2", "- Notes", "Parked", "Download", "Cancel") {}
        assertLatest("light update", dark = false)
    }
}

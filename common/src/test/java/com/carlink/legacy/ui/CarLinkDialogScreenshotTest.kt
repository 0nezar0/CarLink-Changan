package com.carlink.legacy.ui

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.connection.LegacyWirelessPath
import com.carlink.legacy.diagnostics.LogLine
import com.carlink.legacy.diagnostics.LogSource
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.lang.reflect.Proxy

/** Every kind of popup, as the driver sees it, in Arabic on car screens and a portrait phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkDialogScreenshotTest {
    private data class Screen(val tag: String, val w: Int, val h: Int, val qualifiers: String)

    private val screens = listOf(
        Screen("1920x720", 1920, 720, "ar-w1920dp-h720dp-land-mdpi"),
        Screen("1024x600", 1024, 600, "ar-w1024dp-h600dp-land-mdpi"),
        Screen("800x480", 800, 480, "ar-w800dp-h480dp-land-mdpi"),
        Screen("portrait-1080x2340", 1080, 2340, "ar-w360dp-h780dp-port-xxhdpi"),
    )

    private inline fun <reified T> noop(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    private fun all(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    private fun click(root: View, text: String) {
        var v: View = all(root).filterIsInstance<TextView>().first { it.text.toString() == text }
        while (!v.isClickable && v.parent is View) v = v.parent as View
        assertTrue("Cannot click $text", v.performClick())
    }

    @Test
    fun dialogsRenderInArabicOnEveryScreen() {
        val failures = ArrayList<String>()
        val app = RuntimeEnvironment.getApplication()
        app.applicationInfo.flags = app.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_DIRECT, true)
        for (screen in screens) {
            RuntimeEnvironment.setQualifiers(screen.qualifiers)
            val controller = Robolectric.buildActivity(Activity::class.java).setup()
            val a = controller.get()
            val dm = a.resources.displayMetrics
            val original = dm.density
            dm.widthPixels = screen.w
            dm.heightPixels = screen.h
            val factor = CarLinkScale.factor(100, minOf(screen.w, screen.h) / original)
            CarLinkScale.noteUnscaledDensity(a, original)
            dm.density = original * factor
            dm.scaledDensity = original * factor
            dm.densityDpi = (original * factor * 160).toInt()

            val settings = CarLinkSettingsLayout(a, CarLinkPalette.Dark, noop())
            settings.openTab(CarLinkSettingsLayout.Tab.DISPLAY)
            val diagnostics = CarLinkDiagnostics(a, CarLinkConnector(a) {}, { "CarLinkBox Lite" }, noop())
            val sample = (1..18).map {
                LogLine(1_800_000_000_000L + it * 1000L, if (it % 2 == 0) LogSource.CARPLAY else LogSource.CARLINK,
                    'I', if (it % 3 == 0) "Connected to the phone" else "Connection step $it")
            }
            CarLinkDiagnostics::class.java.getDeclaredField("log").apply { isAccessible = true }.set(diagnostics, sample)
            fun call(name: String) = CarLinkDiagnostics::class.java.getDeclaredMethod(name).apply { isAccessible = true }.invoke(diagnostics)

            fun render(name: String, background: View = settings, open: () -> Unit) {
                try {
                    ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.dismiss()
                    ShadowDialog.reset()
                    open()
                    var tries = 0
                    while (ShadowDialog.getLatestDialog()?.isShowing != true && tries++ < 100) {
                        shadowOf(Looper.getMainLooper()).idle()
                        Thread.sleep(10)
                    }
                    val dialog = ShadowDialog.getLatestDialog()
                    if (name == "full-log") {
                        // The log is read in the background after the dialog opens.
                        repeat(30) {
                            shadowOf(Looper.getMainLooper()).idle()
                            Thread.sleep(10)
                        }
                    }
                    assertTrue("No dialog shown", dialog != null && dialog.isShowing)
                    val window = dialog.window!!
                    val panel = window.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                    (panel.parent as ViewGroup).removeView(panel)
                    val attrs = window.attributes
                    val width = if (attrs.width > 0) minOf(attrs.width, screen.w) else screen.w
                    val gravity = if (attrs.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM)
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
                    (background.parent as? ViewGroup)?.removeView(background)
                    background.layoutDirection = View.LAYOUT_DIRECTION_RTL
                    panel.layoutDirection = View.LAYOUT_DIRECTION_RTL
                    val holder = FrameLayout(a).apply {
                        layoutDirection = View.LAYOUT_DIRECTION_RTL
                        setBackgroundColor(0xFF101820.toInt())
                        addView(background, FrameLayout.LayoutParams(-1, -1))
                        addView(View(a).apply { setBackgroundColor(0x8C000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
                        addView(panel, FrameLayout.LayoutParams(width, -2, gravity))
                    }
                    val ws = View.MeasureSpec.makeMeasureSpec(screen.w, View.MeasureSpec.EXACTLY)
                    val hs = View.MeasureSpec.makeMeasureSpec(screen.h, View.MeasureSpec.EXACTLY)
                    repeat(2) {
                        holder.measure(ws, hs)
                        holder.layout(0, 0, screen.w, screen.h)
                    }
                    val bmp = Bitmap.createBitmap(screen.w, screen.h, Bitmap.Config.ARGB_8888)
                    holder.draw(Canvas(bmp))
                    val out = File("build/outputs/carlink-legacy-screenshots").apply { mkdirs() }
                    File(out, "dialog-$name-ar-${screen.tag}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    println("Dialog $name ${screen.tag}: ${panel.width}x${panel.height}")
                    if (name == "report") {
                        val code = all(panel).filterIsInstance<android.widget.ImageView>()
                            .firstOrNull { it.drawable is android.graphics.drawable.BitmapDrawable }
                        assertTrue("Report has no QR code", code != null && code.width > 0 && code.height > 0)
                        val link = decodeReportQr((code!!.drawable as android.graphics.drawable.BitmapDrawable).bitmap)
                        assertTrue(link.contains("/issues/new"))
                    }
                    assertTrue("$name is outside ${screen.tag}: ${panel.width}x${panel.height}",
                        panel.left >= 0 && panel.top >= 0 && panel.right <= screen.w && panel.bottom <= screen.h)
                    dialog.dismiss()
                } catch (e: Throwable) {
                    e.printStackTrace()
                    failures += "$name ${screen.tag}: $e"
                }
            }

            val connection = CarLinkSettingsLayout(a, CarLinkPalette.Dark, noop())
            connection.openTab(CarLinkSettingsLayout.Tab.CONNECTION)
            render("connection", connection) { connectionTypeSheet(a, LegacyWirelessPath.WIFI_DIRECT).show() }
            render("size") {
                val texts = all(settings).filterIsInstance<TextView>().map { it.text.toString() }
                val names = listOf(a.getString(R.string.carlink_settings_interface_size), a.getString(R.string.carlink_box_carplay_size))
                click(settings, names.first { it in texts })
            }
            render("connection-settings", connection) { click(connection, a.getString(R.string.carlink_settings_method)) }
            render("confirmation", connection) {
                CarLinkSheet(a, a.getString(R.string.carlink_home_forget_title, "iPhone"), a.getString(R.string.carlink_home_forget_body))
                    .button(a.getString(R.string.carlink_home_forget_action))
                    .button(a.getString(R.string.carlink_home_cancel))
                    .show()
            }
            render("update", settings) {
                com.carlink.legacy.update.CarLinkUpdateDialog(
                    a, a.getString(R.string.carlink_update_available_title),
                    a.getString(R.string.carlink_update_version, "v1.0.3"),
                    a.getString(R.string.carlink_update_installed, "v1.0.2"))
                    .notes("- تحسين استقرار الاتصال\n- تحسين عرض النوافذ")
                    .show(
                        com.carlink.legacy.update.CarLinkUpdateAction(R.string.carlink_update_download) {},
                        com.carlink.legacy.update.CarLinkUpdateAction(R.string.carlink_update_later) {},
                        com.carlink.legacy.update.CarLinkUpdateAction(R.string.carlink_update_ignore) {},
                    )
            }
            val diagView = diagnostics.view
            render("report", diagView) { call("report") }
            render("report-fallback", diagView) {
                val session = CarLinkDiagnosticsLayout.Session()
                val link = CarLinkDiagnostics::class.java.getDeclaredMethod("issueLink", CarLinkDiagnosticsLayout.Session::class.java, String::class.java)
                    .apply { isAccessible = true }.invoke(diagnostics, session, "") as String
                CarLinkDiagnostics::class.java.getDeclaredMethod("showCode", String::class.java)
                    .apply { isAccessible = true }.invoke(diagnostics, link)
            }
            val logFile = File(a.filesDir, "diagnostics/current.log")
            logFile.parentFile?.mkdirs()
            logFile.writeText((1..18).joinToString("\n") {
                (System.currentTimeMillis() - (19 - it) * 1000L).toString() + " [4] " +
                    (if (it % 3 == 0) "Connected to the phone" else "Connection step " + it)
            } + "\n")
            render("full-log", diagView) { call("showLogPage") }
            logFile.delete()
            com.shilapi.xcertplay.DiPlayPreferences.savePhone(a, "AA:BB:CC:DD:EE:01", "Nizar iPhone")
            com.shilapi.xcertplay.DiPlayPreferences.savePhone(a, "AA:BB:CC:DD:EE:02", "Family iPhone")
            render("phones", connection) { phonesSheet(a, SavedPhones.list(a), {}, {}, {}).show() }
            diagnostics.close()
            controller.pause().stop().destroy()
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }
}

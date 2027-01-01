package com.carlink.legacy.ui

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.diagnostics.LogLine
import com.carlink.legacy.diagnostics.LogSource
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkReportQrTest {
    private fun all(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    private fun decode(bitmap: Bitmap): String = decodeReportQr(bitmap)

    @Test fun reportShowsAScannableCodeWithoutOpeningABrowser() {
        for (browser in listOf(false, true)) {
            val controller = Robolectric.buildActivity(Activity::class.java).setup()
            val a = controller.get()
            if (browser) {
                val component = android.content.ComponentName("test.browser", "test.browser.Browser")
                shadowOf(a.packageManager).addActivityIfNotPresent(component)
                shadowOf(a.packageManager).addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme("https")
                })
            }
            a.resources.displayMetrics.widthPixels = 1920
            a.resources.displayMetrics.heightPixels = 720
            val callbacks = Proxy.newProxyInstance(CarLinkDiagnostics.Callbacks::class.java.classLoader,
                arrayOf(CarLinkDiagnostics.Callbacks::class.java)) { _, _, _ -> null } as CarLinkDiagnostics.Callbacks
            val d = CarLinkDiagnostics(a, CarLinkConnector(a) {}, { "CarLinkBox Lite" }, callbacks)
            CarLinkDiagnostics::class.java.getDeclaredField("log").apply { isAccessible = true }.set(d,
                listOf(LogLine(1000L, LogSource.CARLINK, 'E', "Connection failed")))
            CarLinkDiagnostics::class.java.getDeclaredMethod("report").apply { isAccessible = true }.invoke(d)
            val dialog = ShadowDialog.getLatestDialog()
            assertTrue(dialog.isShowing)
            val root = dialog.window!!.decorView
            val panel = dialog.window!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            panel.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.AT_MOST))
            panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
            val image = all(root).filterIsInstance<ImageView>().first { it.visibility == View.VISIBLE && it.drawable is BitmapDrawable }
            assertTrue(image.width > 0 && image.height > 0)
            val drawn = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
            image.draw(Canvas(drawn))
            val link = android.net.Uri.parse(decode(drawn))
            assertEquals("https", link.scheme)
            assertTrue(link.path!!.endsWith("/issues/new"))
            assertEquals("bug_report.yml", link.getQueryParameter("template"))
            assertTrue(link.getQueryParameter("log")!!.contains("Connection failed"))
            assertEquals(null, shadowOf(a).nextStartedActivity)
            dialog.dismiss()
            d.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun tooLongReportFallsBackToTheShortLink() {
        val short = "https://github.com/0nezar0/CarLink-Changan/issues/new?template=bug_report.yml"
        val bitmap = CarLinkQr.bitmap(short + "&log=" + "x".repeat(5000), 240, short)
        assertEquals(240, bitmap.width)
        assertEquals(short, decode(bitmap))
        val log = "http://192.168.43.1:41837/b/3f9a1c7e5d2b8a40/"
        assertEquals(log, decode(CarLinkQr.bitmap(log, 360)))
    }
}

internal fun decodeReportQr(bitmap: Bitmap): String {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))).text
}

package com.shilapi.xcertplay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import com.carlink.legacy.car.CarLinkCarPlayIcon
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en", shadows = [CarLinkAutomaticCarPlayIconTest.Bootstrap::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkCustomCarPlayIconTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val background = 0xFF1C2531.toInt()

    @Before fun clean() {
        CarLinkCarPlayIcon.reset(context)
        LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_CHANGAN)
    }

    @After fun finish() = clean()

    private fun image(width: Int, height: Int, name: String = "input.png", jpeg: Boolean = false): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) for (x in 0 until width) {
            bitmap.setPixel(x, y, if (x < width / 2) Color.RED else Color.BLUE)
        }
        val file = File(context.cacheDir, name)
        file.outputStream().use {
            bitmap.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
        return file
    }

    private fun decodeOpaque(bytes: ByteArray): Bitmap {
        assertArrayEquals(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10), bytes.copyOfRange(0, 8))
        val colorType = bytes[25].toInt() and 255
        assertTrue("PNG must not contain an alpha channel", colorType == 2 || colorType == 3)
        assertTrue(bytes.size <= AirPlayPersistence.ICON_MAX_BYTES)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
        assertEquals(192, bitmap.width)
        assertEquals(192, bitmap.height)
        val pixels = IntArray(192 * 192)
        bitmap.getPixels(pixels, 0, 192, 0, 0, 192, 192)
        assertTrue("Every pixel must be opaque", pixels.all { Color.alpha(it) == 255 })
        return bitmap
    }

    @Test fun fitMathKeepsWideTallAndSquareRatios() {
        for ((width, height) in listOf(400 to 200, 200 to 400, 300 to 300, 1920 to 720, 1 to 1000)) {
            val fit = CarLinkCarPlayIcon.fit(width, height, 192)
            assertEquals(width.toFloat() / height, fit.width / fit.height, 0.0001f)
            assertTrue(fit.width <= 192.001f && fit.height <= 192.001f)
            assertEquals(192f, maxOf(fit.width, fit.height), 0.001f)
            assertEquals(fit.left, 192f - fit.left - fit.width, 0.001f)
            assertEquals(fit.top, 192f - fit.top - fit.height, 0.001f)
        }
    }

    @Test fun importedWideTallAndSquareImagesAreCenteredOpaqueAndNotCropped() {
        for ((width, height) in listOf(400 to 200, 200 to 400, 300 to 300)) {
            val input = image(width, height)
            assertTrue(CarLinkCarPlayIcon.importImage(context, Uri.fromFile(input)))
            assertTrue(input.delete())
            val icon = CarLinkCarPlayIcon.custom(context)!!
            val bitmap = decodeOpaque(icon.data)
            try {
                fun content(x: Int, y: Int) = bitmap.getPixel(x, y) != background
                var left = 192
                var right = -1
                var top = 192
                var bottom = -1
                for (y in 0 until 192) for (x in 0 until 192) if (content(x, y)) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                    top = minOf(top, y)
                    bottom = maxOf(bottom, y)
                }
                val expected = CarLinkCarPlayIcon.fit(width, height, 192)
                assertEquals(expected.width, (right - left + 1).toFloat(), 1.5f)
                assertEquals(expected.height, (bottom - top + 1).toFloat(), 1.5f)
                assertEquals(expected.left, left.toFloat(), 1.5f)
                assertEquals(expected.top, top.toFloat(), 1.5f)
                assertEquals(Color.RED, bitmap.getPixel(left + 4, 96))
                assertEquals(Color.BLUE, bitmap.getPixel(right - 4, 96))
                if (width != height) assertEquals(background, bitmap.getPixel(0, 0))
            } finally {
                bitmap.recycle()
            }
        }
        assertTrue(context.cacheDir.listFiles()!!.none { it.name.startsWith("carlink-car-image") })
    }

    @Test fun exifOrientation90RotatesTheImportedPhotoUpright() {
        val input = image(120, 60, "rotated.jpg", jpeg = true)
        ExifInterface(input.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        assertTrue(CarLinkCarPlayIcon.importImage(context, Uri.fromFile(input)))
        val bitmap = decodeOpaque(CarLinkCarPlayIcon.custom(context)!!.data)
        try {
            val top = bitmap.getPixel(96, 24)
            val bottom = bitmap.getPixel(96, 168)
            assertTrue(Color.red(top) > 220 && Color.blue(top) < 35)
            assertTrue(Color.blue(bottom) > 220 && Color.red(bottom) < 35)
            assertEquals(background, bitmap.getPixel(24, 96))
            assertEquals(background, bitmap.getPixel(168, 96))
        } finally {
            bitmap.recycle()
            input.delete()
        }
    }

    @Test fun transparentArtworkIsCompositedOnTheDarkBackground() {
        val input = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
        val bytes = CarLinkCarPlayIcon.encode(input, ExifInterface.ORIENTATION_NORMAL)
        input.recycle()
        val bitmap = decodeOpaque(bytes)
        assertEquals(background, bitmap.getPixel(96, 96))
        assertEquals(background, bitmap.getPixel(0, 0))
        bitmap.recycle()

        val logo = decodeOpaque(CarLinkCarPlayIcon.automatic(context)!!.data)
        logo.recycle()

        val wide = image(300, 100).readBytes()
        val fitted = decodeOpaque(CarLinkCarPlayIcon.fitEncoded(wide))
        assertEquals(background, fitted.getPixel(96, 0))
        assertEquals(Color.RED, fitted.getPixel(10, 96))
        fitted.recycle()
    }

    @Test fun detailedPhotoRemains192PixelsAndWithinTheTransferLimit() {
        val input = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(7)
        for (y in 0 until 192) for (x in 0 until 192) {
            input.setPixel(x, y, Color.rgb((x * 4 + random.nextInt(32)) % 256, (y * 4 + random.nextInt(32)) % 256, random.nextInt(256)))
        }
        val bytes = CarLinkCarPlayIcon.encode(input, ExifInterface.ORIENTATION_NORMAL)
        input.recycle()
        decodeOpaque(bytes).recycle()
    }

    @Test fun customImageWinsOverPresetWhichWinsOverAutomaticLogoAndResetRestoresDefault() {
        val host = Robolectric.buildActivity(CarPlayHostActivity::class.java).setup()
        try {
            val activity = host.get()
            CarPlayHostActivity::class.java.getDeclaredField("airPlayIdentity").apply { isAccessible = true }
                .set(activity, AirPlayIdentity.generate())
            fun advertised() = activity.createAirPlayConfig(CarPlayHostActivity.DisplaySize(1920, 720)).icons.single().data

            val logo = advertised()
            assertArrayEquals(CarLinkCarPlayIcon.automatic(context)!!.data, logo)
            val preset = context.assets.open("car_brands/toyota.png").use { it.readBytes() }
            AirPlayPersistence.saveCustomAirPlayIcon(context, preset)
            assertArrayEquals(preset, advertised())

            val input = image(80, 40)
            assertTrue(CarLinkCarPlayIcon.importImage(context, Uri.fromFile(input)))
            val custom = CarLinkCarPlayIcon.custom(context)!!.data
            assertArrayEquals(custom, advertised())
            LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_OTHER)
            assertArrayEquals(custom, advertised())

            val invalid = File(context.cacheDir, "invalid-image")
            invalid.writeText("not an image")
            assertFalse(CarLinkCarPlayIcon.importImage(context, Uri.fromFile(invalid)))
            invalid.delete()
            assertArrayEquals(custom, advertised())

            assertTrue(CarLinkCarPlayIcon.reset(context))
            assertArrayEquals(activity.defaultAirPlayIconBytes(), advertised())
            LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_CHANGAN)
            assertArrayEquals(logo, advertised())
            input.delete()
        } finally {
            host.pause().stop().destroy()
        }
    }

    @Test fun carTabShowsThePickerAndResetAction() {
        val activity = Robolectric.buildActivity(com.carlink.legacy.ui.CarLinkLegacyActivity::class.java).setup()
        try {
            val a = activity.get()
            val callbacks = java.lang.reflect.Proxy.newProxyInstance(
                com.carlink.legacy.ui.CarLinkSettingsLayout.Callbacks::class.java.classLoader,
                arrayOf(com.carlink.legacy.ui.CarLinkSettingsLayout.Callbacks::class.java),
            ) { _, _, _ -> null } as com.carlink.legacy.ui.CarLinkSettingsLayout.Callbacks
            val layout = com.carlink.legacy.ui.CarLinkSettingsLayout(a, com.carlink.legacy.ui.CarLinkPalette.Dark, callbacks)
            layout.openTab(com.carlink.legacy.ui.CarLinkSettingsLayout.Tab.CAR)
            fun views(v: android.view.View): List<android.view.View> =
                listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
            fun row(id: Int): android.view.View? {
                var v: android.view.View? = views(layout).firstOrNull {
                    it is android.widget.TextView && it.text.toString() == a.getString(id)
                }
                while (v != null && !v.isClickable) v = v.parent as? android.view.View
                return v
            }
            assertNull(row(com.shilapi.xcertplay.host.R.string.carlink_carplay_image_reset))
            assertTrue(row(com.shilapi.xcertplay.host.R.string.carlink_carplay_image_choose)!!.performClick())
            val started = org.robolectric.Shadows.shadowOf(a).nextStartedActivityForResult
            assertNotNull(started)
            assertEquals(CarLinkCarPlayIcon.PICK_IMAGE, started.requestCode)
            assertEquals("image/*", started.intent.type)
            assertTrue(started.intent.action == android.content.Intent.ACTION_OPEN_DOCUMENT ||
                started.intent.action == android.content.Intent.ACTION_GET_CONTENT)

            val input = image(40, 80)
            assertTrue(CarLinkCarPlayIcon.importImage(context, Uri.fromFile(input)))
            input.delete()
            layout.refresh()
            assertTrue(row(com.shilapi.xcertplay.host.R.string.carlink_carplay_image_reset)!!.performClick())
            assertNull(CarLinkCarPlayIcon.custom(context))
            assertNull(row(com.shilapi.xcertplay.host.R.string.carlink_carplay_image_reset))
        } finally {
            activity.pause().stop().destroy()
        }
    }
}

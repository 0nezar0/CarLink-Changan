package com.carlink.core.connection

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.shilapi.xcertplay.AirPlayPersistence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarPlayLogoTest {
    private fun image(width: Int, height: Int): ByteArray {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.RED)
        return ByteArrayOutputStream().use {
            b.compress(Bitmap.CompressFormat.PNG, 100, it)
            b.recycle()
            it.toByteArray()
        }
    }

    private fun normalized(width: Int, height: Int): Bitmap {
        val bytes = CarPlayLogo.normalize(ByteArrayInputStream(image(width, height)))!!
        val result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(192, result.width)
        assertEquals(192, result.height)
        assertEquals(Color.RED, result.getPixel(96, 96))
        return result
    }

    @Test fun wideImageFitsWithTransparentTopAndBottom() {
        val b = normalized(400, 200)
        assertEquals(Color.TRANSPARENT, b.getPixel(96, 5))
        assertEquals(Color.RED, b.getPixel(5, 96))
        assertEquals(Color.TRANSPARENT, b.getPixel(96, 186))
    }

    @Test fun tallImageFitsWithTransparentLeftAndRight() {
        val b = normalized(200, 400)
        assertEquals(Color.TRANSPARENT, b.getPixel(5, 96))
        assertEquals(Color.RED, b.getPixel(96, 5))
        assertEquals(Color.TRANSPARENT, b.getPixel(186, 96))
    }

    @Test fun squareImageFitsWithoutPaddingAndLargeImageIsCapped() {
        val b = normalized(1024, 1024)
        assertEquals(Color.RED, b.getPixel(5, 5))
        assertEquals(Color.RED, b.getPixel(186, 186))
    }

    @Test fun invalidAndOversizeSourcesAreRejected() {
        assertNull(CarPlayLogo.normalize(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertNull(CarPlayLogo.normalize(ByteArrayInputStream(image(8193, 1))))
        val huge = object : InputStream() {
            var remaining = 16 * 1024 * 1024 + 1
            override fun read(): Int = if (remaining-- > 0) 0 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0) return -1
                val n = minOf(remaining, len)
                b.fill(0, off, off + n)
                remaining -= n
                return n
            }
        }
        assertNull(CarPlayLogo.normalize(huge))
    }

    @Test fun defaultArtworkIsA192PixelPngAndChanganStillUsesItsOwnRawResource() {
        val context = RuntimeEnvironment.getApplication()
        val defaultId = CarPlayCarButton.icon(null)
        val bitmap = BitmapFactory.decodeStream(context.resources.openRawResource(defaultId))
        assertEquals(192, bitmap.width)
        assertEquals(192, bitmap.height)
        assertEquals(com.carlink.core.R.raw.carlink_changan_home,
            CarPlayCarButton.icon(com.carlink.core.settings.CarBrand.CHANGAN_CS75_PLUS))
    }

    @Test
    @Config(sdk = [28])
    fun interruptedAndroid9WriteRestoresPreviousArtwork() {
        val context = RuntimeEnvironment.getApplication()
        CarPlayLogo.reset(context)
        assertTrue(CarPlayLogo.save(context, ByteArrayInputStream(image(160, 120))))
        val base = AirPlayPersistence.loadCustomAirPlayIconFile(context)!!
        val original = base.readBytes()
        // Android 9 AtomicFile saves the previous base with a .bak suffix before writing.
        assertTrue(base.renameTo(java.io.File(base.path + ".bak")))
        base.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(original.contentEquals(AirPlayPersistence.loadCustomAirPlayIconBytes(context)!!))
        assertTrue(original.contentEquals(AirPlayPersistence.loadCustomAirPlayIconFile(context)!!.readBytes()))
        CarPlayLogo.reset(context)
        assertFalse(CarPlayLogo.hasCustom(context))
    }

    @Test fun savedArtworkUsesExistingAirPlayStorageAndResetRestoresDefault() {
        val context = RuntimeEnvironment.getApplication()
        CarPlayLogo.reset(context)
        assertFalse(CarPlayLogo.hasCustom(context))
        assertTrue(CarPlayLogo.save(context, ByteArrayInputStream(image(320, 200))))
        val saved = AirPlayPersistence.loadCustomAirPlayIconFile(context)!!.readBytes()
        assertTrue(CarPlayLogo.hasCustom(context))
        assertFalse(CarPlayLogo.save(context, ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertTrue(saved.contentEquals(AirPlayPersistence.loadCustomAirPlayIconFile(context)!!.readBytes()))
        CarPlayLogo.reset(context)
        assertFalse(CarPlayLogo.hasCustom(context))
    }
}

package com.carlink.core.connection

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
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

    private fun normalize(input: InputStream): ByteArray? =
        CarPlayLogo.normalize(input, RuntimeEnvironment.getApplication().cacheDir)

    private fun decodeOpaque(bytes: ByteArray): Bitmap {
        assertEquals("PNG color type must be RGB (not RGBA)", 2, bytes[25].toInt() and 0xff)
        val result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(192, result.width)
        assertEquals(192, result.height)
        assertFalse(result.hasAlpha())
        return result
    }

    private fun normalized(width: Int, height: Int): Bitmap {
        val result = decodeOpaque(normalize(ByteArrayInputStream(image(width, height)))!!)
        assertEquals(Color.RED, result.getPixel(96, 96))
        return result
    }

    @Test fun wideImageFitsWithOpaqueTopAndBottom() {
        val b = normalized(400, 200)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(96, 5))
        assertEquals(Color.RED, b.getPixel(5, 96))
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(96, 186))
    }

    @Test fun tallImageFitsWithOpaqueLeftAndRight() {
        val b = normalized(200, 400)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(5, 96))
        assertEquals(Color.RED, b.getPixel(96, 5))
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(186, 96))
    }

    @Test fun squareImageFitsWithoutPaddingAndLargeImageIsCapped() {
        val b = normalized(1024, 1024)
        assertEquals(Color.RED, b.getPixel(5, 5))
        assertEquals(Color.RED, b.getPixel(186, 186))
    }

    @Test fun transparentArtworkIsCompositedOntoTheSameOpaqueBackground() {
        val transparent = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        transparent.setPixel(50, 50, Color.RED)
        val input = ByteArrayOutputStream().use {
            transparent.compress(Bitmap.CompressFormat.PNG, 100, it)
            transparent.recycle()
            it.toByteArray()
        }
        val b = decodeOpaque(normalize(ByteArrayInputStream(input))!!)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(5, 5))
    }

    /** Inject a real JPEG APP1/EXIF Orientation tag; no reliance on the writer's own rotation. */
    private fun orientedJpeg(orientation: Int): ByteArray {
        val b = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        for (y in 0 until b.height) for (x in 0 until b.width) {
            b.setPixel(x, y, if (x < b.width / 2) Color.RED else Color.BLUE)
        }
        val jpeg = ByteArrayOutputStream().use {
            b.compress(Bitmap.CompressFormat.JPEG, 100, it)
            b.recycle()
            it.toByteArray()
        }
        val exif = byteArrayOf(
            0xff.toByte(), 0xe1.toByte(), 0, 34, // marker, 32-byte payload + length
            0x45, 0x78, 0x69, 0x66, 0, 0, // Exif NUL NUL
            0x49, 0x49, 0x2a, 0, 8, 0, 0, 0, // little-endian TIFF
            1, 0, // one IFD entry
            0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation.toByte(), 0, 0, 0,
            0, 0, 0, 0, // no next IFD
        )
        return jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size)
    }

    @Test fun exifRotation90PutsLandscapePhotoInPortraitOrientation() {
        val b = decodeOpaque(normalize(ByteArrayInputStream(orientedJpeg(ExifInterface.ORIENTATION_ROTATE_90)))!!)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(5, 96))
        assertTrue(Color.red(b.getPixel(96, 30)) > 200)
        assertTrue(Color.blue(b.getPixel(96, 162)) > 200)
        assertTrue(RuntimeEnvironment.getApplication().cacheDir.listFiles().orEmpty().none { it.name.startsWith("carplay-logo-") })
    }

    @Test fun mirroredExifOrientationFlipsThePhotoWithoutStretching() {
        val b = decodeOpaque(normalize(ByteArrayInputStream(orientedJpeg(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)))!!)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(96, 5))
        assertTrue(Color.blue(b.getPixel(30, 96)) > 200)
        assertTrue(Color.red(b.getPixel(162, 96)) > 200)
    }

    @Test fun exifTransposeSwapsAxesWhilePreservingPhotoContent() {
        val b = decodeOpaque(normalize(ByteArrayInputStream(orientedJpeg(ExifInterface.ORIENTATION_TRANSPOSE)))!!)
        assertEquals(CarPlayLogo.BACKGROUND, b.getPixel(5, 96))
        assertTrue(Color.red(b.getPixel(96, 30)) > 200)
        assertTrue(Color.blue(b.getPixel(96, 162)) > 200)
    }

    @Test fun invalidAndOversizeSourcesAreRejected() {
        assertNull(normalize(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertNull(normalize(ByteArrayInputStream(image(8193, 1))))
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
        assertNull(normalize(huge))
    }

    @Test fun defaultArtworkIsA192PixelPngAndChanganStillUsesItsOwnRawResource() {
        val context = RuntimeEnvironment.getApplication()
        val defaultId = CarPlayCarButton.icon(null)
        val bitmap = decodeOpaque(context.resources.openRawResource(defaultId).use { it.readBytes() })
        assertEquals(CarPlayLogo.BACKGROUND, bitmap.getPixel(0, 0))
        assertEquals(CarPlayLogo.BACKGROUND, bitmap.getPixel(191, 191))
        // The Box launcher includes a USB box inside the white frame and a phone island.
        assertEquals(Color.rgb(47, 156, 184), bitmap.getPixel(68, 96))
        assertEquals(CarPlayLogo.BACKGROUND, bitmap.getPixel(127, 93))
        assertEquals(Color.rgb(91, 214, 240), bitmap.getPixel(121, 105))
        assertTrue((0 until 192).all { y -> (0 until 192).all { x -> Color.alpha(bitmap.getPixel(x, y)) == 255 } })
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

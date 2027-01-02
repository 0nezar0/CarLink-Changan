package com.carlink.core.autokit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoKitCarPlayLogoTest {
    private fun image(w: Int = 192, h: Int = 192, color: Int = Color.RED): ByteArray {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            return ByteArrayOutputStream().use { bytes ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                bytes.toByteArray()
            }
        } finally { bitmap.recycle() }
    }

    @Test fun storedCustomImageDoesNotAuthorizeAutoKitUntilExplicitlyEnabled() {
        val app = RuntimeEnvironment.getApplication()
        val logo = AutoKitCarPlayLogo()
        val custom = image()
        com.shilapi.xcertplay.AirPlayPersistence.saveCustomAirPlayIcon(app, custom)
        assertNotNull(com.shilapi.xcertplay.AirPlayPersistence.loadCustomAirPlayIconBytes(app))
        var attempted = 0
        fun upload() = AutoKitCarPlayLogoPreference.ifEnabled(app) {
            attempted++
            logo.take(com.shilapi.xcertplay.AirPlayPersistence.loadCustomAirPlayIconBytes(app))
        }
        assertFalse(AutoKitCarPlayLogoPreference.isEnabled(app))
        assertNull(upload())
        assertEquals(0, attempted)
        AutoKitCarPlayLogoPreference.setEnabled(app, true)
        assertTrue(AutoKitCarPlayLogoPreference.isEnabled(app.applicationContext))
        assertNotNull(upload())
        assertEquals(1, attempted)
        AutoKitCarPlayLogoPreference.setEnabled(app, false)
        assertFalse(AutoKitCarPlayLogoPreference.isEnabled(app.applicationContext))
        assertNull(upload())
        assertEquals(1, attempted)
        assertNotNull(com.shilapi.xcertplay.AirPlayPersistence.loadCustomAirPlayIconBytes(app))
    }

    @Test fun missingInvalidOversizeOrNonSquareArtworkDoesNotCreateAnUpload() {
        val logo = AutoKitCarPlayLogo()
        assertNull(logo.take(null))
        assertNull(logo.take(byteArrayOf(1, 2, 3)))
        assertNull(logo.take(ByteArray(AutoKitCarPlayLogo.MAX_SOURCE_BYTES + 1)))
        assertNull(logo.take(image(192, 100)))
    }

    @Test fun selectedPngIsNormalizedToOpaque180AndUsesOnlyTheDocumentedSendFile() {
        val png = AutoKitCarPlayLogo().take(image())!!
        assertTrue(png.size <= AutoKitCarPlayLogo.MAX_PNG_BYTES)
        assertEquals(2, png[25].toInt() and 0xff) // PNG RGB, not RGBA.
        val decoded = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertEquals(180, decoded.width)
        assertEquals(180, decoded.height)
        assertEquals(Color.RED, decoded.getPixel(90, 90))
        decoded.recycle()
        val wire = CarPlayBoxMessages.carPlayLogoPng(png)
        val frame = (CarPlayBoxFrameCodec.Decoder().feed(wire).single() as CarPlayBoxFrameCodec.Decoded.Message).frame
        assertEquals(0x99, frame.type)
        val payload = ByteBuffer.wrap(frame.payload).order(ByteOrder.LITTLE_ENDIAN)
        val name = ByteArray(payload.int).also { payload.get(it) }
        assertArrayEquals("/etc/oem_icon.png\u0000".toByteArray(Charsets.UTF_8), name)
        val content = ByteArray(payload.int).also { payload.get(it) }
        assertArrayEquals(png, content)
        assertEquals(0, payload.remaining())
    }

    @Test fun oneAttemptPerSelectedArtworkAcrossRecoveryManagersAndCustomResetSendsNothing() {
        val logo = AutoKitCarPlayLogo()
        val first = image()
        assertNotNull(logo.take(first))
        assertNull(logo.take(first.copyOf()))
        assertNull(logo.take(null))
        assertNull(logo.take(first.copyOf()))
        val next = image(color = Color.BLUE)
        assertNotNull(logo.take(next))
        assertNull(logo.take(next.copyOf()))
    }
}

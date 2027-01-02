package com.carlink.core.connection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import com.shilapi.xcertplay.AirPlayPersistence
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.File

/** CarPlay's car-button artwork only; this never changes the projection size or starts a session. */
object CarPlayLogo {
    const val SIZE = 192
    val BACKGROUND = 0xff1c2531.toInt()
    private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
    private const val MAX_SOURCE_EDGE = 8192
    private const val MAX_SOURCE_PIXELS = 32L * 1024 * 1024

    fun hasCustom(context: Context): Boolean = AirPlayPersistence.loadCustomAirPlayIconFile(context) != null

    /** Save only a validated, normalized square; a failed import leaves the existing image alone. */
    fun save(context: Context, input: InputStream): Boolean {
        val normalized = normalize(input, context.cacheDir) ?: return false
        AirPlayPersistence.saveCustomAirPlayIcon(context, normalized)
        return true
    }

    fun reset(context: Context) = AirPlayPersistence.clearCustomAirPlayIcon(context)

    /** Bounds-first, sampled decode, EXIF orientation, then opaque aspect-fit padding. */
    internal fun normalize(input: InputStream, cacheDir: File): ByteArray? {
        val encoded = ByteArrayOutputStream().use { output ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                if (output.size() + count > MAX_SOURCE_BYTES) return null
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || maxOf(w, h) > MAX_SOURCE_EDGE ||
            w.toLong() * h > MAX_SOURCE_PIXELS) return null

        var sample = 1
        while (maxOf(w, h) / sample > SIZE * 2) sample *= 2
        val source = BitmapFactory.decodeByteArray(encoded, 0, encoded.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: return null
        try {
            val orientation = readOrientation(encoded, cacheDir)
            val matrix = orientationMatrix(orientation)
            val oriented = if (matrix.isIdentity) source
                else Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            try {
                val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                try {
                    // CarPlay applies its own rounded mask; send an opaque square, including transparent
                    // parts of the original photo, with the same background as the packaged logo.
                    square.eraseColor(BACKGROUND)
                    square.setHasAlpha(false)
                    val scale = SIZE.toFloat() / maxOf(oriented.width, oriented.height)
                    val width = oriented.width * scale
                    val height = oriented.height * scale
                    val left = (SIZE - width) / 2
                    val top = (SIZE - height) / 2
                    Canvas(square).drawBitmap(oriented, null,
                        RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
                    return ByteArrayOutputStream().use { png ->
                        if (square.compress(Bitmap.CompressFormat.PNG, 100, png)) png.toByteArray() else null
                    }
                } finally {
                    square.recycle()
                }
            } finally {
                if (oriented !== source) oriented.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    /** Use the platform EXIF reader without needing an additional library or storage permission. */
    private fun readOrientation(encoded: ByteArray, cacheDir: File): Int {
        var temporary: File? = null
        return try {
            val file = File.createTempFile("carplay-logo-", ".image", cacheDir)
            temporary = file
            file.writeBytes(encoded)
            ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        } finally {
            temporary?.delete()
        }
    }

    private fun orientationMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }
}

package com.carlink.core.connection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.shilapi.xcertplay.AirPlayPersistence
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** CarPlay's car-button artwork only; this never changes the projection size or starts a session. */
object CarPlayLogo {
    const val SIZE = 192
    private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
    private const val MAX_SOURCE_EDGE = 8192
    private const val MAX_SOURCE_PIXELS = 32L * 1024 * 1024

    fun hasCustom(context: Context): Boolean = AirPlayPersistence.loadCustomAirPlayIconFile(context) != null

    /** Save only a validated, normalized square; a failed import leaves the existing image alone. */
    fun save(context: Context, input: InputStream): Boolean {
        val normalized = normalize(input) ?: return false
        AirPlayPersistence.saveCustomAirPlayIcon(context, normalized)
        return true
    }

    fun reset(context: Context) = AirPlayPersistence.clearCustomAirPlayIcon(context)

    /** Bounds-first, sampled decode, then transparent aspect-fit padding, never crop or stretch. */
    internal fun normalize(input: InputStream): ByteArray? {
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
            val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            try {
                val scale = SIZE.toFloat() / maxOf(source.width, source.height)
                val width = source.width * scale
                val height = source.height * scale
                val left = (SIZE - width) / 2
                val top = (SIZE - height) / 2
                Canvas(square).drawBitmap(source, null,
                    RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
                return ByteArrayOutputStream().use { png ->
                    if (square.compress(Bitmap.CompressFormat.PNG, 100, png)) png.toByteArray() else null
                }
            } finally {
                square.recycle()
            }
        } finally {
            source.recycle()
        }
    }
}

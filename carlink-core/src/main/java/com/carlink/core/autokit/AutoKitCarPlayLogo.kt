package com.carlink.core.autokit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.carlink.core.connection.CarPlayLogo
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** The optional car-button picture, never a firmware image or an arbitrary file upload. */
internal class AutoKitCarPlayLogo {
    private var lastAttempt: ByteArray? = null

    /** Once per selected artwork within this Activity, including USB recovery managers. */
    @Synchronized
    fun take(custom: ByteArray?): ByteArray? {
        if (custom == null || custom.size !in 1..MAX_SOURCE_BYTES) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(custom)
        if (lastAttempt?.contentEquals(digest) == true) return null
        val png = normalize(custom) ?: return null
        // A failed optional write must not keep sending the same frame on every recovery retry.
        lastAttempt = digest
        return png
    }

    companion object {
        const val SIZE = 180
        const val MAX_SOURCE_BYTES = 256 * 1024
        const val MAX_PNG_BYTES = 100 * 1024
        private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)

        private fun normalize(input: ByteArray): ByteArray? {
            if (input.size < PNG_MAGIC.size || !input.copyOfRange(0, PNG_MAGIC.size).contentEquals(PNG_MAGIC)) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(input, 0, input.size, bounds)
            // Accept only our shared normalized square or the maker's already normalized square.
            if (bounds.outWidth != bounds.outHeight || bounds.outWidth !in setOf(CarPlayLogo.SIZE, SIZE)) return null
            val source = BitmapFactory.decodeByteArray(input, 0, input.size) ?: return null
            try {
                val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                try {
                    square.eraseColor(CarPlayLogo.BACKGROUND)
                    square.setHasAlpha(false)
                    Canvas(square).drawBitmap(source, null, Rect(0, 0, SIZE, SIZE), Paint(Paint.FILTER_BITMAP_FLAG))
                    return ByteArrayOutputStream().use { bytes ->
                        if (!square.compress(Bitmap.CompressFormat.PNG, 100, bytes)) null
                        else bytes.toByteArray().takeIf { it.size <= MAX_PNG_BYTES }
                    }
                } finally { square.recycle() }
            } finally { source.recycle() }
        }
    }
}

/** Independent, explicit consent to write OEM artwork to AutoKit's persistent storage. */
object AutoKitCarPlayLogoPreference {
    private const val PREFS = "carlink_boxes"
    private const val KEY = "autokit_custom_logo_upload"
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY, enabled).apply()
    }

    /** No image/file access or USB upload while disabled, including upgrades with old custom art. */
    internal fun ifEnabled(context: Context, artwork: () -> ByteArray?): ByteArray? =
        if (isEnabled(context)) artwork() else null
}

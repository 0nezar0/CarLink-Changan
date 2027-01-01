package com.carlink.legacy.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Black-on-white QR codes for reports and the full log, also on Android 4.4. */
internal object CarLinkQr {
    private fun encode(content: String): BitMatrix =
        QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
                EncodeHintType.MARGIN to 3,
                EncodeHintType.CHARACTER_SET to "UTF-8"))

    /** The detailed link while its modules can be read; otherwise the short one. */
    fun bitmap(content: String, size: Int, fallback: String? = null): Bitmap {
        val detailed = runCatching { encode(content) }.getOrNull()
        val matrix = if (fallback != null && (detailed == null || size / detailed.width < 2)) encode(fallback)
            else detailed ?: encode(content)
        val side = maxOf(1, size)
        val pixels = IntArray(side * side)
        for (y in 0 until side) {
            val my = y * matrix.height / side
            for (x in 0 until side) {
                pixels[y * side + x] = if (matrix[x * matrix.width / side, my]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }
}

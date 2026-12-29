package com.carlink.legacy.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Draws CarLink's near-black graphite canvas lit by one soft radial spotlight behind the dial
 * and a fainter secondary fill for depth. Pure Canvas/RadialGradient (API 19 compatible).
 */
class CarLinkAtmosphereDrawable(
    private val palette: CarLinkPalette,
    private val lightBiasX: Float = 0.72f,
    private val lightBiasY: Float = 0.42f,
    /** Visual effects off: one plain fill, for slow head units. */
    private val plain: Boolean = false,
) : Drawable() {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.background }
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastW = -1
    private var lastH = -1

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return

        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            val cx = b.left + w * lightBiasX
            val cy = b.top + h * lightBiasY
            val r1 = maxOf(w, h) * 0.65f
            lightPaint.shader = RadialGradient(
                cx, cy, r1.coerceAtLeast(1f),
                intArrayOf(
                    withAlpha(palette.atmosphereLight, if (palette.dark) 0.90f else 0.75f),
                    withAlpha(palette.atmosphereLight, 0f),
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            val fx = b.left + w * (1f - lightBiasX)
            val fy = b.top + h * 0.75f
            val r2 = maxOf(w, h) * 0.55f
            fillPaint.shader = RadialGradient(
                fx, fy, r2.coerceAtLeast(1f),
                intArrayOf(
                    withAlpha(palette.atmosphereFill, if (palette.dark) 0.70f else 0.50f),
                    withAlpha(palette.atmosphereFill, 0f),
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }

        canvas.drawRect(b, bgPaint)
        if (plain) return
        canvas.drawRect(b, fillPaint)
        canvas.drawRect(b, lightPaint)
    }

    override fun setAlpha(alpha: Int) {
        bgPaint.alpha = alpha
        lightPaint.alpha = alpha
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bgPaint.colorFilter = colorFilter
        lightPaint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Android API")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

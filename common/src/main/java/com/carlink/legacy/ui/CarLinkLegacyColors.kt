package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * Exact "Graphite and Ion" palette from CarLink's modern theme, adapted for Android Views on API 19+.
 */
data class CarLinkPalette(
    val dark: Boolean,
    val background: Int,
    val bgDeep: Int,
    val atmosphereLight: Int,
    val atmosphereFill: Int,
    val surfaceLow: Int,
    val surface: Int,
    val surfaceHigh: Int,
    val surfaceHighest: Int,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val success: Int,
    val warning: Int,
    val error: Int,
    val glassFill: Int,
    val glassFillPressed: Int,
    val glassStrokeTop: Int,
    val glassStrokeBottom: Int,
    val hairline: Int,
) {
    companion object {
        val Dark = CarLinkPalette(
            dark = true,
            background = 0xFF0C1016.toInt(),
            bgDeep = 0xFF07090D.toInt(),
            atmosphereLight = 0xFF16324A.toInt(),
            atmosphereFill = 0xFF111A26.toInt(),
            surfaceLow = 0xFF12161C.toInt(),
            surface = 0xFF1B1E24.toInt(),
            surfaceHigh = 0xFF24282D.toInt(),
            surfaceHighest = 0xFF2C3036.toInt(),
            primary = 0xFF5BD6F0.toInt(),
            onPrimary = 0xFF03222B.toInt(),
            primaryContainer = 0xFF12343E.toInt(),
            onPrimaryContainer = 0xFFBFF2FB.toInt(),
            textPrimary = 0xFFEEF2F6.toInt(),
            textSecondary = 0xFFA9B3C0.toInt(),
            textTertiary = 0xFF8A95A3.toInt(),
            success = 0xFF7EE2A8.toInt(),
            warning = 0xFFFFB547.toInt(),
            error = 0xFFFF7A70.toInt(),
            glassFill = 0x12FFFFFF,
            glassFillPressed = 0x1EFFFFFF,
            glassStrokeTop = 0x29FFFFFF,
            glassStrokeBottom = 0x0AFFFFFF,
            hairline = 0x1AFFFFFF,
        )

        val Light = CarLinkPalette(
            dark = false,
            background = 0xFFE9EEF6.toInt(),
            bgDeep = 0xFFDDE4F0.toInt(),
            atmosphereLight = 0xFFD2E8F5.toInt(),
            atmosphereFill = 0xFFE2EBF4.toInt(),
            surfaceLow = 0xFFF4F7FB.toInt(),
            surface = 0xFFFFFFFF.toInt(),
            surfaceHigh = 0xFFF1F5F9.toInt(),
            surfaceHighest = 0xFFE2E8F0.toInt(),
            primary = 0xFF006A7E.toInt(),
            onPrimary = 0xFFFFFFFF.toInt(),
            primaryContainer = 0xFFBFF2FB.toInt(),
            onPrimaryContainer = 0xFF03222B.toInt(),
            textPrimary = 0xFF1C1C1E.toInt(),
            textSecondary = 0xFF5A6474.toInt(),
            textTertiary = 0xFF6E7884.toInt(),
            success = 0xFF168450.toInt(),
            warning = 0xFFB07408.toInt(),
            error = 0xFFC62828.toInt(),
            glassFill = 0xCCFFFFFF.toInt(),
            glassFillPressed = 0xFFFFFFFF.toInt(),
            glassStrokeTop = 0x24000000,
            glassStrokeBottom = 0x12000000,
            hairline = 0x1A000000,
        )

        fun of(night: Boolean): CarLinkPalette = if (night) Dark else Light
    }
}

internal fun Context.dpPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
internal fun Context.dpF(dp: Float): Float = dp * resources.displayMetrics.density

internal fun glassCardDrawable(context: Context, palette: CarLinkPalette, radiusDp: Float = 18f, fill: Int = palette.glassFill): Drawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dpF(radiusDp)
        setColor(fill)
        setStroke(maxOf(1, context.dpPx(1)), palette.glassStrokeTop)
    }

internal fun glassCircleDrawable(context: Context, palette: CarLinkPalette): Drawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(palette.glassFill)
        setStroke(maxOf(1, context.dpPx(1)), palette.glassStrokeTop)
    }

internal fun ionPillDrawable(context: Context, palette: CarLinkPalette, fill: Int = palette.primary): Drawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dpF(999f)
        setColor(fill)
    }

internal fun withAlpha(color: Int, alphaFraction: Float): Int {
    val a = (Color.alpha(color) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
    return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
}

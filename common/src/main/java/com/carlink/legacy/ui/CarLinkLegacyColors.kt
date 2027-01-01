package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import com.shilapi.xcertplay.resolveAppNightForContext

/**
 * CarLink Box's graphite palette for Android Views on API 19+, with that app's own green as the accent (the owner's choice for this
 * edition; the main app's accent is cyan).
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
    /** The small tiles that sit on glass: icon backs in rows and in the Home dock. */
    val glassInner: Int,
) {
    companion object {
        val Dark = CarLinkPalette(
            dark = true,
            background = 0xFF0C1016.toInt(),
            bgDeep = 0xFF07090D.toInt(),
            atmosphereLight = 0xFF143A2A.toInt(),
            atmosphereFill = 0xFF111F1A.toInt(),
            surfaceLow = 0xFF12161C.toInt(),
            surface = 0xFF1B1E24.toInt(),
            surfaceHigh = 0xFF24282D.toInt(),
            surfaceHighest = 0xFF2C3036.toInt(),
            primary = 0xFF7EE2A8.toInt(),
            onPrimary = 0xFF05301A.toInt(),
            primaryContainer = 0xFF123A26.toInt(),
            onPrimaryContainer = 0xFFC4F5D8.toInt(),
            textPrimary = 0xFFEEF2F6.toInt(),
            textSecondary = 0xFFA9B3C0.toInt(),
            textTertiary = 0xFF8A95A3.toInt(),
            success = 0xFF7EE2A8.toInt(),
            warning = 0xFFFFB547.toInt(),
            error = 0xFFFF7A70.toInt(),
            glassFill = 0x0FFFFFFF,
            glassFillPressed = 0x1AFFFFFF,
            glassStrokeTop = 0x29FFFFFF,
            glassStrokeBottom = 0x0AFFFFFF,
            hairline = 0x1AFFFFFF,
            glassInner = 0x0FFFFFFF,
        )

        val Light = CarLinkPalette(
            dark = false,
            background = 0xFFE8EBEF.toInt(),
            bgDeep = 0xFFDADFE5.toInt(),
            atmosphereLight = 0xFFF3EEE6.toInt(),
            atmosphereFill = 0xFFDDE2E8.toInt(),
            surfaceLow = 0xFFF7F8FA.toInt(),
            surface = 0xFFF1F3F5.toInt(),
            surfaceHigh = 0xFFE4E8EC.toInt(),
            surfaceHighest = 0xFFDADFE5.toInt(),
            primary = 0xFF18703F.toInt(),
            onPrimary = 0xFFFFFFFF.toInt(),
            primaryContainer = 0xFFCDF0DA.toInt(),
            onPrimaryContainer = 0xFF00301A.toInt(),
            textPrimary = 0xFF0D1117.toInt(),
            textSecondary = 0xFF46505C.toInt(),
            textTertiary = 0xFF5A6470.toInt(),
            success = 0xFF18703F.toInt(),
            warning = 0xFF965A00.toInt(),
            error = 0xFFC2352B.toInt(),
            glassFill = 0x9EFFFFFF.toInt(),
            glassFillPressed = 0xC7FFFFFF.toInt(),
            glassStrokeTop = 0xE6FFFFFF.toInt(),
            glassStrokeBottom = 0x1A0D1117,
            hairline = 0x1A0D1117,
            glassInner = 0x9EFFFFFF.toInt(),
        )

        // Old and slow head units: the same colours as solid fills. Glass over a flat background is
        // almost the background itself on a weak panel, so cards and buttons lose their edges.
        private val SolidDark = Dark.copy(glassFill = Dark.surface, glassFillPressed = Dark.surfaceHighest,
            glassInner = Dark.surfaceHighest, glassStrokeTop = 0xFF3A414B.toInt(), glassStrokeBottom = 0xFF2A2F37.toInt(),
            hairline = 0xFF2A2F37.toInt())
        private val SolidLight = Light.copy(glassFill = 0xFFFFFFFF.toInt(), glassFillPressed = Light.surfaceHigh,
            glassInner = Light.surfaceHigh, glassStrokeTop = 0xFFC9CFD6.toInt(), glassStrokeBottom = 0xFFC9CFD6.toInt(),
            hairline = 0xFFDADFE5.toInt())

        fun of(night: Boolean, solid: Boolean = false): CarLinkPalette =
            if (night) { if (solid) SolidDark else Dark } else { if (solid) SolidLight else Light }

        fun of(context: Context): CarLinkPalette {
            // Lite is dark until the driver chooses another appearance, including popups opened
            // before or outside the main CarLink screen.
            val saved = context.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE)
                .contains("app_theme_mode")
            val night = if (saved) resolveAppNightForContext(context) else true
            return of(night, LegacySettingsPrefs.liteRendering(context))
        }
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

/** The opaque panel behind popups, using the colours of CarLink's own screens. */
internal fun popupBackground(context: Context, palette: CarLinkPalette): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (LegacySettingsPrefs.liteRendering(context)) intArrayOf(palette.background, palette.background)
        else intArrayOf(palette.atmosphereFill, palette.background),
    ).apply {
        setStroke(maxOf(1, context.dpPx(1)), palette.glassStrokeTop)
    }

/** Maps the engine's update-dialog colours to the palette used by CarLink's screens. */
internal fun carLinkUpdateColor(context: Context, color: Int): Int =
    carLinkUpdateColor(context, CarLinkPalette.of(context), color)

internal fun carLinkUpdateColor(context: Context, p: CarLinkPalette, color: Int): Int =
    when (color) {
        Color.rgb(14, 205, 250), Color.rgb(14, 229, 244), Color.rgb(0, 155, 253),
        Color.rgb(80, 233, 255), Color.rgb(0, 163, 255), Color.rgb(24, 229, 233),
        Color.rgb(45, 219, 255), Color.rgb(33, 200, 249), Color.rgb(6, 163, 229) -> p.primary
        Color.rgb(224, 245, 255) -> p.textPrimary
        Color.rgb(164, 191, 220) -> p.textSecondary
        Color.rgb(105, 133, 164) -> p.textTertiary
        Color.rgb(1, 17, 37) -> p.onPrimary
        Color.rgb(15, 82, 120), Color.rgb(0, 120, 188), Color.rgb(0, 109, 169) -> p.hairline
        Color.rgb(0, 150, 244), Color.rgb(4, 189, 245) -> p.glassStrokeTop
        Color.rgb(6, 42, 66), Color.rgb(4, 31, 57), Color.rgb(5, 43, 72) -> p.glassFill
        Color.rgb(5, 66, 103), Color.rgb(3, 35, 62) -> p.glassInner
        Color.rgb(7, 72, 116) -> p.primaryContainer
        Color.rgb(5, 38, 65), Color.rgb(4, 36, 61) ->
            if (LegacySettingsPrefs.liteRendering(context)) p.background else p.atmosphereFill
        Color.rgb(1, 15, 34) -> p.background
        else -> color
    }

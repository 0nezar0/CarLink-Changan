package com.carlink.legacy.autokit

import android.content.Context
import kotlin.math.roundToInt

/** Android Auto DPI preference and calculation for AutoKit box sessions. */
object AutoKitAndroidAutoDpi {
    private const val PREFS = "carlink_boxes"
    private const val KEY_AA_DPI = "autokit_aa_dpi"
    val CHOICES = listOf(0, 120, 160, 200, 240, 280, 320)

    fun savedDpi(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_AA_DPI, 0)

    fun setSavedDpi(context: Context, dpi: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_AA_DPI, if (dpi in CHOICES) dpi else 0).apply()
    }

    fun effectiveDpi(saved: Int, screenDpi: Int, widthPx: Int, heightPx: Int): Int {
        if (saved > 0) return saved.coerceIn(100, 480)
        val shortSide = minOf(widthPx, heightPx).coerceAtLeast(320)
        val base = when {
            shortSide <= 480 -> 140
            shortSide <= 600 -> 160
            shortSide <= 720 -> 180
            else -> 200
        }
        return if (screenDpi in 120..320) ((base + screenDpi) / 2f).roundToInt() else base
    }
}

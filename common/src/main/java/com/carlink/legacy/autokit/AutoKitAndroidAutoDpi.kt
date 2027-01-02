package com.carlink.legacy.autokit

import android.content.Context
import com.andrerinas.openheadunit.utils.AutomaticDensity

/** Android Auto DPI preference and calculation for AutoKit box sessions. */
object AutoKitAndroidAutoDpi {
    private const val PREFS = "carlink_boxes"
    private const val KEY_AA_DPI = "autokit_aa_dpi"

    const val AUTO = 0
    const val WIDE = 100
    val CHOICES = listOf(AUTO, WIDE, 120, 160, 200, 240, 280, 320)

    fun savedDpi(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_AA_DPI, AUTO)

    fun setSavedDpi(context: Context, dpi: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_AA_DPI, if (dpi in CHOICES) dpi else AUTO).apply()
    }

    /**
     * Automatic matches direct Android Auto's density formula at [directPercent] (default 135 = Medium).
     * Explicit DPI choices are clamped to 100..480 (100 gives wide split layout on wide screens).
     */
    fun effectiveDpi(saved: Int, screenDpi: Int, widthPx: Int, heightPx: Int, directPercent: Int = 135): Int {
        if (saved > 0) return saved.coerceIn(100, 480)
        return AutomaticDensity.of(screenDpi, widthPx, heightPx, directPercent.coerceIn(50, 300) / 135f)
    }
}

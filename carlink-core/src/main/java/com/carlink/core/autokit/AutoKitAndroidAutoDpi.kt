package com.carlink.core.autokit

import android.content.Context

/**
 * CarLink 10186: Android Auto size through the AutoKit box (owner's request, the same choices as direct
 * Android Auto's DPI). The box gives Android Auto the density in `/tmp/screen_dpi`, which CarLink sends at
 * every connection (CPC200-CCPA documentation: ARMAndroidAuto reads it for the display density); a higher
 * DPI gives larger controls, 100 Android Auto's wide layout. Automatic sends this screen's own density,
 * as before 10186. The box's CarPlay reads the same file when CarPlay size is Automatic.
 */
object AutoKitAndroidAutoDpi {
    private const val PREFS = "carlink_boxes"
    private const val KEY = "autokit_aa_dpi"

    const val AUTO = 0
    const val WIDE = 100
    val CHOICES = listOf(AUTO, WIDE, 120, 160, 200, 240, 280, 320)

    fun valid(dpi: Int): Int = if (dpi in CHOICES) dpi else AUTO

    /** The density to send: the chosen one, or [screenDpi] for automatic. */
    fun toSend(chosen: Int, screenDpi: Int): Int = valid(chosen).takeIf { it != AUTO } ?: screenDpi

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun dpi(context: Context): Int = valid(prefs(context).getInt(KEY, AUTO))
    fun setDpi(context: Context, dpi: Int) { prefs(context).edit().putInt(KEY, valid(dpi)).apply() }
}

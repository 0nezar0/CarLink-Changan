package com.carlink.core.autokit

import android.content.Context

/**
 * CarLink 10186: Android Auto size through the AutoKit box (owner's request, the same choices as direct
 * Android Auto's DPI). The box gives Android Auto the density in `/tmp/screen_dpi`, which CarLink sends at
 * every connection (CPC200-CCPA documentation: ARMAndroidAuto reads it for the display density); a higher
 * DPI gives larger controls, 100 Android Auto's wide layout. Automatic sends direct Android Auto's density
 * (10187).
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

    /**
     * CarLink 10187 (owner: the app measures both sizes automatically, as direct): direct Android Auto's
     * density for a [w] x [h] picture: its chosen DPI, or on Automatic the screen's density at its size
     * percent, kept to Android Auto's car layout (AaSessionSettings.automaticDensityDpi).
     */
    fun directAutomatic(directDpi: Int, percent: Int, screenDpi: Int, w: Int, h: Int): Int =
        if (directDpi > 0) directDpi
        else com.carlink.core.connection.aa.AaSessionSettings.automaticDensityDpi(screenDpi, w, h, false, percent.takeIf { it > 0 } ?: 100)

    /** What to send this session; reads direct Android Auto's settings (off the main thread). */
    fun forSession(context: Context, screenDpi: Int, w: Int, h: Int): Int {
        val chosen = dpi(context)
        if (chosen != AUTO) return chosen
        val keys = listOf(com.carlink.core.settings.Cs75ProjectionDefaults.AA_DPI_KEY, com.carlink.core.connection.aa.AaSessionSettings.SIZE_PERCENT_KEY)
        val direct = runCatching { com.carlink.core.engine.AndroidAutoSettings.readOrNull(context, keys) }.getOrNull()
        return directAutomatic(direct?.getInt(keys[0], 0) ?: 0, direct?.getInt(keys[1], 100) ?: 100, screenDpi, w, h)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun dpi(context: Context): Int = valid(prefs(context).getInt(KEY, AUTO))
    fun setDpi(context: Context, dpi: Int) { prefs(context).edit().putInt(KEY, valid(dpi)).apply() }
}

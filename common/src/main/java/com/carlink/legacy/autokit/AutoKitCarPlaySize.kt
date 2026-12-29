package com.carlink.legacy.autokit

import android.content.Context

/**
 * CarLink 10186: CarPlay size through the AutoKit box (owner's request, as direct CarPlay's CarPlay size).
 * iOS keeps controls at a fixed physical size, so the size is the screen width in millimetres the box
 * reports to the iPhone (box settings `screenPhysicalW`/`screenPhysicalH`, AppleCarPlay `widthPhysical`):
 * a wider screen gets smaller controls. 0 = automatic: direct CarPlay's own size (10187).
 * The widths are direct CarPlay's presets (Large 250, Medium 300, Small 350 mm).
 */
object AutoKitCarPlaySize {
    private const val PREFS = "carlink_boxes"
    private const val KEY_WIDTH = "autokit_carplay_width_mm"

    const val AUTO = 0
    const val LARGE = 250
    const val MEDIUM = 300
    const val SMALL = 350
    val CHOICES = listOf(AUTO, LARGE, MEDIUM, SMALL)

    fun valid(mm: Int): Int = if (mm in CHOICES) mm else AUTO

    /** The physical size for [widthMm] (any width) on a [displayW] x [displayH] screen; 0 x 0 for none. */
    fun physical(widthMm: Int, displayW: Int, displayH: Int): Pair<Int, Int> {
        val w = widthMm
        if (w <= 0 || displayW <= 0 || displayH <= 0) return 0 to 0
        return w to maxOf(1, Math.round(w.toDouble() * displayH / displayW).toInt())
    }

    /** CarLink 10187: the width to send this session; Automatic is direct CarPlay's own size ([directMm]). */
    fun forSession(widthMm: Int, directMm: Int): Int = valid(widthMm).takeIf { it != AUTO } ?: directMm

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun widthMm(context: Context): Int = valid(prefs(context).getInt(KEY_WIDTH, AUTO))
    fun setWidthMm(context: Context, mm: Int) { prefs(context).edit().putInt(KEY_WIDTH, valid(mm)).apply() }

    /**
     * CarLink 10187 (owner: the app measures both sizes automatically, as direct): Automatic sends direct
     * CarPlay's size, which is its chosen size or, on its own Automatic, the width measured from the screen.
     */
    fun takeForSession(context: Context): Int =
        forSession(widthMm(context), com.shilapi.xcertplay.AirPlayPersistence.loadWidthPhysicalMm(context))
}

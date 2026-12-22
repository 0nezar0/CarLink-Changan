package com.carlink.core.autokit

import android.content.Context

/**
 * CarLink 10186: CarPlay size through the AutoKit box (owner's request, as direct CarPlay's CarPlay size).
 * iOS keeps controls at a fixed physical size, so the size is the screen width in millimetres the box
 * reports to the iPhone (box settings `screenPhysicalW`/`screenPhysicalH`, AppleCarPlay `widthPhysical`):
 * a wider screen gets smaller controls. 0 = automatic, the box's own default, as before 10186.
 * The widths are direct CarPlay's presets (Large 250, Medium 300, Small 350 mm).
 */
object AutoKitCarPlaySize {
    private const val PREFS = "carlink_boxes"
    private const val KEY_WIDTH = "autokit_carplay_width_mm"
    private const val KEY_SENT = "autokit_carplay_width_sent"

    const val AUTO = 0
    const val LARGE = 250
    const val MEDIUM = 300
    const val SMALL = 350
    val CHOICES = listOf(AUTO, LARGE, MEDIUM, SMALL)

    fun valid(mm: Int): Int = if (mm in CHOICES) mm else AUTO

    /** The physical size for [widthMm] on a [displayW] x [displayH] screen; 0 x 0 for automatic. */
    fun physical(widthMm: Int, displayW: Int, displayH: Int): Pair<Int, Int> {
        val w = valid(widthMm)
        if (w == AUTO || displayW <= 0 || displayH <= 0) return 0 to 0
        return w to maxOf(1, Math.round(w.toDouble() * displayH / displayW).toInt())
    }

    /**
     * What to send this session: a chosen width every time; automatic once after a chosen one (the box keeps
     * the value), otherwise nothing, so a driver who never chose a size sends what 10185 sent.
     */
    fun toSend(widthMm: Int, sentBefore: Boolean): Int? = when {
        valid(widthMm) != AUTO -> valid(widthMm)
        sentBefore -> AUTO
        else -> null
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun widthMm(context: Context): Int = valid(prefs(context).getInt(KEY_WIDTH, AUTO))
    fun setWidthMm(context: Context, mm: Int) { prefs(context).edit().putInt(KEY_WIDTH, valid(mm)).apply() }

    /** The width to send this session, or null for none; remembers that a width reached the box. */
    fun takeForSession(context: Context): Int? {
        val p = prefs(context)
        val send = toSend(widthMm(context), p.getBoolean(KEY_SENT, false)) ?: return null
        p.edit().putBoolean(KEY_SENT, send != AUTO).apply()
        return send
    }
}

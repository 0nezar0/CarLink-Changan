package com.carlink.legacy.autokit

import android.content.Context

/**
 * CarLink 10188: day and night for the box's CarPlay from its floating button (owner's request).
 * CPC200-CCPA documentation (command_ids, device-verified 2026-06-23): command 16 StartNightMode and 17
 * StopNightMode switch the CarPlay picture dark or light mid-session; automatic is `/tmp/night_mode` 2,
 * what CarLink sends at every connection since 10182. Kept for the next connections too.
 */
object AutoKitNightMode {
    const val AUTO = 0
    const val DAY = 1
    const val NIGHT = 2
    const val CMD_NIGHT_ON = 16
    const val CMD_NIGHT_OFF = 17
    var onModeChanged: ((Int) -> Unit)? = null

    private const val PREFS = "carlink_boxes"
    private const val KEY = "autokit_night_mode"

    fun next(mode: Int): Int = when (mode) { AUTO -> DAY; DAY -> NIGHT; else -> AUTO }

    /** The command for [mode], or null for automatic (the night-mode file instead). */
    fun command(mode: Int): Int? = when (mode) { DAY -> CMD_NIGHT_OFF; NIGHT -> CMD_NIGHT_ON; else -> null }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun mode(context: Context): Int = prefs(context).getInt(KEY, AUTO).takeIf { it in AUTO..NIGHT } ?: AUTO
    fun setMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY, mode.takeIf { it in AUTO..NIGHT } ?: AUTO).apply()
        onModeChanged?.invoke(mode(context))
    }
}

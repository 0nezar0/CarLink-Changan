package com.shilapi.xcertplay.airplay

import android.content.Context
import kotlin.math.roundToInt

/**
 * CarLink: CarPlay settings for the confirmed AI Box only, never the direct phone's or AutoKit's preferences.
 * Each one follows direct CarPlay until the driver picks a value for the box.
 */
object AiBoxSettings {
    private const val PREFS = "carlink_aibox_settings"
    private const val KEY_WIDTH = "width_mm"
    private const val KEY_CALL = "call_db"
    private const val KEY_MIC = "mic_db"
    private const val KEY_NIGHT = "night_mode"

    /** The size direct CarPlay uses. */
    const val SAME_AS_DIRECT = 0
    /** The widths of direct CarPlay's own sizes (CarPlaySettingsPolicy.widthMm), smallest interface first. */
    const val SMALL = 220
    const val MEDIUM = 180
    const val LARGE = 150
    const val EXTRA_LARGE = 120
    val SIZE_CHOICES = listOf(SAME_AS_DIRECT, SMALL, MEDIUM, LARGE, EXTRA_LARGE)
    val CALL_CHOICES = listOf(-12, -9, -6, -3, 0, 3, 6)
    val MIC_CHOICES = listOf(-6, 0, 3, 6, 9, 12)
    /** CarPlayNightMode keys. */
    val NIGHT_CHOICES = listOf("system", "day", "night")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun level(context: Context, key: String, choices: List<Int>): Int? =
        prefs(context).let { if (it.contains(key)) it.getInt(key, 0) else null }?.takeIf { it in choices }
    private fun setLevel(context: Context, key: String, db: Int?, choices: List<Int>) {
        prefs(context).edit().apply { if (db != null && db in choices) putInt(key, db) else remove(key) }.apply()
    }

    fun widthMm(context: Context): Int =
        prefs(context).getInt(KEY_WIDTH, SAME_AS_DIRECT).takeIf { it in SIZE_CHOICES } ?: SAME_AS_DIRECT
    fun setWidthMm(context: Context, mm: Int) {
        prefs(context).edit().putInt(KEY_WIDTH, mm.takeIf { it in SIZE_CHOICES } ?: SAME_AS_DIRECT).apply()
    }
    /** The floating panel's size tile. */
    fun cycleWidth(context: Context) =
        setWidthMm(context, SIZE_CHOICES[(SIZE_CHOICES.indexOf(widthMm(context)) + 1).mod(SIZE_CHOICES.size)])

    /** Null: direct's level. */
    fun callLevelDb(context: Context): Int? = level(context, KEY_CALL, CALL_CHOICES)
    fun setCallLevelDb(context: Context, db: Int?) = setLevel(context, KEY_CALL, db, CALL_CHOICES)
    fun micGainDb(context: Context): Int? = level(context, KEY_MIC, MIC_CHOICES)
    fun setMicGainDb(context: Context, db: Int?) = setLevel(context, KEY_MIC, db, MIC_CHOICES)

    /** The box's CarPlayNightMode key; null: direct's. */
    fun nightModeKey(context: Context): String? = prefs(context).getString(KEY_NIGHT, null)?.takeIf { it in NIGHT_CHOICES }
    fun setNightModeKey(context: Context, key: String) {
        if (key in NIGHT_CHOICES) prefs(context).edit().putString(KEY_NIGHT, key).apply()
    }

    fun forSession(context: Context, base: AirPlayConfig): AirPlayConfig =
        apply(base, widthMm(context), callLevelDb(context), micGainDb(context))

    /** Change only the advertised physical size; keep the existing pixels, areas and routing intact. */
    internal fun apply(base: AirPlayConfig, chosenMm: Int, callDb: Int?, micDb: Int?): AirPlayConfig {
        val display = base.main
        val main = if (chosenMm == SAME_AS_DIRECT) display else {
            // The chosen width is the visible area's: a turning screen's canvas is wider than what it shows.
            val area = display.viewAreas?.getOrNull(display.initialViewArea)
            val mmPerPixel = chosenMm.toDouble() / (area?.width ?: display.widthPixels).coerceAtLeast(1)
            display.copy(
                widthPhysicalMm = AirPlayDisplaySettings.sanitizeReportedPhysicalMm((display.widthPixels * mmPerPixel).roundToInt()),
                heightPhysicalMm = AirPlayDisplaySettings.sanitizeReportedPhysicalMm((display.heightPixels * mmPerPixel).roundToInt()),
            )
        }
        return base.copy(main = main, aiBoxCallLevelDb = callDb, aiBoxMicGainDb = micDb)
    }
}

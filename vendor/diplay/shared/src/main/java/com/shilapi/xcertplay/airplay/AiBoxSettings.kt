package com.shilapi.xcertplay.airplay

import android.content.Context
import kotlin.math.roundToInt

/** CarLink: settings for the confirmed AI Box only, never the direct phone or AutoKit preferences. */
object AiBoxSettings {
    private const val PREFS = "carlink_aibox_settings"
    const val AUTO = 0
    const val LARGE = 250
    const val MEDIUM = 300
    const val SMALL = 350
    val SIZE_CHOICES = listOf(AUTO, LARGE, MEDIUM, SMALL)
    val CALL_CHOICES = listOf(-12, -9, -6, -3, 0, 3, 6)
    val MIC_CHOICES = listOf(-6, 0, 3, 6, 9, 12)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun valid(value: Int, choices: List<Int>) = if (value in choices) value else 0
    fun widthMm(context: Context) = valid(prefs(context).getInt("width_mm", AUTO), SIZE_CHOICES)
    fun callLevelDb(context: Context) = valid(prefs(context).getInt("call_db", 0), CALL_CHOICES)
    fun micGainDb(context: Context) = valid(prefs(context).getInt("mic_db", 0), MIC_CHOICES)
    fun setWidthMm(context: Context, mm: Int) { prefs(context).edit().putInt("width_mm", valid(mm, SIZE_CHOICES)).apply() }
    fun setCallLevelDb(context: Context, db: Int) { prefs(context).edit().putInt("call_db", valid(db, CALL_CHOICES)).apply() }
    fun setMicGainDb(context: Context, db: Int) { prefs(context).edit().putInt("mic_db", valid(db, MIC_CHOICES)).apply() }

    /** Automatic measures the screen instead of borrowing the direct CarPlay selection. */
    fun forSession(context: Context, base: AirPlayConfig): AirPlayConfig {
        val metrics = context.resources.displayMetrics
        return apply(base, widthMm(context),
            AirPlayDisplaySettings.automaticWidthPhysicalMm(metrics.widthPixels, metrics.xdpi),
            callLevelDb(context), micGainDb(context))
    }

    /** Change only the advertised physical size; keep the existing pixels, areas and routing intact. */
    internal fun apply(base: AirPlayConfig, chosenMm: Int, automaticMm: Int, callDb: Int, micDb: Int): AirPlayConfig {
        val display = base.main
        val width = valid(chosenMm, SIZE_CHOICES).takeIf { it > 0 } ?: automaticMm
        val area = display.viewAreas?.getOrNull(display.initialViewArea)
        val visibleWidth = (area?.width ?: display.widthPixels).coerceAtLeast(1)
        val mmPerPixel = width.toDouble() / visibleWidth
        val main = display.copy(
            widthPhysicalMm = AirPlayDisplaySettings.sanitizeReportedPhysicalMm((display.widthPixels * mmPerPixel).roundToInt()),
            heightPhysicalMm = AirPlayDisplaySettings.sanitizeReportedPhysicalMm((display.heightPixels * mmPerPixel).roundToInt()),
        )
        return base.copy(main = main, aiBoxCallLevelDb = valid(callDb, CALL_CHOICES), aiBoxMicGainDb = valid(micDb, MIC_CHOICES))
    }
}

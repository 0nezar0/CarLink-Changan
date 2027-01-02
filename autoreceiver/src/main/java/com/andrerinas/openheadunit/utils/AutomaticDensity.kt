// CarLink
package com.andrerinas.openheadunit.utils

import kotlin.math.roundToInt

/**
 * The density announced to Android Auto when none was chosen, the main CarLink app's rule. Below about
 * 748x450 dp Android Auto draws a reduced layout: one app at a time, without the media card beside the
 * map (open-headunit #1101/#1108). A phone's or a sharp screen's own density left it far less than that.
 */
object AutomaticDensity {
    private const val MIN_WIDTH_DP = 748
    private const val MIN_HEIGHT_DP = 450

    /** Head units are 120 to 240 dpi; anything sharper is a phone, a tablet or a phone-class panel. */
    private const val SHARP_DPI = 280

    /** A sharp screen is laid out like a car screen 250 mm wide, as in the main app. */
    private const val SHARP_WIDTH_MM = 250f

    /** The driver's interface size, 1 being Medium. The minimum above still caps it, so no size loses the split layout. */
    @Volatile var sizeFactor = 1f

    /** CarLink: optional session percent override (e.g. AI Box custom size) so reconnects keep it. */
    @Volatile var overridePercent = 0

    /** CarLink: the saved size, for every connection, including a cable or a phone that reconnects by itself. */
    fun loadSavedSize(context: android.content.Context) {
        if (overridePercent in 50..300) {
            sizeFactor = overridePercent / 135f
            return
        }
        try {
            val prefs = context.applicationContext.getSharedPreferences("carlink_legacy_settings", android.content.Context.MODE_PRIVATE)
            val size = prefs.getString("aa_size", null) ?: return
            val percent = when (size) {
                "small" -> 100
                "medium" -> 135
                "large" -> 165
                "extra_large" -> 200
                "custom" -> prefs.getInt("aa_custom_percent", 100).coerceIn(50, 300)
                else -> 135
            }
            sizeFactor = percent / 135f
        } catch (_: ClassCastException) {
            // Keep the value the connection already set if an unreadable preference is stored.
        }
    }

    /** [widthPx] x [heightPx] is the picture less its margins. */
    fun of(deviceDpi: Int, widthPx: Int, heightPx: Int, factor: Float = sizeFactor): Int {
        if (widthPx <= 0 || heightPx <= 0) return deviceDpi
        val automatic = if (deviceDpi < SHARP_DPI) deviceDpi
            else minOf(deviceDpi, (maxOf(widthPx, heightPx) * 25.4f / SHARP_WIDTH_MM).roundToInt())
        // CarLink: the main app's percentages of the automatic density (Small 100, Medium 135, Large 165, Extra large 200).
        val percent = (factor * 135f).roundToInt()
        val base = (automatic * percent / 100f).roundToInt()
        if (heightPx > widthPx) return base
        return minOf(base, widthPx * 160 / MIN_WIDTH_DP, heightPx * 160 / MIN_HEIGHT_DP)
    }
}

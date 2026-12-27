package com.carlink.core.settings

import android.content.Context
import android.os.Bundle
import com.carlink.core.connection.HeadUnitSignals
import com.carlink.core.connection.aa.AaSessionSettings
import com.carlink.core.engine.AndroidAutoSettings

/**
 * The AI Box's own Android Auto settings, kept apart from direct Android Auto's (owner, 2026-12-27:
 * the box needs smaller icons than direct). Stored under box-only keys; changing one never changes
 * direct's, and changing direct's never changes the box's. Read at the start of an AI Box session.
 *
 * Size: the same presets as direct's interface size plus a Custom percent in
 * [AaSessionSettings.CUSTOM_PERCENT_RANGE]; default Custom [DEFAULT_PERCENT] % (about 120 dpi on the
 * CS75 Plus, close to the earlier fixed-DPI trial). Resolution: DiAuto's resolutionId choices, default
 * [SAME_AS_DIRECT] keeps whatever direct's session would use. Sound and microphone: direct's media and
 * navigation levels, microphone gain, and the Advanced microphone source, echo canceler, noise
 * suppressor and automatic gain, each defaulting to direct's default.
 */
object AiBoxAndroidAutoSettings {
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_SIZE = "size"
    private const val KEY_PERCENT = "custom_percent"
    private const val KEY_RESOLUTION = "resolution_id"
    private const val KEY_MEDIA_DB = "media_level_db"
    private const val KEY_NAVIGATION_DB = "navigation_level_db"
    private const val KEY_MIC_DB = "mic_gain_db"
    private const val KEY_MIC_SOURCE = "mic_source"
    private const val KEY_MIC_AEC = "mic_echo_canceler"
    private const val KEY_MIC_NS = "mic_noise_suppressor"
    private const val KEY_MIC_AGC = "mic_auto_gain"
    private const val KEY_DAY_NIGHT = "day_night"

    const val DEFAULT_PERCENT = 75
    /** Resolution choice that leaves the session's resolution as direct's settings make it. */
    const val SAME_AS_DIRECT = -1
    val RESOLUTIONS = listOf(SAME_AS_DIRECT, 0, 1, 2, 3, 4)
    val MIC_SOURCES = 0..4

    enum class Size { SMALL, MEDIUM, LARGE, EXTRA_LARGE, CUSTOM }

    data class Values(
        val size: Size = Size.CUSTOM,
        val customPercent: Int = DEFAULT_PERCENT,
        val resolutionId: Int = SAME_AS_DIRECT,
        val mediaLevelDb: Int = 0,
        val navigationLevelDb: Int = 0,
        val micGainDb: Int = 0,
        val micSource: Int = 0,
        val micEchoCanceler: Boolean = false,
        val micNoiseSuppressor: Boolean = false,
        val micAutoGain: Boolean = false,
        /** Null until the driver picks one for the box: direct's is used. */
        val dayNight: DayNight? = null,
    ) {
        /** The percent of the Automatic density this size asks for. */
        val percent: Int
            get() = if (size == Size.CUSTOM) customPercent else AaSessionSettings.sizePercent(
                when (size) {
                    Size.SMALL -> InterfaceSize.SMALL
                    Size.MEDIUM -> InterfaceSize.MEDIUM
                    Size.LARGE -> InterfaceSize.LARGE
                    else -> InterfaceSize.EXTRA_LARGE
                },
            )
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): Values = prefs(context).let { p ->
        Values(
            size = runCatching { Size.valueOf(p.getString(KEY_SIZE, null) ?: Size.CUSTOM.name) }.getOrDefault(Size.CUSTOM),
            customPercent = p.getInt(KEY_PERCENT, DEFAULT_PERCENT).coerceIn(AaSessionSettings.CUSTOM_PERCENT_RANGE),
            resolutionId = p.getInt(KEY_RESOLUTION, SAME_AS_DIRECT).takeIf { it in RESOLUTIONS } ?: SAME_AS_DIRECT,
            mediaLevelDb = p.getInt(KEY_MEDIA_DB, 0).takeIf { it in AudioLevels.PLAYBACK_DB } ?: 0,
            navigationLevelDb = p.getInt(KEY_NAVIGATION_DB, 0).takeIf { it in AudioLevels.NAVIGATION_DB } ?: 0,
            micGainDb = p.getInt(KEY_MIC_DB, 0).takeIf { it in AudioLevels.MIC_DB } ?: 0,
            micSource = p.getInt(KEY_MIC_SOURCE, 0).takeIf { it in MIC_SOURCES } ?: 0,
            micEchoCanceler = p.getBoolean(KEY_MIC_AEC, false),
            micNoiseSuppressor = p.getBoolean(KEY_MIC_NS, false),
            micAutoGain = p.getBoolean(KEY_MIC_AGC, false),
            dayNight = p.getString(KEY_DAY_NIGHT, null)?.let { runCatching { DayNight.valueOf(it) }.getOrNull() },
        )
    }

    fun saveSize(context: Context, size: Size, customPercent: Int = load(context).customPercent) {
        prefs(context).edit().putString(KEY_SIZE, size.name)
            .putInt(KEY_PERCENT, customPercent.coerceIn(AaSessionSettings.CUSTOM_PERCENT_RANGE)).apply()
    }

    /** The floating panel's size tile: the next size, Custom keeping its percent. */
    fun cycleSize(context: Context) {
        val sizes = Size.entries
        saveSize(context, sizes[(load(context).size.ordinal + 1).mod(sizes.size)])
    }

    /**
     * The box's own day/night, kept for its next sessions and applied at once to a running one (DiAuto
     * takes it live). Writes to the engine: off the main thread.
     */
    fun setDayNight(context: Context, mode: DayNight) {
        prefs(context).edit().putString(KEY_DAY_NIGHT, mode.name).commit()
        if (!AiBoxEngineRestore.boxInUse(context)) return
        val value = AaSessionSettings.nightMode(mode, stereoLights = HeadUnitSignals.lightsNight(context) != null)
        AndroidAutoSettings.writeEngine(context, Bundle().apply { putInt(AaSessionSettings.NIGHT_MODE_KEY, value) })
    }

    fun saveResolution(context: Context, id: Int) {
        prefs(context).edit().putInt(KEY_RESOLUTION, id.takeIf { it in RESOLUTIONS } ?: SAME_AS_DIRECT).apply()
    }

    fun saveMediaLevel(context: Context, db: Int) { prefs(context).edit().putInt(KEY_MEDIA_DB, db).apply() }
    fun saveNavigationLevel(context: Context, db: Int) { prefs(context).edit().putInt(KEY_NAVIGATION_DB, db).apply() }
    fun saveMicGain(context: Context, db: Int) { prefs(context).edit().putInt(KEY_MIC_DB, db).apply() }
    fun saveMicSource(context: Context, source: Int) { prefs(context).edit().putInt(KEY_MIC_SOURCE, source.takeIf { it in MIC_SOURCES } ?: 0).apply() }
    fun saveMicEchoCanceler(context: Context, on: Boolean) { prefs(context).edit().putBoolean(KEY_MIC_AEC, on).apply() }
    fun saveMicNoiseSuppressor(context: Context, on: Boolean) { prefs(context).edit().putBoolean(KEY_MIC_NS, on).apply() }
    fun saveMicAutoGain(context: Context, on: Boolean) { prefs(context).edit().putBoolean(KEY_MIC_AGC, on).apply() }

    const val SETTINGS_SET_KEY = "carlink-aa-settings-set"
    const val BOX_SIZE_LABEL_KEY = "carlink-aibox-size-label"

    /**
     * [session] with the box's values in place of direct's, for an AI Box Android Auto session.
     * The size is a percent of the Automatic density, so a DPI typed in Advanced for direct is not used.
     */
    fun overlay(session: Map<String, Any>, box: Values, stereoLights: Boolean = false): Map<String, Any> = session.toMutableMap().apply {
        put(AaSessionSettings.SIZE_PERCENT_KEY, box.percent)
        put("dpi-pixel-density", 0)
        if (box.resolutionId != SAME_AS_DIRECT) put("resolutionId", box.resolutionId)
        put("media-volume-offset", AudioLevels.aaOffsetPercent(box.mediaLevelDb.coerceAtMost(0)))
        put("assistant-volume-offset", AudioLevels.aaOffsetPercent(box.navigationLevelDb.coerceAtMost(0)))
        put("navigation-volume-offset", AudioLevels.aaOffsetPercent(box.navigationLevelDb.coerceAtMost(0)))
        put(AaSessionSettings.MEDIA_BOOST_KEY, box.mediaLevelDb.coerceAtLeast(0))
        put(AaSessionSettings.NAVIGATION_BOOST_KEY, box.navigationLevelDb.coerceAtLeast(0))
        put(AaSessionSettings.MIC_GAIN_KEY, box.micGainDb)
        put("mic-input-source", box.micSource)
        put("mic-echo-canceler", box.micEchoCanceler)
        put("mic-noise-suppressor", box.micNoiseSuppressor)
        put("mic-auto-gain-control", box.micAutoGain)
        box.dayNight?.let { put(AaSessionSettings.NIGHT_MODE_KEY, AaSessionSettings.nightMode(it, stereoLights)) }
        put(SETTINGS_SET_KEY, "box")
        put(BOX_SIZE_LABEL_KEY, if (box.size == Size.CUSTOM) "CUSTOM ${box.customPercent}%" else box.size.name)
    }
}

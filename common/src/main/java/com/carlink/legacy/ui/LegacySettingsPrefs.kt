package com.carlink.legacy.ui

import android.content.Context

/**
 * Persists the unified CarLink Settings options for the legacy app using the exact same
 * defaults as modern CarLink (trial/upstream-1.1.2-base).
 */
object LegacySettingsPrefs {
    private const val PREFS = "carlink_legacy_settings"

    const val METHOD_AUTOMATIC = "automatic"
    const val METHOD_WIFI_DIRECT = "wifi_direct"
    const val METHOD_CAR_HOTSPOT = "car_hotspot"
    const val METHOD_SAME_WIFI = "same_wifi"

    const val PICTURE_AUTO = "automatic"
    const val PICTURE_720P = "720p"
    const val PICTURE_1080P = "1080p"

    const val SIZE_SMALL = "small"
    const val SIZE_NORMAL = "normal"
    const val SIZE_LARGE = "large"

    const val DAY_NIGHT_AUTO = "automatic"
    const val DAY_NIGHT_DAY = "day"
    const val DAY_NIGHT_NIGHT = "night"
    const val DAY_NIGHT_SCHEDULE = "schedule"

    val AUDIO_DELAY_CHOICES = listOf(0, 150, 300, 500)
    val LEVEL_DB_CHOICES = listOf(-6, -3, 0, 3, 6)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun autoConnectBluetooth(c: Context): Boolean = p(c).getBoolean("auto_bt", true)
    fun setAutoConnectBluetooth(c: Context, v: Boolean) { p(c).edit().putBoolean("auto_bt", v).apply() }

    fun autoConnectUsb(c: Context): Boolean = p(c).getBoolean("auto_usb", true)
    fun setAutoConnectUsb(c: Context, v: Boolean) { p(c).edit().putBoolean("auto_usb", v).apply() }

    fun startOnBoot(c: Context): Boolean = p(c).getBoolean("start_boot", false)
    fun setStartOnBoot(c: Context, v: Boolean) { p(c).edit().putBoolean("start_boot", v).apply() }

    fun connectionMethod(c: Context): String = p(c).getString("method", METHOD_AUTOMATIC) ?: METHOD_AUTOMATIC
    fun setConnectionMethod(c: Context, v: String) { p(c).edit().putString("method", v).apply() }

    fun picture(c: Context): String = p(c).getString("picture", PICTURE_AUTO) ?: PICTURE_AUTO
    fun setPicture(c: Context, v: String) { p(c).edit().putString("picture", v).apply() }

    fun interfaceSize(c: Context): String = p(c).getString("ui_size", SIZE_NORMAL) ?: SIZE_NORMAL
    fun setInterfaceSize(c: Context, v: String) { p(c).edit().putString("ui_size", v).apply() }

    fun dayNight(c: Context): String = p(c).getString("day_night", DAY_NIGHT_AUTO) ?: DAY_NIGHT_AUTO
    fun setDayNight(c: Context, v: String) { p(c).edit().putString("day_night", v).apply() }

    fun soundThroughCarBluetooth(c: Context): Boolean = p(c).getBoolean("sound_bt", false)
    fun setSoundThroughCarBluetooth(c: Context, v: Boolean) { p(c).edit().putBoolean("sound_bt", v).apply() }

    fun audioDelayMs(c: Context): Int = p(c).getInt("audio_delay_ms", 300)
    fun setAudioDelayMs(c: Context, v: Int) { p(c).edit().putInt("audio_delay_ms", v).apply() }

    fun resumeMusic(c: Context): Boolean = p(c).getBoolean("resume_music", true)
    fun setResumeMusic(c: Context, v: Boolean) { p(c).edit().putBoolean("resume_music", v).apply() }

    fun mediaLevelDb(c: Context): Int = p(c).getInt("level_media_db", 0)
    fun setMediaLevelDb(c: Context, v: Int) { p(c).edit().putInt("level_media_db", v).apply() }

    fun navigationLevelDb(c: Context): Int = p(c).getInt("level_nav_db", 0)
    fun setNavigationLevelDb(c: Context, v: Int) { p(c).edit().putInt("level_nav_db", v).apply() }

    fun callLevelDb(c: Context): Int = p(c).getInt("level_call_db", 0)
    fun setCallLevelDb(c: Context, v: Int) { p(c).edit().putInt("level_call_db", v).apply() }

    fun callAudioAsMedia(c: Context): Boolean = p(c).getBoolean("call_as_media", false)
    fun setCallAudioAsMedia(c: Context, v: Boolean) { p(c).edit().putBoolean("call_as_media", v).apply() }

    fun micGainDb(c: Context): Int = p(c).getInt("mic_gain_db", 0)
    fun setMicGainDb(c: Context, v: Int) { p(c).edit().putInt("mic_gain_db", v).apply() }

    fun sendCarLocation(c: Context): Boolean = p(c).getBoolean("send_location", true)
    fun setSendCarLocation(c: Context, v: Boolean) { p(c).edit().putBoolean("send_location", v).apply() }

    fun rightHandDrive(c: Context): Boolean = p(c).getBoolean("rhd", false)
    fun setRightHandDrive(c: Context, v: Boolean) { p(c).edit().putBoolean("rhd", v).apply() }

    fun androidAutoBack(c: Context): Boolean = p(c).getBoolean("aa_back", true)
    fun setAndroidAutoBack(c: Context, v: Boolean) { p(c).edit().putBoolean("aa_back", v).apply() }

    fun liteRendering(c: Context): Boolean = p(c).getBoolean("lite_rendering", false)
    fun setLiteRendering(c: Context, v: Boolean) { p(c).edit().putBoolean("lite_rendering", v).apply() }
}

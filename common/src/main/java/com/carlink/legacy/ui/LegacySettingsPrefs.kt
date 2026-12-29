package com.carlink.legacy.ui

import android.content.Context
import com.carlink.legacy.connection.AudioLevels
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.AppThemeMode
import com.shilapi.xcertplay.CarHotspotSetup
import com.shilapi.xcertplay.CarPlayNightMode
import com.shilapi.xcertplay.CarPlayNightSchedule
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode

/**
 * CarLink's settings on this engine, with modern CarLink's choices and defaults.
 *
 * A setting the engine has is read from and written to the engine's own preference, so what the
 * screen shows is what the next session uses. Only what the engine has no preference for, or what
 * CarLink decides per connection ([com.carlink.legacy.connection.LegacySessionSettings]), is kept here.
 */
object LegacySettingsPrefs {
    private const val PREFS = "carlink_legacy_settings"
    private const val ENGINE_PREFS = "xcertplay_airplay"
    private const val DIPLAY_PREFS = "diplay"
    private const val KEY_SEEDED = "engine_seeded"

    const val METHOD_AUTOMATIC = "automatic"
    const val METHOD_WIFI_DIRECT = "wifi_direct"
    const val METHOD_CAR_HOTSPOT = "car_hotspot"
    const val METHOD_SAME_WIFI = "same_wifi"

    const val PICTURE_AUTO = "automatic"
    const val PICTURE_BEST = "best"
    const val PICTURE_BALANCED = "balanced"
    const val PICTURE_LIGHT = "light"

    const val SIZE_SMALL = "small"
    const val SIZE_MEDIUM = "medium"
    const val SIZE_LARGE = "large"
    const val SIZE_EXTRA_LARGE = "extra_large"

    const val DAY_NIGHT_AUTO = "automatic"
    const val DAY_NIGHT_DAY = "day"
    const val DAY_NIGHT_NIGHT = "night"
    const val DAY_NIGHT_SCHEDULE = "schedule"

    const val DELAY_LOW = "low"
    const val DELAY_NORMAL = "normal"
    const val DELAY_HIGH = "high"

    const val ENGINE_CARPLAY = "carplay"
    const val ENGINE_ANDROID_AUTO = "android_auto"

    /** Modern CarLink's screen widths told to the iPhone (`CarPlaySettingsPolicy.widthMm`). */
    private val WIDTH_MM = linkedMapOf(SIZE_SMALL to 220, SIZE_MEDIUM to 180, SIZE_LARGE to 150, SIZE_EXTRA_LARGE to 120)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun engine(c: Context) = c.applicationContext.getSharedPreferences(ENGINE_PREFS, Context.MODE_PRIVATE)

    /**
     * Once: writes modern CarLink's defaults where the driver has not chosen anything, and carries over
     * what an earlier build stored in CarLink's file without the engine reading it. A value already in
     * the engine's preferences is the driver's and stays.
     */
    fun seedEngine(c: Context) {
        val own = p(c)
        if (own.getBoolean(KEY_SEEDED, false)) return
        val stored = engine(c)
        val diplay = c.applicationContext.getSharedPreferences(DIPLAY_PREFS, Context.MODE_PRIVATE)
        fun oldBoolean(key: String): Boolean? = if (own.contains(key)) own.getBoolean(key, false) else null
        fun oldInt(key: String): Int? = if (own.contains(key)) own.getInt(key, 0) else null

        if (!diplay.contains("auto_connect")) setAutoConnectBluetooth(c, oldBoolean("auto_bt") ?: true)
        if (!stored.contains("auto_start_on_boot")) oldBoolean("start_boot")?.let { setStartOnBoot(c, it) }
        if (!stored.contains("display_width_physical_mm")) {
            setInterfaceSize(c, own.getString("ui_size", null)?.takeIf { it in WIDTH_MM } ?: SIZE_MEDIUM)
        }
        if (!stored.contains("carplay_night_mode")) own.getString("day_night", null)?.let { setDayNight(c, it) }
        if (!stored.contains("right_hand_drive")) oldBoolean("rhd")?.let { setRightHandDrive(c, it) }
        oldBoolean("sound_bt")?.let { if (it) setSoundThroughCarBluetooth(c, true) }
        oldBoolean("call_as_media")?.let { if (it) setCallAudioAsMedia(c, true) }
        oldInt("level_media_db")?.let { if (it != 0) setMediaLevelDb(c, it) }
        oldInt("level_nav_db")?.let { if (it != 0) setNavigationLevelDb(c, it) }
        oldInt("level_call_db")?.let { if (it != 0) setCallLevelDb(c, it) }
        // The wireless way chosen on the engine's own screen before CarLink's was connected to it.
        if (!own.contains("method") && stored.contains("wireless_hotspot_mode")) {
            when (AirPlayPersistence.loadWirelessHotspotMode(c)) {
                WirelessHotspotMode.WIFI_P2P -> setConnectionMethod(c, METHOD_WIFI_DIRECT)
                WirelessHotspotMode.MANUAL -> setConnectionMethod(c, METHOD_CAR_HOTSPOT)
                WirelessHotspotMode.EXISTING_WIFI -> setConnectionMethod(c, METHOD_SAME_WIFI)
                else -> Unit
            }
        }
        // The engine labels CarPlay's back-to-car button "BYD" on every car.
        if (!stored.contains("oem_label") && !CarHotspotSetup.isBydHeadUnit(c)) AirPlayPersistence.saveOemLabel(c, "CarLink")
        // Modern CarLink's own screens are dark until the driver chooses otherwise.
        if (!stored.contains("app_theme_mode")) AirPlayPersistence.saveAppThemeMode(c, AppThemeMode.DARK)
        // CarLink's Home replaces the engine's first-run guide, which would open over CarPlay.
        AirPlayPersistence.saveOnboardingCompleted(c, true)
        own.edit().putBoolean(KEY_SEEDED, true).apply()
    }

    /** The phone kind the Connect button starts. */
    fun selectedEngine(c: Context): String =
        p(c).getString("engine", null) ?: if (DiPlayPreferences.androidModeEnabled(c)) ENGINE_ANDROID_AUTO else ENGINE_CARPLAY
    fun setSelectedEngine(c: Context, v: String) { p(c).edit().putString("engine", v).apply() }

    /** True once wireless Android Auto was started here, so a restart may wait for the phone again. */
    fun lastAndroidAutoWireless(c: Context): Boolean = p(c).getBoolean("aa_wireless", false)
    fun setLastAndroidAutoWireless(c: Context, v: Boolean) { p(c).edit().putBoolean("aa_wireless", v).apply() }

    fun autoConnectBluetooth(c: Context): Boolean = DiPlayPreferences.autoConnect(c)
    fun setAutoConnectBluetooth(c: Context, v: Boolean) = DiPlayPreferences.saveAutoConnect(c, v)

    /** The Android phone used last, so Home can name it. */
    fun androidPhoneName(c: Context): String? = p(c).getString("aa_phone_name", null)
    fun androidPhoneAddress(c: Context): String? = p(c).getString("aa_phone_address", null)
    fun setAndroidPhone(c: Context, address: String?, name: String?) {
        p(c).edit().putString("aa_phone_address", address).putString("aa_phone_name", name).apply()
    }

    /** Set when the driver disconnects, so the phone still in the car does not start again at once; ends by itself. */
    fun autoConnectPaused(c: Context): Boolean =
        System.currentTimeMillis() - p(c).getLong("auto_paused_at", 0L) in 0 until AUTO_PAUSE_MILLIS
    fun setAutoConnectPaused(c: Context, v: Boolean) {
        p(c).edit().putLong("auto_paused_at", if (v) System.currentTimeMillis() else 0L).apply()
    }
    private const val AUTO_PAUSE_MILLIS = 10 * 60_000L

    fun autoConnectUsb(c: Context): Boolean = p(c).getBoolean("auto_usb", true)
    fun setAutoConnectUsb(c: Context, v: Boolean) { p(c).edit().putBoolean("auto_usb", v).apply() }

    /** Android Auto on this screen, without a phone (experimental); off until the driver asks, as in modern CarLink. */
    fun androidAutoOnScreen(c: Context): Boolean = p(c).getBoolean("aa_on_screen", false)
    fun setAndroidAutoOnScreen(c: Context, v: Boolean) { p(c).edit().putBoolean("aa_on_screen", v).apply() }

    /** Stays as the driver left it, also when the screen turns or Settings opens again. */
    fun showAdvanced(c: Context): Boolean = p(c).getBoolean("show_advanced", false)
    fun setShowAdvanced(c: Context, v: Boolean) { p(c).edit().putBoolean("show_advanced", v).apply() }

    fun startOnBoot(c: Context): Boolean = AirPlayPersistence.loadAutoStartOnBoot(c)
    fun setStartOnBoot(c: Context, v: Boolean) = AirPlayPersistence.saveAutoStartOnBoot(c, v)

    fun connectionMethod(c: Context): String = p(c).getString("method", METHOD_AUTOMATIC) ?: METHOD_AUTOMATIC
    fun setConnectionMethod(c: Context, v: String) { p(c).edit().putString("method", v).apply() }

    /** "720p" and "1080p" from the first build count as Automatic: the engine never saw them. */
    fun picture(c: Context): String =
        p(c).getString("picture", PICTURE_AUTO)?.takeIf { it in setOf(PICTURE_BEST, PICTURE_BALANCED, PICTURE_LIGHT) } ?: PICTURE_AUTO
    fun setPicture(c: Context, v: String) {
        p(c).edit().putString("picture", v).apply()
        AirPlayPersistence.saveDisplayScalePercent(c, if (v == PICTURE_LIGHT) 75 else 100)
        AirPlayPersistence.saveFps(c, if (v == PICTURE_BEST) 60 else 30)
    }

    fun interfaceSize(c: Context): String {
        val width = AirPlayPersistence.loadWidthPhysicalMm(c)
        return WIDTH_MM.minByOrNull { kotlin.math.abs(it.value - width) }?.key ?: SIZE_MEDIUM
    }
    fun setInterfaceSize(c: Context, v: String) =
        AirPlayPersistence.saveWidthPhysicalMm(c, WIDTH_MM[v] ?: WIDTH_MM.getValue(SIZE_MEDIUM))

    /** Android Auto's own size, against Medium, by modern CarLink's steps (100, 135, 165 and 200 %). */
    private val ANDROID_AUTO_FACTOR = linkedMapOf(SIZE_SMALL to 100 / 135f, SIZE_MEDIUM to 1f, SIZE_LARGE to 165 / 135f, SIZE_EXTRA_LARGE to 200 / 135f)
    val SIZES: List<String> = ANDROID_AUTO_FACTOR.keys.toList()

    fun androidAutoSize(c: Context): String = p(c).getString("aa_size", null)?.takeIf { it in ANDROID_AUTO_FACTOR } ?: SIZE_MEDIUM
    fun setAndroidAutoSize(c: Context, v: String) { p(c).edit().putString("aa_size", v).apply() }
    fun androidAutoSizeFactor(size: String): Float = ANDROID_AUTO_FACTOR.getValue(size)

    /** The sizes that draw differently on a screen where each size gets [density]; the cap can make the larger ones equal. */
    fun differentSizes(density: (Float) -> Int): List<String> =
        SIZES.filterIndexed { i, size -> i == 0 || density(androidAutoSizeFactor(size)) != density(androidAutoSizeFactor(SIZES[i - 1])) }

    fun dayNight(c: Context): String = when (AirPlayPersistence.loadCarPlayNightMode(c)) {
        CarPlayNightMode.DAY -> DAY_NIGHT_DAY
        CarPlayNightMode.NIGHT -> DAY_NIGHT_NIGHT
        CarPlayNightMode.SCHEDULE -> DAY_NIGHT_SCHEDULE
        else -> DAY_NIGHT_AUTO
    }
    fun setDayNight(c: Context, v: String) = AirPlayPersistence.saveCarPlayNightMode(c, when (v) {
        DAY_NIGHT_DAY -> CarPlayNightMode.DAY
        DAY_NIGHT_NIGHT -> CarPlayNightMode.NIGHT
        DAY_NIGHT_SCHEDULE -> CarPlayNightMode.SCHEDULE
        else -> CarPlayNightMode.SYSTEM
    })
    fun nightStartMinute(c: Context): Int = AirPlayPersistence.loadCarPlayNightSchedule(c).startMinute
    fun nightEndMinute(c: Context): Int = AirPlayPersistence.loadCarPlayNightSchedule(c).endMinute
    fun setNightSchedule(c: Context, startMinute: Int, endMinute: Int) =
        AirPlayPersistence.saveCarPlayNightSchedule(c, CarPlayNightSchedule(startMinute, endMinute))

    fun soundThroughCarBluetooth(c: Context): Boolean = AirPlayPersistence.loadCarBluetoothAudio(c)
    fun setSoundThroughCarBluetooth(c: Context, v: Boolean) = AirPlayPersistence.saveCarBluetoothAudio(c, v)

    fun audioDelay(c: Context): String = p(c).getString("audio_delay", DELAY_NORMAL) ?: DELAY_NORMAL
    fun setAudioDelay(c: Context, v: String) { p(c).edit().putString("audio_delay", v).apply() }

    fun mediaLevelDb(c: Context): Int = AudioLevels.dbForVolumePercent(AirPlayPersistence.loadMediaVolumePercent(c))
    fun setMediaLevelDb(c: Context, v: Int) = AirPlayPersistence.saveMediaVolumePercent(c, AudioLevels.volumePercent(v))

    /** Siri goes with the directions, as in modern CarLink. */
    fun navigationLevelDb(c: Context): Int = AudioLevels.dbForVolumePercent(AirPlayPersistence.loadNavigationVolumePercent(c))
    fun setNavigationLevelDb(c: Context, v: Int) {
        AirPlayPersistence.saveNavigationVolumePercent(c, AudioLevels.volumePercent(v))
        AirPlayPersistence.saveSiriVolumePercent(c, AudioLevels.volumePercent(v))
    }

    fun callLevelDb(c: Context): Int = AudioLevels.dbForVolumePercent(AirPlayPersistence.loadCallVolumePercent(c))
    fun setCallLevelDb(c: Context, v: Int) = AirPlayPersistence.saveCallVolumePercent(c, AudioLevels.volumePercent(v))

    fun callAudioAsMedia(c: Context): Boolean = AirPlayPersistence.loadTelephonyDownlinkViaMusic(c)
    fun setCallAudioAsMedia(c: Context, v: Boolean) = AirPlayPersistence.saveTelephonyDownlinkViaMusic(c, v)

    fun advancedDiagnostics(c: Context): Boolean = p(c).getBoolean("advanced_diagnostics", false)
    fun setAdvancedDiagnostics(c: Context, on: Boolean) = p(c).edit().putBoolean("advanced_diagnostics", on).apply()

    fun micGainDb(c: Context): Int = p(c).getInt("mic_gain_db", 0).takeIf { it in AudioLevels.MIC_DB } ?: 0
    fun setMicGainDb(c: Context, v: Int) { p(c).edit().putInt("mic_gain_db", v).apply() }

    /** Kept here, not in the engine: the engine's switch is only on with the location permission. */
    fun sendCarLocation(c: Context): Boolean = p(c).getBoolean("send_location", true)
    fun setSendCarLocation(c: Context, v: Boolean) { p(c).edit().putBoolean("send_location", v).apply() }

    fun rightHandDrive(c: Context): Boolean = AirPlayPersistence.loadRightHandDrive(c)
    fun setRightHandDrive(c: Context, v: Boolean) = AirPlayPersistence.saveRightHandDrive(c, v)

    fun androidAutoBack(c: Context): Boolean = p(c).getBoolean("aa_back", true)
    fun setAndroidAutoBack(c: Context, v: Boolean) { p(c).edit().putBoolean("aa_back", v).apply() }

    fun floatingButton(c: Context): Boolean = p(c).getBoolean("floating_button", true)
    fun setFloatingButton(c: Context, v: Boolean) { p(c).edit().putBoolean("floating_button", v).apply() }

    /** Where the floating button rests, as parts of the free width and height: away from CarPlay's dock at first. */
    fun floatingPosition(c: Context): Pair<Float, Float> =
        p(c).getFloat("floating_x", if (rightHandDrive(c)) 0f else 1f) to p(c).getFloat("floating_y", 0.35f)
    fun setFloatingPosition(c: Context, x: Float, y: Float) {
        p(c).edit().putFloat("floating_x", x).putFloat("floating_y", y).apply()
    }

    /** The panel's screen dimming, for this run only: a dark screen must not outlive a restart. */
    var dimLevel = 0

    /** On by default before Android 5: those head units are the slowest, with the weakest panels. */
    fun liteRendering(c: Context): Boolean =
        p(c).getBoolean("lite_rendering", android.os.Build.VERSION.SDK_INT < 21)
    fun setLiteRendering(c: Context, v: Boolean) { p(c).edit().putBoolean("lite_rendering", v).apply() }
}

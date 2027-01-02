package com.carlink.legacy.ui

import android.content.Context
import com.carlink.legacy.connection.AudioLevels
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.airplay.AirPlayDisplaySettings
import com.shilapi.xcertplay.AppThemeMode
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
    const val SIZE_CUSTOM = "custom"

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
        seedEngineOnce(c)
        migrateProjectionSizes(c)
    }

    private fun seedEngineOnce(c: Context) {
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
        if (!stored.contains("oem_label")) AirPlayPersistence.saveOemLabel(c, "CarLink")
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
        // Every Android phone that connects is kept, not only the last one, so Home can list them all.
        if (name != null || address != null) rememberAndroidPhone(c, address, name)
        // Clearing the last Android phone (Settings' forget) forgets it from the list too.
        else {
            androidPhones(c).firstOrNull { it.address == androidPhoneAddress(c) && it.name == androidPhoneName(c) }
                ?.let { forgetAndroidPhone(c, it) }
            // The next remembered phone, if any, is now the last one used.
            if (androidPhones(c).isNotEmpty()) return
        }
        p(c).edit().putString("aa_phone_address", address).putString("aa_phone_name", name).apply()
    }

    /**
     * The first-time setup was finished or skipped. An app updated with phones already saved is set up; null
     * until this has been settled once.
     */
    fun setupDone(c: Context): Boolean? = if (p(c).contains("setup_done")) p(c).getBoolean("setup_done", false) else null
    fun setSetupDone(c: Context, v: Boolean) { p(c).edit().putBoolean("setup_done", v).apply() }

    fun iphonesChecked(c: Context): Boolean = p(c).getBoolean("iphones_checked", false)
    fun setIphonesChecked(c: Context) { p(c).edit().putBoolean("iphones_checked", true).apply() }

    /** An Android phone Home remembers: its Bluetooth address when known, and its name. */
    data class AndroidPhone(val address: String?, val name: String?)

    private const val SEP = "\n"
    private const val TAB = "\t"

    private fun androidKey(phone: AndroidPhone) = phone.address?.uppercase(java.util.Locale.ROOT) ?: "name:" + phone.name.orEmpty()

    /**
     * The Android phones that connected here, the one used last first. Before this list existed only the
     * last phone was kept (aa_phone_address, aa_phone_name); it becomes the list's first entry.
     */
    fun androidPhones(c: Context): List<AndroidPhone> {
        val saved = p(c).getString("aa_phones", null)
        if (saved != null) return saved.split(SEP).filter { it.isNotBlank() }.map { line ->
            val f = line.split(TAB)
            AndroidPhone(f[0].ifEmpty { null }, f.getOrNull(1)?.ifEmpty { null })
        }
        val last = AndroidPhone(androidPhoneAddress(c), androidPhoneName(c))
        return if (last.address == null && last.name == null) emptyList() else listOf(last)
    }

    private fun saveAndroidPhones(c: Context, phones: List<AndroidPhone>) {
        val text = phones.joinToString(SEP) { it.address.orEmpty() + TAB + it.name.orEmpty().replace(Regex("\\s+"), " ") }
        p(c).edit().putString("aa_phones", text).apply()
    }

    /** Adds [address]/[name], or moves it to the front when it is already remembered. */
    fun rememberAndroidPhone(c: Context, address: String?, name: String?) {
        if (address == null && name.isNullOrBlank()) return
        val phones = androidPhones(c)
        val known = phones.firstOrNull { sameAndroidPhone(it, AndroidPhone(address, name)) }
            ?: phones.firstOrNull { it.address == null && address != null && it.name != null && it.name == name }
        val phone = AndroidPhone(address ?: known?.address, name?.takeIf { it.isNotBlank() } ?: known?.name)
        // A phone remembered by name only (from the cable) and later by address is the same phone.
        val rest = phones.filterNot { sameAndroidPhone(it, phone) || (it.address == null && it.name != null && it.name == phone.name) }
        saveAndroidPhones(c, listOf(phone) + rest)
    }

    private fun sameAndroidPhone(a: AndroidPhone, b: AndroidPhone) = androidKey(a) == androidKey(b)

    /** Forgets one Android phone. When it was the last one used, the next one takes its place. */
    fun forgetAndroidPhone(c: Context, phone: AndroidPhone) {
        val before = androidPhones(c)
        val rest = before.filterNot { sameAndroidPhone(it, phone) }
        saveAndroidPhones(c, rest)
        val last = AndroidPhone(androidPhoneAddress(c), androidPhoneName(c))
        if (sameAndroidPhone(last, phone) || (last.address == null && last.name != null && last.name == phone.name)) {
            val next = rest.firstOrNull()
            p(c).edit().putString("aa_phone_address", next?.address).putString("aa_phone_name", next?.name).apply()
        }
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
        val custom = p(c).getInt("carplay_custom_percent", 0)
        if (custom > 0 && AirPlayDisplaySettings.sanitizeWidthPhysicalMm(widthForPercent(custom)) == width) return SIZE_CUSTOM
        return WIDTH_MM.minByOrNull { kotlin.math.abs(it.value - width) }?.key ?: SIZE_MEDIUM
    }
    fun setInterfaceSize(c: Context, v: String) {
        p(c).edit().remove("carplay_custom_percent").apply()
        AirPlayPersistence.saveWidthPhysicalMm(c, WIDTH_MM[v] ?: WIDTH_MM.getValue(SIZE_MEDIUM))
    }

    /** A Custom size is a percent for both engines, 100 being Small, as in modern CarLink: CarPlay draws larger as the width it is told shrinks. */
    private fun widthForPercent(percent: Int) = Math.round(WIDTH_MM.getValue(SIZE_SMALL) * 100f / percent)
    private fun percentForWidth(mm: Int) = Math.round(WIDTH_MM.getValue(SIZE_SMALL) * 100f / mm)
    val CARPLAY_PERCENT = percentForWidth(AirPlayDisplaySettings.MAX_WIDTH_PHYSICAL_MM)..percentForWidth(AirPlayDisplaySettings.MIN_WIDTH_PHYSICAL_MM)
    val ANDROID_AUTO_PERCENT = 50..300

    /** The size in use as a percent, a named one too: where the Custom page starts. */
    fun interfacePercent(c: Context): Int =
        if (interfaceSize(c) == SIZE_CUSTOM) p(c).getInt("carplay_custom_percent", 100) else percentForWidth(AirPlayPersistence.loadWidthPhysicalMm(c))
    fun setInterfacePercent(c: Context, percent: Int) {
        val v = percent.coerceIn(CARPLAY_PERCENT)
        p(c).edit().putInt("carplay_custom_percent", v).apply()
        AirPlayPersistence.saveWidthPhysicalMm(c, widthForPercent(v))
    }

    /** Android Auto's own size, against Medium, by modern CarLink's steps (100, 135, 165 and 200 %). */
    private val ANDROID_AUTO_STEPS = linkedMapOf(SIZE_SMALL to 100, SIZE_MEDIUM to 135, SIZE_LARGE to 165, SIZE_EXTRA_LARGE to 200)
    val SIZES: List<String> = ANDROID_AUTO_STEPS.keys.toList()

    fun androidAutoSize(c: Context): String = p(c).getString("aa_size", null)?.takeIf { it in ANDROID_AUTO_STEPS || it == SIZE_CUSTOM } ?: SIZE_MEDIUM
    fun setAndroidAutoSize(c: Context, v: String) { p(c).edit().putString("aa_size", v).apply() }
    /**
     * Once, when Display got one size for both engines: keeps exactly what each engine had saved.
     * The two may differ (they were separate rows); the next choice in that row sets both.
     */
    fun migrateProjectionSizes(c: Context) {
        val own = p(c)
        if (own.getBoolean("projection_sizes_unified", false)) return
        if (!engine(c).contains("display_width_physical_mm")) {
            val old = own.getString("ui_size", null)?.takeIf { it in WIDTH_MM } ?: SIZE_MEDIUM
            setInterfaceSize(c, old)
        }
        val edit = own.edit()
        if (!own.contains("aa_size")) edit.putString("aa_size", SIZE_MEDIUM)
        edit.putBoolean("projection_sizes_unified", true).apply()
    }

    /** The Display row's choice, written where each engine reads its next session's size. */
    fun setProjectionSize(c: Context, size: String) {
        if (size !in WIDTH_MM) return
        setInterfaceSize(c, size)
        setAndroidAutoSize(c, size)
    }

    fun androidAutoSizeFactor(size: String): Float = ANDROID_AUTO_STEPS.getValue(size) / 135f

    fun androidAutoPercent(c: Context): Int = ANDROID_AUTO_STEPS[androidAutoSize(c)] ?: p(c).getInt("aa_custom_percent", 100).coerceIn(ANDROID_AUTO_PERCENT)
    fun setAndroidAutoPercent(c: Context, percent: Int) {
        p(c).edit().putString("aa_size", SIZE_CUSTOM).putInt("aa_custom_percent", percent.coerceIn(ANDROID_AUTO_PERCENT)).apply()
    }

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

    /** CarPlay's Same Wi-Fi over this screen's Ethernet cable, although its Wi-Fi is on too. */
    fun sameWifiWired(c: Context): Boolean = p(c).getBoolean("same_wifi_wired", false)
    fun setSameWifiWired(c: Context, v: Boolean) { p(c).edit().putBoolean("same_wifi_wired", v).apply() }

    /** Press play when the phone is back and was playing as it left ([com.carlink.legacy.connection.ResumeMusic]). */
    fun resumeMusic(c: Context): Boolean = p(c).getBoolean("resume_music", false)
    fun setResumeMusic(c: Context, v: Boolean) { p(c).edit().putBoolean("resume_music", v).apply() }

    /** Android Auto: press play when the music stays paused after the phone's assistant. */
    fun resumeAfterAssistant(c: Context): Boolean = p(c).getBoolean("resume_after_assistant", false)
    fun setResumeAfterAssistant(c: Context, v: Boolean) { p(c).edit().putBoolean("resume_after_assistant", v).apply() }

    /** The iPhone asks the car to lower its music while a prompt speaks; off keeps it at full volume, in a running session too. */
    fun duckMusicForDirections(c: Context): Boolean = AirPlayPersistence.loadDuckVolumePercent(c) < 100
    fun setDuckMusicForDirections(c: Context, v: Boolean) {
        AirPlayPersistence.saveDuckVolumePercent(c, if (v) AirPlayPersistence.DEFAULT_DUCK_VOLUME_PERCENT else 100)
        com.shilapi.xcertplay.media.AndroidMediaSink.updateActiveDuckVolume(AirPlayPersistence.loadDuckVolumePercent(c))
    }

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
        p(c).getBoolean("lite_rendering", automaticLiteRendering(c))

    /** What Automatic picks, which was Lite's default before the choice was saved. */
    private fun automaticLiteRendering(c: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 21 || com.carlink.legacy.connection.LiteMode.inEffect(c)

    const val RENDERING_AUTO = "auto"
    const val RENDERING_FULL = "full"
    const val RENDERING_LITE = "lite"

    /**
     * Settings > General > Visual effects, as in the main edition: Automatic, Full or Lite.
     * A choice saved before Automatic existed stays as it was saved; nothing saved means Automatic,
     * which draws exactly what the old default drew.
     */
    fun renderingChoice(c: Context): String = when {
        !p(c).contains("lite_rendering") -> RENDERING_AUTO
        p(c).getBoolean("lite_rendering", false) -> RENDERING_LITE
        else -> RENDERING_FULL
    }

    fun setRenderingChoice(c: Context, v: String) {
        if (v == RENDERING_AUTO) p(c).edit().remove("lite_rendering").apply()
        else setLiteRendering(c, v == RENDERING_LITE)
    }
    fun setLiteRendering(c: Context, v: Boolean) { p(c).edit().putBoolean("lite_rendering", v).apply() }

    const val BRAND_CHANGAN = "changan"
    const val BRAND_OTHER = "other"

    const val LITE_AUTO = "auto"
    const val LITE_OFF = "off"
    const val LITE_ON = "on"

    private val BRANDS = listOf(BRAND_CHANGAN, BRAND_OTHER)
    /** 19008 and earlier had an entry of its own for one Changan model; it is plain Changan now. */
    private const val BRAND_OLD_CHANGAN = "changan_cs75"
    /** Backups of earlier versions could name BYD; Lite has no BYD support, so it reads as the default. */
    private const val BRAND_OLD_BYD = "byd"

    fun carBrand(c: Context): String = p(c).getString("car_brand", null)?.takeIf { it in BRANDS } ?: BRAND_CHANGAN
    fun setCarBrand(c: Context, v: String) { p(c).edit().putString("car_brand", v).apply() }

    fun liteMode(c: Context): String = p(c).getString("lite_mode", LITE_OFF) ?: LITE_OFF
    /** Choosing any mode starts Automatic afresh, as in modern CarLink. */
    fun setLiteMode(c: Context, v: String) { p(c).edit().putString("lite_mode", v).remove("lite_engaged").apply() }

    /** Lite mode's Automatic saw a decoder fall behind, so the next connections are lite. */
    fun liteEngaged(c: Context): Boolean = p(c).getBoolean("lite_engaged", false)
    fun setLiteEngaged(c: Context) { p(c).edit().putBoolean("lite_engaged", true).apply() }

    /** The main edition's CarLink sizes: Small 90 %, Default 100 %, Large 115 %, Extra large 130 %. */
    val INTERFACE_SCALES = listOf(90, 100, 115, 130)
    /** Lite used to offer Small as 85 %; it reads as the main edition's 90 % now. */
    private const val OLD_SMALL_SCALE = 85
    fun interfaceScale(c: Context): Int {
        val saved = p(c).getInt("interface_scale", 100)
        if (saved == OLD_SMALL_SCALE) return 90
        return saved.takeIf { it in INTERFACE_SCALES } ?: 100
    }
    fun setInterfaceScale(c: Context, v: Int) { p(c).edit().putInt("interface_scale", v).apply() }

    fun labUnlocked(c: Context): Boolean = p(c).getBoolean("lab_unlocked", false)
    fun setLabUnlocked(c: Context, v: Boolean) { p(c).edit().putBoolean("lab_unlocked", v).apply() }

    // Defaults to full screen, as the main edition does: the app's own screens hide the status and
    // navigation bars from the first launch, until the driver turns it off.
    fun hideAppStatusBar(c: Context): Boolean = p(c).getBoolean("hide_app_status_bar", true)
    fun setHideAppStatusBar(c: Context, v: Boolean) { p(c).edit().putBoolean("hide_app_status_bar", v).apply() }

    // On a wheel whose OK/centre key the car reports as play/pause, turn this on so the key is left to
    // the car and chooses on the car's own screen instead of pausing the projection. Until the driver
    // chooses, it is on for Changan, whose wheels have no play/pause button, and off for other cars.
    fun wheelCarKeepsPlayPause(c: Context): Boolean {
        val prefs = p(c)
        return if (prefs.contains("wheel_car_keeps_play_pause")) prefs.getBoolean("wheel_car_keeps_play_pause", false)
        else carBrand(c) == BRAND_CHANGAN
    }
    fun setWheelCarKeepsPlayPause(c: Context, v: Boolean) { p(c).edit().putBoolean("wheel_car_keeps_play_pause", v).apply() }

    // The in-app updater checks for a new Lite release a little after launch. Default on.
    fun updateAutoCheck(c: Context): Boolean = p(c).getBoolean("update_auto_check", true)
    fun setUpdateAutoCheck(c: Context, v: Boolean) { p(c).edit().putBoolean("update_auto_check", v).apply() }

    // The in-app updater offers pre-release ("test") Lite builds too. Default off: only stable releases.
    fun updateIncludeTests(c: Context): Boolean = p(c).getBoolean("update_include_tests", false)
    fun setUpdateIncludeTests(c: Context, v: Boolean) { p(c).edit().putBoolean("update_include_tests", v).apply() }

    const val HIDE_BAR_OFF = "off"
    const val HIDE_BAR_ALL = "all"
    const val HIDE_BAR_SELECTED = "selected"

    /** When the status bar a Changan's own system floats over the apps is hidden ([com.carlink.legacy.car.CarStatusBar]). */
    fun hideBarMode(c: Context): String = p(c).getString("hide_bar_mode", HIDE_BAR_OFF) ?: HIDE_BAR_OFF
    fun setHideBarMode(c: Context, v: String) { p(c).edit().putString("hide_bar_mode", v).apply() }
    fun hideBarApps(c: Context): Set<String> = p(c).getStringSet("hide_bar_apps", null)?.toSet().orEmpty()
    fun setHideBarApps(c: Context, v: Set<String>) { p(c).edit().putStringSet("hide_bar_apps", v).apply() }

    const val SIDE_LEFT = "left"
    const val SIDE_RIGHT = "right"
    const val SIDE_BOTH = "both"
    val NAVIGATION_BAR_KEYS = setOf("nav_bar", "nav_bar_side", "nav_bar_hide_projection")

    /** The swipe-in navigation bar ([com.carlink.legacy.car.EdgeNavigationBar]). */
    fun navigationBarPreferences(c: Context) = p(c)
    fun navigationBar(c: Context): Boolean = p(c).getBoolean("nav_bar", false)
    fun setNavigationBar(c: Context, v: Boolean) { p(c).edit().putBoolean("nav_bar", v).apply() }
    fun navigationBarSide(c: Context): String = p(c).getString("nav_bar_side", SIDE_BOTH) ?: SIDE_BOTH
    fun setNavigationBarSide(c: Context, v: String) { p(c).edit().putString("nav_bar_side", v).apply() }
    fun navigationBarHiddenInProjection(c: Context): Boolean = p(c).getBoolean("nav_bar_hide_projection", false)
    fun setNavigationBarHiddenInProjection(c: Context, v: Boolean) { p(c).edit().putBoolean("nav_bar_hide_projection", v).apply() }

    fun autoKitFloating(c: Context): Boolean = p(c).getBoolean("autokit_floating", true)
    fun setAutoKitFloating(c: Context, v: Boolean) { p(c).edit().putBoolean("autokit_floating", v).apply() }

    fun aiBoxFloating(c: Context): Boolean = p(c).getBoolean("aibox_floating", true)
    fun setAiBoxFloating(c: Context, v: Boolean) { p(c).edit().putBoolean("aibox_floating", v).apply() }

    fun aiBoxAaSize(c: Context): Int = p(c).getInt("aibox_aa_size", 0)
    fun setAiBoxAaSize(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_size", v).apply() }

    fun aiBoxAaResolution(c: Context): Int = p(c).getInt("aibox_aa_res", 0)
    fun setAiBoxAaResolution(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_res", v).apply() }

    /** An AI Box level that follows the direct phone's own setting. */
    const val AI_BOX_AS_DIRECT = Int.MIN_VALUE

    fun aiBoxAaMediaDb(c: Context): Int = p(c).getInt("aibox_aa_media_db", AI_BOX_AS_DIRECT)
    fun setAiBoxAaMediaDb(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_media_db", v).apply() }

    fun aiBoxAaNavDb(c: Context): Int = p(c).getInt("aibox_aa_nav_db", AI_BOX_AS_DIRECT)
    fun setAiBoxAaNavDb(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_nav_db", v).apply() }

    fun aiBoxAaMicDb(c: Context): Int = p(c).getInt("aibox_aa_mic_db", AI_BOX_AS_DIRECT)
    fun setAiBoxAaMicDb(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_mic_db", v).apply() }

    /** Custom Android Auto size percent mode for AI Box sessions. */
    const val AI_BOX_SIZE_CUSTOM = -1

    fun aiBoxAaCustomPercent(c: Context): Int =
        p(c).getInt("aibox_aa_custom_percent", 100).coerceIn(ANDROID_AUTO_PERCENT)
    fun setAiBoxAaCustomPercent(c: Context, v: Int) {
        p(c).edit().putInt("aibox_aa_custom_percent", v.coerceIn(ANDROID_AUTO_PERCENT)).apply()
    }

    fun aiBoxAaMicSource(c: Context): Int = p(c).getInt("aibox_aa_mic_source", AI_BOX_AS_DIRECT)
    fun setAiBoxAaMicSource(c: Context, v: Int) { p(c).edit().putInt("aibox_aa_mic_source", v).apply() }

    fun aiBoxAaMicAec(c: Context): Boolean = p(c).getBoolean("aibox_aa_mic_aec", false)
    fun setAiBoxAaMicAec(c: Context, v: Boolean) { p(c).edit().putBoolean("aibox_aa_mic_aec", v).apply() }

    fun aiBoxAaMicNs(c: Context): Boolean = p(c).getBoolean("aibox_aa_mic_ns", false)
    fun setAiBoxAaMicNs(c: Context, v: Boolean) { p(c).edit().putBoolean("aibox_aa_mic_ns", v).apply() }

    fun aiBoxAaMicAgc(c: Context): Boolean = p(c).getBoolean("aibox_aa_mic_agc", false)
    fun setAiBoxAaMicAgc(c: Context, v: Boolean) { p(c).edit().putBoolean("aibox_aa_mic_agc", v).apply() }

    fun saveDirectAaMicBackupIfNeeded(c: Context, s: com.andrerinas.openheadunit.utils.Settings) {
        val prefs = p(c)
        if (prefs.getBoolean("aibox_mic_applied", false)) return
        prefs.edit()
            .putInt("direct_aa_mic_source", s.micInputSource)
            .putBoolean("direct_aa_mic_aec", s.micEchoCanceler)
            .putBoolean("direct_aa_mic_ns", s.micNoiseSuppressor)
            .putBoolean("direct_aa_mic_agc", s.micAutoGainControl)
            .putBoolean("aibox_mic_applied", true)
            .apply()
    }

    fun restoreDirectAaMicIfNeeded(c: Context, s: com.andrerinas.openheadunit.utils.Settings) {
        val prefs = p(c)
        if (!prefs.getBoolean("aibox_mic_applied", false)) return
        s.micInputSource = prefs.getInt("direct_aa_mic_source", 0)
        s.micEchoCanceler = prefs.getBoolean("direct_aa_mic_aec", false)
        s.micNoiseSuppressor = prefs.getBoolean("direct_aa_mic_ns", false)
        s.micAutoGainControl = prefs.getBoolean("direct_aa_mic_agc", false)
        prefs.edit().putBoolean("aibox_mic_applied", false).apply()
    }

    /** Exports CarLink legacy settings as JSON without Wi-Fi passwords or device identifiers. */
    fun exportBackupJson(c: Context): String {
        val obj = org.json.JSONObject()
        obj.put("schema", 1)
        obj.put("car_brand", carBrand(c))
        obj.put("hide_bar_mode", hideBarMode(c))
        obj.put("nav_bar", navigationBar(c))
        obj.put("nav_bar_side", navigationBarSide(c))
        obj.put("nav_bar_hide_projection", navigationBarHiddenInProjection(c))
        obj.put("method", connectionMethod(c))
        obj.put("auto_bt", autoConnectBluetooth(c))
        obj.put("auto_usb", autoConnectUsb(c))
        obj.put("start_boot", startOnBoot(c))
        obj.put("picture", picture(c))
        obj.put("lite_mode", liteMode(c))
        if (interfaceSize(c) == SIZE_CUSTOM) obj.put("interface_percent", interfacePercent(c)) else obj.put("interface_size", interfaceSize(c))
        if (androidAutoSize(c) == SIZE_CUSTOM) obj.put("aa_percent", androidAutoPercent(c)) else obj.put("aa_size", androidAutoSize(c))
        obj.put("day_night", dayNight(c))
        obj.put("audio_delay", audioDelay(c))
        obj.put("same_wifi_wired", sameWifiWired(c))
        obj.put("resume_music", resumeMusic(c))
        obj.put("resume_after_assistant", resumeAfterAssistant(c))
        obj.put("duck_directions", duckMusicForDirections(c))
        obj.put("media_db", mediaLevelDb(c))
        obj.put("nav_db", navigationLevelDb(c))
        obj.put("call_db", callLevelDb(c))
        obj.put("mic_db", micGainDb(c))
        obj.put("location", sendCarLocation(c))
        obj.put("rhd", rightHandDrive(c))
        obj.put("aa_back", androidAutoBack(c))
        obj.put("theme", AirPlayPersistence.loadAppThemeMode(c).name)
        obj.put("interface_scale", interfaceScale(c))
        obj.put("lite_rendering", liteRendering(c))
        // Automatic is the absence of a saved choice, which the boolean above cannot say.
        obj.put("rendering_choice", renderingChoice(c))
        obj.put("floating_switcher", floatingButton(c))
        obj.put("hide_app_status_bar", hideAppStatusBar(c))
        return obj.toString(2)
    }

    /** The changes a backup holds, each checked first; null when it is no backup or a value was altered. */
    fun parseBackup(json: String): List<(Context) -> Unit>? = runCatching {
        val obj = org.json.JSONObject(json)
        require(obj.optInt("schema", 0) == 1)
        val changes = ArrayList<(Context) -> Unit>()
        fun text(key: String, allowed: Collection<String>, set: (Context, String) -> Unit) {
            if (!obj.has(key)) return
            val value = obj.getString(key)
            require(value in allowed) { key }
            changes += { c -> set(c, value) }
        }
        fun number(key: String, allowed: Collection<Int>, set: (Context, Int) -> Unit) {
            if (!obj.has(key)) return
            val value = obj.getInt(key)
            require(value in allowed) { key }
            changes += { c -> set(c, value) }
        }
        fun switch(key: String, set: (Context, Boolean) -> Unit) {
            if (!obj.has(key)) return
            val value = obj.getBoolean(key)
            changes += { c -> set(c, value) }
        }
        text("car_brand", BRANDS + BRAND_OLD_CHANGAN + BRAND_OLD_BYD) { c, v ->
            setCarBrand(c, if (v == BRAND_OLD_BYD) BRAND_CHANGAN else v)
        }
        text("hide_bar_mode", listOf(HIDE_BAR_OFF, HIDE_BAR_ALL, HIDE_BAR_SELECTED), ::setHideBarMode)
        switch("nav_bar", ::setNavigationBar)
        text("nav_bar_side", listOf(SIDE_LEFT, SIDE_RIGHT, SIDE_BOTH), ::setNavigationBarSide)
        switch("nav_bar_hide_projection", ::setNavigationBarHiddenInProjection)
        text("method", listOf(METHOD_AUTOMATIC, METHOD_WIFI_DIRECT, METHOD_CAR_HOTSPOT, METHOD_SAME_WIFI), ::setConnectionMethod)
        switch("auto_bt", ::setAutoConnectBluetooth)
        switch("auto_usb", ::setAutoConnectUsb)
        switch("start_boot", ::setStartOnBoot)
        text("picture", listOf(PICTURE_AUTO, PICTURE_BEST, PICTURE_BALANCED, PICTURE_LIGHT), ::setPicture)
        text("lite_mode", listOf(LITE_AUTO, LITE_OFF, LITE_ON), ::setLiteMode)
        text("interface_size", WIDTH_MM.keys, ::setInterfaceSize)
        number("interface_percent", CARPLAY_PERCENT.toList(), ::setInterfacePercent)
        text("aa_size", SIZES, ::setAndroidAutoSize)
        number("aa_percent", ANDROID_AUTO_PERCENT.toList(), ::setAndroidAutoPercent)
        text("day_night", listOf(DAY_NIGHT_AUTO, DAY_NIGHT_DAY, DAY_NIGHT_NIGHT, DAY_NIGHT_SCHEDULE), ::setDayNight)
        text("audio_delay", listOf(DELAY_LOW, DELAY_NORMAL, DELAY_HIGH), ::setAudioDelay)
        switch("same_wifi_wired", ::setSameWifiWired)
        switch("resume_music", ::setResumeMusic)
        switch("resume_after_assistant", ::setResumeAfterAssistant)
        switch("duck_directions", ::setDuckMusicForDirections)
        number("media_db", AudioLevels.PLAYBACK_DB, ::setMediaLevelDb)
        number("nav_db", AudioLevels.PLAYBACK_DB, ::setNavigationLevelDb)
        number("call_db", AudioLevels.PLAYBACK_DB, ::setCallLevelDb)
        number("mic_db", AudioLevels.MIC_DB, ::setMicGainDb)
        switch("location", ::setSendCarLocation)
        switch("rhd", ::setRightHandDrive)
        switch("aa_back", ::setAndroidAutoBack)
        text("theme", AppThemeMode.values().map { it.name }) { c, v -> AirPlayPersistence.saveAppThemeMode(c, AppThemeMode.valueOf(v)) }
        number("interface_scale", INTERFACE_SCALES + OLD_SMALL_SCALE) { c, v ->
            setInterfaceScale(c, if (v == OLD_SMALL_SCALE) 90 else v)
        }
        switch("lite_rendering", ::setLiteRendering)
        // Backups from before this key hold only the boolean, which stays an explicit Full or Lite.
        text("rendering_choice", listOf(RENDERING_AUTO, RENDERING_FULL, RENDERING_LITE), ::setRenderingChoice)
        switch("floating_switcher", ::setFloatingButton)
        switch("hide_app_status_bar", ::setHideAppStatusBar)
        changes.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Restores settings exported by [exportBackupJson]; false, with nothing changed, when it cannot be read. */
    fun importBackupJson(c: Context, json: String): Boolean {
        val changes = parseBackup(json) ?: return false
        changes.forEach { it(c) }
        return true
    }
}

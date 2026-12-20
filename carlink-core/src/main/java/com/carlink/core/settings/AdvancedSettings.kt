package com.carlink.core.settings

import android.content.Context
import android.os.Bundle
import androidx.annotation.StringRes
import com.andrerinas.openheadunit.connection.QuickReconnectPolicy
import com.carlink.core.R
import com.carlink.core.core.Engine
import com.carlink.core.engine.AndroidAutoSettings
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayDock
import com.shilapi.xcertplay.UsbChargingCurrent

/** Where an Advanced or Lab setting appears (the same categories as the Essentials). */
/** CarLink 10173: [BOXES] holds the AutoKit and AI Box settings, on its own tab (owner's request). */
enum class SettingsCategory { CONNECTION, DISPLAY, SOUND, NAVIGATION, CAR, GENERAL, CHANGAN_CS75, ADDED_FEATURES, BOXES }

/** Advanced: shown with "Show advanced". Lab: experimental or debug, unlocked from About. */
enum class Tier { ADVANCED, LAB }

/** When a change takes effect, shown on the row so nothing surprises the driver. */
enum class Applies { NOW, NEXT_CONNECTION }

/** Which unified Essential an Advanced value overrides; editing it marks that Essential CUSTOM. */
enum class Overrides { PICTURE, INTERFACE_SIZE }

data class SettingOption(val value: String, @StringRes val label: Int, val formatNumber: Int? = null)

sealed class Control {
    class Toggle(val read: (EngineAccess) -> Boolean, val write: (EngineAccess, Boolean) -> Unit) : Control()
    class Choice(
        val options: List<SettingOption>,
        val read: (EngineAccess) -> String,
        val write: (EngineAccess, String) -> Unit,
    ) : Control()
}

/** One engine-specific setting, edited natively in CarLink (design/REBUILD_PLAN.md "Advanced"). */
data class AdvancedSetting(
    val id: String,
    val engine: Engine,
    val category: SettingsCategory,
    val tier: Tier,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val applies: Applies,
    val control: Control,
    val overrides: Overrides? = null,
)

/**
 * Reads and writes engine values. CarPlay settings belong to the main process, so they go
 * through DiPlay's own typed persistence. Android Auto settings belong to ":aa": they are read
 * once into [androidAuto] (call [loadAndroidAuto] off the main thread) and written through the
 * settings bridge.
 */
class EngineAccess(val context: Context) {
    @Volatile var androidAuto: Bundle = Bundle()
        private set

    fun loadAndroidAuto() {
        androidAuto = AndroidAutoSettings.read(context)
    }

    fun aaInt(key: String, default: Int): Int = if (androidAuto.containsKey(key)) androidAuto.getInt(key, default) else default
    fun aaBool(key: String, default: Boolean): Boolean =
        if (androidAuto.containsKey(key)) androidAuto.getBoolean(key, default) else default
    fun aaString(key: String, default: String): String = androidAuto.getString(key) ?: default

    fun putAa(key: String, value: Any) {
        val bundle = Bundle()
        when (value) {
            is Int -> bundle.putInt(key, value)
            is Boolean -> bundle.putBoolean(key, value)
            is String -> bundle.putString(key, value)
        }
        androidAuto = Bundle(androidAuto).apply { putAll(bundle) }
        AndroidAutoSettings.write(context, bundle)
    }
}

private fun options(vararg pairs: Pair<Any, Int>) = pairs.map { SettingOption(it.first.toString(), it.second) }

private fun carPlayToggle(read: (Context) -> Boolean, write: (Context, Boolean) -> Unit) =
    Control.Toggle({ read(it.context) }, { access, value -> write(access.context, value) })

private fun carPlayIntChoice(options: List<SettingOption>, read: (Context) -> Int, write: (Context, Int) -> Unit) =
    Control.Choice(options, { read(it.context).toString() }, { access, value -> write(access.context, value.toInt()) })

private fun aaToggle(key: String, default: Boolean) =
    Control.Toggle({ it.aaBool(key, default) }, { access, value -> access.putAa(key, value) })

private fun aaIntChoice(key: String, default: Int, options: List<SettingOption>) =
    Control.Choice(options, { it.aaInt(key, default).toString() }, { access, value -> access.putAa(key, value.toInt()) })

/** 10 mm steps where the presets sit (#83: the sweet spot was between Large's 150 and Medium's 180 mm), wider above. */
private val widthOptions = (listOf(0) + (120..200 step 10) + listOf(220, 250, 300, 350, 400)).map {
    when (it) {
        0 -> SettingOption("0", R.string.carlink_advanced_option_automatic)
        120 -> SettingOption(it.toString(), R.string.carlink_advanced_option_120_mm_largest)
        400 -> SettingOption(it.toString(), R.string.carlink_advanced_option_400_mm_smallest)
        else -> SettingOption(it.toString(), R.string.carlink_advanced_option_width_mm, it)
    }
}

/** Android audio stream choices DiPlay accepts (0 = by usage, otherwise a legacy stream type). */
private val audioStreams = options(0 to R.string.carlink_advanced_option_automatic, 3 to R.string.carlink_advanced_option_media, 4 to R.string.carlink_advanced_option_alarm, 5 to R.string.carlink_advanced_option_notification, 1 to R.string.carlink_advanced_option_system, 10 to R.string.carlink_advanced_option_accessibility)

/**
 * The curated engine settings (from the full inventories of both engines). Unsafe or
 * firmware-specific options (cluster geometry, ADB-only vehicle data, identity) stay out.
 */
object AdvancedSettings {
    val all: List<AdvancedSetting> = listOf(
        // ---------- CarPlay: display ----------
        AdvancedSetting("cp_scale", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_scale_title, R.string.carlink_advanced_cp_scale_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(options(50 to R.string.carlink_advanced_option_50_percent, 75 to R.string.carlink_advanced_option_75_percent, 100 to R.string.carlink_advanced_option_100_percent, 125 to R.string.carlink_advanced_option_125_percent, 150 to R.string.carlink_advanced_option_150_percent),
                AirPlayPersistence::loadDisplayScalePercent, AirPlayPersistence::saveDisplayScalePercent), Overrides.PICTURE),
        AdvancedSetting("cp_fps", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_fps_title, R.string.carlink_advanced_cp_fps_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(options(30 to R.string.carlink_advanced_option_30_fps, 60 to R.string.carlink_advanced_option_60_fps),
                AirPlayPersistence::loadFps, AirPlayPersistence::saveFps), Overrides.PICTURE),
        AdvancedSetting("cp_width", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_width_title, R.string.carlink_advanced_cp_width_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(widthOptions,
                AirPlayPersistence::loadWidthPhysicalMmSetting, AirPlayPersistence::saveWidthPhysicalMmSetting), Overrides.INTERFACE_SIZE),
        AdvancedSetting("cp_dock", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_dock_title, R.string.carlink_advanced_cp_dock_description,
            Applies.NEXT_CONNECTION, Control.Choice(
                options(CarPlayDock.AUTOMATIC.name to R.string.carlink_advanced_option_automatic, CarPlayDock.DRIVER_SIDE.name to R.string.carlink_advanced_option_driver_side, CarPlayDock.BOTTOM.name to R.string.carlink_advanced_option_bottom),
                { CarPlayDock.load(it.context).name }, { access, value -> CarPlayDock.save(access.context, CarPlayDock.valueOf(value)) })),
        AdvancedSetting("cp_hide_top", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_hide_top_title, R.string.carlink_advanced_cp_hide_top_description, Applies.NOW,
            carPlayToggle(AirPlayPersistence::loadHideTopBar, AirPlayPersistence::saveHideTopBar)),
        AdvancedSetting("cp_hide_bottom", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_hide_bottom_title, R.string.carlink_advanced_cp_hide_bottom_description, Applies.NOW,
            carPlayToggle(AirPlayPersistence::loadHideBottomBar, AirPlayPersistence::saveHideBottomBar)),
        AdvancedSetting("cp_hevc", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_hevc_title, R.string.carlink_advanced_cp_hevc_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadHevcEnabled, HevcChoice::setByUser)),
        AdvancedSetting("cp_adapt_pip", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_adapt_pip_title, R.string.carlink_advanced_cp_adapt_pip_description,
            Applies.NOW, carPlayToggle(AirPlayPersistence::loadAdaptPipResolution, AirPlayPersistence::saveAdaptPipResolution)),
        // iOS 27 black screen with sound (DiPlay #249, #975); less GPU work per frame. DiPlay reads it
        // each time its host opens. Automatic picture turns it on on slow hardware, so an edit makes Picture Custom.
        AdvancedSetting("cp_direct_output", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_cp_direct_output_title, R.string.carlink_advanced_cp_direct_output_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadDirectVideoOutput, AirPlayPersistence::saveDirectVideoOutput),
            Overrides.PICTURE),
        AdvancedSetting("cp_hevc_sw", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.LAB,
            R.string.carlink_advanced_cp_hevc_sw_title, R.string.carlink_advanced_cp_hevc_sw_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadHevcSoftwareDecoderEnabled,
                AirPlayPersistence::saveHevcSoftwareDecoderEnabled)),
        AdvancedSetting("cp_smooth", Engine.CARPLAY, SettingsCategory.DISPLAY, Tier.LAB,
            R.string.carlink_advanced_cp_smooth_title, R.string.carlink_advanced_cp_smooth_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadSmoothVideo) { c, v ->
                c.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE).edit().putBoolean("smooth_video", v).apply()
            }),

        // ---------- CarPlay: sound ----------
        AdvancedSetting("cp_media_stream", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_media_stream_title, R.string.carlink_advanced_cp_media_stream_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(audioStreams, AirPlayPersistence::loadMediaAudioChannel, AirPlayPersistence::saveMediaAudioChannel)),
        AdvancedSetting("cp_nav_stream", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_nav_stream_title, R.string.carlink_advanced_cp_nav_stream_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(audioStreams, AirPlayPersistence::loadNavigationAudioChannel,
                AirPlayPersistence::saveNavigationAudioChannel)),
        AdvancedSetting("cp_focus", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_focus_title, R.string.carlink_advanced_cp_focus_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadAudioFocusEnabled, AirPlayPersistence::saveAudioFocusEnabled)),
        AdvancedSetting("cp_yield", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_yield_title, R.string.carlink_advanced_cp_yield_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadAudioFocusAutoYield, AirPlayPersistence::saveAudioFocusAutoYield)),
        AdvancedSetting("cp_buffered_music", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_buffered_music_title, R.string.carlink_advanced_cp_buffered_music_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadMainBufferedAudio) { c, v ->
                c.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE).edit().putBoolean("main_buffered_audio", v).apply()
            }),
        // #83, DiPlay #148: on by default (CarPlaySettingsPolicy.apply); off is the way back if directions go silent.
        AdvancedSetting("cp_clear_prompts", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_clear_prompts_title, R.string.carlink_advanced_cp_clear_prompts_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadSpeechWithout8And16Khz, AirPlayPersistence::saveSpeechWithout8And16Khz)),
        AdvancedSetting("cp_echo", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_echo_title, R.string.carlink_advanced_cp_echo_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadCallEchoCancellation, AirPlayPersistence::saveCallEchoCancellation)),
        AdvancedSetting("cp_voice", Engine.CARPLAY, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_cp_voice_title, R.string.carlink_advanced_cp_voice_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadCallVoiceFilter, AirPlayPersistence::saveCallVoiceFilter)),

        // ZLink's is_cp_mic_force_8k and SpeedPlay's 8/16 kHz recorder (re-headunit-apps zlink.md, speedplay.md):
        // some stereos' microphones and echo cancellers work only at call rates. DiPlay's own opt-in, USB only.
        AdvancedSetting("cp_call_rate", Engine.CARPLAY, SettingsCategory.SOUND, Tier.LAB,
            R.string.carlink_advanced_cp_call_rate_title, R.string.carlink_advanced_cp_call_rate_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadCallAtCallRate, AirPlayPersistence::saveCallAtCallRate)),

        // ---------- CarPlay: connection, car, lab ----------
        AdvancedSetting("cp_p2p_channel", Engine.CARPLAY, SettingsCategory.CONNECTION, Tier.ADVANCED,
            R.string.carlink_advanced_cp_p2p_channel_title, R.string.carlink_advanced_cp_p2p_channel_description,
            Applies.NEXT_CONNECTION, carPlayIntChoice(options(0 to R.string.carlink_advanced_option_automatic, -5 to R.string.carlink_advanced_option_automatic_5_ghz, -2 to R.string.carlink_advanced_option_automatic_2_4_ghz,
                36 to R.string.carlink_advanced_option_channel_36, 149 to R.string.carlink_advanced_option_channel_149, 1 to R.string.carlink_advanced_option_channel_1, 6 to R.string.carlink_advanced_option_channel_6, 11 to R.string.carlink_advanced_option_channel_11),
                AirPlayPersistence::loadWifiP2pPreferredChannel, AirPlayPersistence::saveWifiP2pPreferredChannel)),
        // Upstream DiPlay #514 / CarLink #11: a weak USB port drops the iPhone ("could not queue USBMUX read").
        AdvancedSetting("cp_usb_charging", Engine.CARPLAY, SettingsCategory.CONNECTION, Tier.ADVANCED,
            R.string.carlink_advanced_cp_usb_charging_title, R.string.carlink_advanced_cp_usb_charging_description,
            Applies.NEXT_CONNECTION, Control.Choice(
                options(UsbChargingCurrent.NORMAL.key to R.string.carlink_advanced_option_normal, UsbChargingCurrent.REDUCED.key to R.string.carlink_advanced_option_reduced_1_5_a,
                    UsbChargingCurrent.LOW.key to R.string.carlink_advanced_option_low_0_5_a),
                { AirPlayPersistence.loadUsbChargingCurrent(it.context).key },
                { access, value -> AirPlayPersistence.saveUsbChargingCurrent(access.context, UsbChargingCurrent.fromKey(value)) })),
        AdvancedSetting("cp_fingers", Engine.CARPLAY, SettingsCategory.CAR, Tier.ADVANCED,
            R.string.carlink_advanced_cp_fingers_title, R.string.carlink_advanced_cp_fingers_description,
            Applies.NOW, carPlayIntChoice(options(2 to R.string.carlink_advanced_option_two_fingers, 3 to R.string.carlink_advanced_option_three_fingers, 4 to R.string.carlink_advanced_option_four_fingers),
                AirPlayPersistence::loadSettingsGestureFingers) { c, v ->
                c.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE).edit().putInt("settings_gesture_fingers", v).apply()
            }),
        AdvancedSetting("cp_debug", Engine.CARPLAY, SettingsCategory.GENERAL, Tier.LAB,
            R.string.carlink_advanced_cp_debug_title, R.string.carlink_advanced_cp_debug_description,
            Applies.NEXT_CONNECTION, carPlayToggle(AirPlayPersistence::loadDebugLogsEnabled, AirPlayPersistence::saveDebugLogsEnabled)),

        // ---------- Android Auto: display ----------
        AdvancedSetting("aa_resolution", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_resolution_title, R.string.carlink_advanced_aa_resolution_description,
            Applies.NEXT_CONNECTION, aaIntChoice("resolutionId", 0, options(0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_800_x_480, 2 to R.string.carlink_advanced_option_1280_x_720,
                3 to R.string.carlink_advanced_option_1920_x_1080, 4 to R.string.carlink_advanced_option_2560_x_1440)), Overrides.PICTURE),
        AdvancedSetting("aa_fps", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_fps_title, R.string.carlink_advanced_aa_fps_description,
            Applies.NEXT_CONNECTION, aaIntChoice("fps-limit", 60, options(30 to R.string.carlink_advanced_option_30_fps, 60 to R.string.carlink_advanced_option_60_fps)), Overrides.PICTURE),
        AdvancedSetting("aa_dpi", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_dpi_title, R.string.carlink_advanced_aa_dpi_description,
            // 100: open-headunit #1101, DPI 103 or lower switches Android Auto to its wide layout on ultrawide screens.
            Applies.NEXT_CONNECTION, aaIntChoice("dpi-pixel-density", 0, options(0 to R.string.carlink_advanced_option_automatic, 100 to R.string.carlink_advanced_option_100_widescreen_layout,
                120 to R.string.carlink_advanced_option_120, 160 to R.string.carlink_advanced_option_160,
                200 to R.string.carlink_advanced_option_200, 240 to R.string.carlink_advanced_option_240, 280 to R.string.carlink_advanced_option_280, 320 to R.string.carlink_advanced_option_320)), Overrides.INTERFACE_SIZE),
        AdvancedSetting("aa_codec", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_codec_title, R.string.carlink_advanced_aa_codec_description,
            Applies.NEXT_CONNECTION, Control.Choice(options("Auto" to R.string.carlink_advanced_option_automatic, "H.264" to R.string.carlink_advanced_option_h_264, "H.265" to R.string.carlink_advanced_option_h_265),
                { it.aaString("video-codec", "Auto").let { v -> if (v == "H.264" || v == "H.265") v else "Auto" } },
                // Always the canonical value: DiAuto's own picker stored a translated "Auto".
                { access, value -> access.putAa("video-codec", value) })),
        AdvancedSetting("aa_screen_mode", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_screen_mode_title, R.string.carlink_advanced_aa_screen_mode_description,
            Applies.NOW, aaIntChoice("fullscreen-mode", 1, options(1 to R.string.carlink_advanced_option_full_screen, 3 to R.string.carlink_advanced_option_full_screen_avoid_the_notch,
                2 to R.string.carlink_advanced_option_keep_the_status_bar, 0 to R.string.carlink_advanced_option_keep_both_bars))),
        AdvancedSetting("aa_stretch", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_stretch_title, R.string.carlink_advanced_aa_stretch_description,
            Applies.NEXT_CONNECTION, aaToggle("stretch_to_fill", true)),
        AdvancedSetting("aa_sw_decode", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.ADVANCED,
            R.string.carlink_advanced_aa_sw_decode_title, R.string.carlink_advanced_aa_sw_decode_description,
            Applies.NEXT_CONNECTION, aaToggle("force-software-decoding", false)),
        AdvancedSetting("aa_view_mode", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.LAB,
            R.string.carlink_advanced_aa_view_mode_title, R.string.carlink_advanced_aa_view_mode_description,
            // A Picture override, like CarPlay's Direct video output: Automatic and Lite mode write it otherwise.
            Applies.NOW, aaIntChoice("view-mode", 1, options(0 to R.string.carlink_advanced_option_surfaceview, 1 to R.string.carlink_advanced_option_textureview, 2 to R.string.carlink_advanced_option_opengl)), Overrides.PICTURE),
        AdvancedSetting("aa_sw_decoder", Engine.ANDROID_AUTO, SettingsCategory.DISPLAY, Tier.LAB,
            R.string.carlink_advanced_aa_sw_decoder_title, R.string.carlink_advanced_aa_sw_decoder_description,
            Applies.NEXT_CONNECTION, aaIntChoice("software-video-decoder", 1, options(0 to R.string.carlink_advanced_option_head_unit_s_own, 1 to R.string.carlink_advanced_option_built_in_ffmpeg))),

        // ---------- Android Auto: sound and voice ----------
        AdvancedSetting("aa_sink", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_sink_title, R.string.carlink_advanced_aa_sink_description,
            Applies.NEXT_CONNECTION, aaToggle("enable-audio-sink", true)),
        AdvancedSetting("aa_separate", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_separate_title, R.string.carlink_advanced_aa_separate_description,
            Applies.NEXT_CONNECTION, aaToggle("separate-audio-streams", false)),
        AdvancedSetting("aa_static_focus", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_static_focus_title, R.string.carlink_advanced_aa_static_focus_description,
            Applies.NEXT_CONNECTION, aaToggle("static-audio-focus", false)),
        AdvancedSetting("aa_playback_focus", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_playback_focus_title, R.string.carlink_advanced_aa_playback_focus_description,
            Applies.NEXT_CONNECTION, aaIntChoice("playback-focus-mode", 0, options(0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_always, 2 to R.string.carlink_advanced_option_never))),
        // #86: DiAuto's audio buffer (AudioTrack size = minimum × this; directions and Assistant are capped at 4×).
        AdvancedSetting("aa_audio_buffer", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_audio_buffer_title, R.string.carlink_advanced_aa_audio_buffer_description,
            Applies.NEXT_CONNECTION, aaIntChoice("audio-latency-multiplier", 8, options(1 to R.string.carlink_advanced_option_1_x_shortest_delay, 2 to R.string.carlink_advanced_option_2_x,
                4 to R.string.carlink_advanced_option_4_x, 8 to R.string.carlink_advanced_option_8_x_default_steadiest))),
        // #86: chunks waiting for the buffer; when full the phone's stream is slowed instead of piling up delay. 0 = unbounded.
        AdvancedSetting("aa_audio_queue", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_audio_queue_title, R.string.carlink_advanced_aa_audio_queue_description,
            Applies.NEXT_CONNECTION, aaIntChoice("audio-queue-capacity", 50, options(10 to R.string.carlink_advanced_option_10_chunks_shortest_delay,
                20 to R.string.carlink_advanced_option_20_chunks, 50 to R.string.carlink_advanced_option_50_chunks_default, 0 to R.string.carlink_advanced_option_unlimited))),
        // Music, directions and Assistant volume are CarLink's Sound levels (UnifiedSettings), written each session.
        AdvancedSetting("aa_mic_source", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_mic_source_title, R.string.carlink_advanced_aa_mic_source_description,
            Applies.NOW, aaIntChoice("mic-input-source", 0, options(0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_raw_microphone, 2 to R.string.carlink_advanced_option_voice_recognition,
                3 to R.string.carlink_advanced_option_voice_communication, 4 to R.string.carlink_advanced_option_bluetooth_headset))),
        AdvancedSetting("aa_mic_aec", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_mic_aec_title, R.string.carlink_advanced_aa_mic_aec_description,
            Applies.NOW, aaToggle("mic-echo-canceler", false)),
        AdvancedSetting("aa_mic_ns", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_mic_ns_title, R.string.carlink_advanced_aa_mic_ns_description,
            Applies.NOW, aaToggle("mic-noise-suppressor", false)),
        AdvancedSetting("aa_mic_agc", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.ADVANCED,
            R.string.carlink_advanced_aa_mic_agc_title, R.string.carlink_advanced_aa_mic_agc_description,
            Applies.NOW, aaToggle("mic-auto-gain-control", false)),
        AdvancedSetting("aa_aac", Engine.ANDROID_AUTO, SettingsCategory.SOUND, Tier.LAB,
            R.string.carlink_advanced_aa_aac_title, R.string.carlink_advanced_aa_aac_description,
            Applies.NEXT_CONNECTION, aaToggle("use-aac-audio", false)),

        // ---------- Android Auto: car, connection, lab ----------
        AdvancedSetting("aa_rotary", Engine.ANDROID_AUTO, SettingsCategory.CAR, Tier.ADVANCED,
            R.string.carlink_advanced_aa_rotary_title, R.string.carlink_advanced_aa_rotary_description,
            Applies.NEXT_CONNECTION, aaToggle("enable-rotary", false)),
        AdvancedSetting("aa_media_keys", Engine.ANDROID_AUTO, SettingsCategory.CAR, Tier.ADVANCED,
            R.string.carlink_advanced_aa_media_keys_title, R.string.carlink_advanced_aa_media_keys_description,
            Applies.NOW, aaIntChoice("media-key-routing", 0, options(0 to R.string.carlink_advanced_option_always, 1 to R.string.carlink_advanced_option_unless_bluetooth_audio_is_on, 2 to R.string.carlink_advanced_option_never))),
        AdvancedSetting("aa_version_exchange", Engine.ANDROID_AUTO, SettingsCategory.CONNECTION, Tier.LAB,
            R.string.carlink_advanced_aa_version_exchange_title, R.string.carlink_advanced_aa_version_exchange_description,
            Applies.NEXT_CONNECTION, aaToggle("native-wifi-version-exchange", false)),
        AdvancedSetting("aa_p2p_24", Engine.ANDROID_AUTO, SettingsCategory.CONNECTION, Tier.LAB,
            R.string.carlink_advanced_aa_p2p_24_title, R.string.carlink_advanced_aa_p2p_24_description,
            Applies.NEXT_CONNECTION, aaToggle("debug-force-p2p-band-24", false)),
        AdvancedSetting("aa_quick_reconnect", Engine.ANDROID_AUTO, SettingsCategory.CONNECTION, Tier.LAB,
            R.string.carlink_advanced_aa_quick_reconnect_title, R.string.carlink_advanced_aa_quick_reconnect_description,
            Applies.NEXT_CONNECTION, aaToggle(QuickReconnectPolicy.HOST_KEY, false)),
        AdvancedSetting("aa_fps_counter", Engine.ANDROID_AUTO, SettingsCategory.GENERAL, Tier.LAB,
            R.string.carlink_advanced_aa_fps_counter_title, R.string.carlink_advanced_aa_fps_counter_description, Applies.NOW, aaToggle("show-fps-counter", false)),
        AdvancedSetting("aa_low_latency", Engine.ANDROID_AUTO, SettingsCategory.GENERAL, Tier.LAB,
            R.string.carlink_advanced_aa_low_latency_title, R.string.carlink_advanced_aa_low_latency_description, Applies.NEXT_CONNECTION, aaToggle("debug-video-low-latency", false)),
    )

    fun forCategory(category: SettingsCategory, showAdvanced: Boolean, lab: Boolean): List<AdvancedSetting> =
        all.filter { it.category == category && ((it.tier == Tier.ADVANCED && showAdvanced) || (it.tier == Tier.LAB && lab)) }
}

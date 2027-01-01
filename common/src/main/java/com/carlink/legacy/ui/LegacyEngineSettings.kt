package com.carlink.legacy.ui

import android.content.Context
import com.andrerinas.openheadunit.aap.MediaKeyRoutingPolicy
import com.andrerinas.openheadunit.aap.PlaybackFocusPolicy
import com.andrerinas.openheadunit.utils.Settings
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayDock
import com.shilapi.xcertplay.host.R

/**
 * The main edition's Advanced and Lab engine settings that Lite's engines already read, shown in
 * Lite's Settings under "Show advanced" (Lab once unlocked), grouped by engine and in the main
 * edition's order. Values are the engines' own preferences, so nothing is copied or migrated.
 */
internal object LegacyEngineSettings {
    enum class Tab { CONNECTION, DISPLAY, SOUND, NAVIGATION, CAR, GENERAL }

    class Option(val value: Int, val label: Int)

    class Row(
        val title: Int,
        val detail: Int,
        val lab: Boolean = false,
        val options: List<Option>? = null,
        val read: (Context) -> Int,
        val write: (Context, Int) -> Unit,
    )

    private fun aa(c: Context) = Settings(c.applicationContext)

    private fun toggle(title: Int, detail: Int, lab: Boolean = false, read: (Context) -> Boolean, write: (Context, Boolean) -> Unit) =
        Row(title, detail, lab, null, { if (read(it)) 1 else 0 }, { c, v -> write(c, v == 1) })

    private fun opts(vararg pairs: Pair<Int, Int>) = pairs.map { Option(it.first, it.second) }

    private val audioStreams = opts(
        0 to R.string.carlink_advanced_option_automatic,
        3 to R.string.carlink_advanced_option_media,
        4 to R.string.carlink_advanced_option_alarm,
        5 to R.string.carlink_advanced_option_notification,
        1 to R.string.carlink_advanced_option_system,
        10 to R.string.carlink_advanced_option_accessibility,
    )

    // ---------- CarPlay ----------

    val cpScale = Row(R.string.carlink_advanced_cp_scale_title, R.string.carlink_advanced_cp_scale_description, options = opts(
        50 to R.string.carlink_advanced_option_50_percent, 75 to R.string.carlink_advanced_option_75_percent,
        100 to R.string.carlink_advanced_option_100_percent, 125 to R.string.carlink_advanced_option_125_percent,
        150 to R.string.carlink_advanced_option_150_percent),
        read = { AirPlayPersistence.loadDisplayScalePercent(it) }, write = { c, v -> AirPlayPersistence.saveDisplayScalePercent(c, v) })

    val cpDock = Row(R.string.carlink_advanced_cp_dock_title, R.string.carlink_advanced_cp_dock_description, options = opts(
        0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_driver_side,
        2 to R.string.carlink_advanced_option_bottom),
        read = { CarPlayDock.load(it).ordinal }, write = { c, v -> CarPlayDock.save(c, CarPlayDock.entries[v]) })

    val cpHideTop = toggle(R.string.carlink_advanced_cp_hide_top_title, R.string.carlink_advanced_cp_hide_top_description,
        read = { AirPlayPersistence.loadHideTopBar(it) }, write = { c, v -> AirPlayPersistence.saveHideTopBar(c, v) })

    val cpHideBottom = toggle(R.string.carlink_advanced_cp_hide_bottom_title, R.string.carlink_advanced_cp_hide_bottom_description,
        read = { AirPlayPersistence.loadHideBottomBar(it) }, write = { c, v -> AirPlayPersistence.saveHideBottomBar(c, v) })

    /** Lite's engine calls this Direct SurfaceView; it is the main edition's Direct video output. */
    val cpDirectOutput = toggle(R.string.carlink_advanced_cp_direct_output_title, R.string.carlink_advanced_cp_direct_output_description,
        read = { AirPlayPersistence.loadDirectSurfaceView(it) }, write = { c, v -> AirPlayPersistence.saveDirectSurfaceView(c, v) })

    val cpMediaStream = Row(R.string.carlink_advanced_cp_media_stream_title, R.string.carlink_advanced_cp_media_stream_description,
        options = audioStreams, read = { AirPlayPersistence.loadMediaAudioChannel(it) },
        write = { c, v -> AirPlayPersistence.saveMediaAudioChannel(c, v) })

    val cpNavStream = Row(R.string.carlink_advanced_cp_nav_stream_title, R.string.carlink_advanced_cp_nav_stream_description,
        options = audioStreams, read = { AirPlayPersistence.loadNavigationAudioChannel(it) },
        write = { c, v -> AirPlayPersistence.saveNavigationAudioChannel(c, v) })

    val cpFocus = toggle(R.string.carlink_advanced_cp_focus_title, R.string.carlink_advanced_cp_focus_description,
        read = { AirPlayPersistence.loadAudioFocusEnabled(it) }, write = { c, v -> AirPlayPersistence.saveAudioFocusEnabled(c, v) })

    val cpYield = toggle(R.string.carlink_advanced_cp_yield_title, R.string.carlink_advanced_cp_yield_description,
        read = { AirPlayPersistence.loadAudioFocusAutoYield(it) }, write = { c, v -> AirPlayPersistence.saveAudioFocusAutoYield(c, v) })

    val cpUsbCharging = Row(R.string.carlink_advanced_cp_usb_charging_title, R.string.carlink_advanced_cp_usb_charging_description, options = listOf(
        Option(0, R.string.carlink_advanced_option_normal), Option(1, R.string.carlink_advanced_option_reduced_1_5_a),
        Option(2, R.string.carlink_advanced_option_low_0_5_a)),
        read = { com.carlink.legacy.connection.LegacyUsbCharging.CHOICES.indexOf(com.carlink.legacy.connection.LegacyUsbCharging.choice(it)).coerceAtLeast(0) },
        write = { c, v -> com.carlink.legacy.connection.LegacyUsbCharging.setChoice(c, com.carlink.legacy.connection.LegacyUsbCharging.CHOICES[v]) })

    val cpFingers = Row(R.string.carlink_advanced_cp_fingers_title, R.string.carlink_advanced_cp_fingers_description, options = opts(
        2 to R.string.carlink_advanced_option_two_fingers, 3 to R.string.carlink_advanced_option_three_fingers,
        4 to R.string.carlink_advanced_option_four_fingers),
        read = { AirPlayPersistence.loadSettingsGestureFingers(it) }, write = { c, v -> AirPlayPersistence.saveSettingsGestureFingers(c, v) })

    val cpDebug = toggle(R.string.carlink_advanced_cp_debug_title, R.string.carlink_advanced_cp_debug_description, lab = true,
        read = { AirPlayPersistence.loadDebugLogsEnabled(it) }, write = { c, v -> AirPlayPersistence.saveDebugLogsEnabled(c, v) })

    // ---------- Android Auto ----------

    val aaScreenMode = Row(R.string.carlink_advanced_aa_screen_mode_title, R.string.carlink_advanced_aa_screen_mode_description, options = opts(
        1 to R.string.carlink_advanced_option_full_screen, 3 to R.string.carlink_advanced_option_full_screen_avoid_the_notch,
        2 to R.string.carlink_advanced_option_keep_the_status_bar, 0 to R.string.carlink_advanced_option_keep_both_bars),
        read = { aa(it).fullscreenMode.value },
        write = { c, v -> aa(c).fullscreenMode = Settings.FullscreenMode.entries.firstOrNull { it.value == v } ?: Settings.FullscreenMode.IMMERSIVE })

    val aaStretch = toggle(R.string.carlink_advanced_aa_stretch_title, R.string.carlink_advanced_aa_stretch_description,
        read = { aa(it).stretchToFill }, write = { c, v -> aa(c).stretchToFill = v })

    val aaSwDecode = toggle(R.string.carlink_advanced_aa_sw_decode_title, R.string.carlink_advanced_aa_sw_decode_description,
        read = { aa(it).forceSoftwareDecoding }, write = { c, v -> aa(c).forceSoftwareDecoding = v })

    val aaSwDecoder = Row(R.string.carlink_advanced_aa_sw_decoder_title, R.string.carlink_advanced_aa_sw_decoder_description, lab = true, options = opts(
        0 to R.string.carlink_advanced_option_head_unit_s_own, 1 to R.string.carlink_advanced_option_built_in_ffmpeg),
        read = { aa(it).softwareVideoDecoder.value },
        write = { c, v -> aa(c).softwareVideoDecoder = Settings.SoftwareVideoDecoder.entries.firstOrNull { it.value == v } ?: Settings.SoftwareVideoDecoder.BUNDLED_FFMPEG })

    val aaSink = toggle(R.string.carlink_advanced_aa_sink_title, R.string.carlink_advanced_aa_sink_description,
        read = { aa(it).enableAudioSink }, write = { c, v -> aa(c).enableAudioSink = v })

    val aaSeparate = toggle(R.string.carlink_advanced_aa_separate_title, R.string.carlink_advanced_aa_separate_description,
        read = { aa(it).separateAudioStreams }, write = { c, v -> aa(c).separateAudioStreams = v })

    val aaStaticFocus = toggle(R.string.carlink_advanced_aa_static_focus_title, R.string.carlink_advanced_aa_static_focus_description,
        read = { aa(it).staticAudioFocus }, write = { c, v -> aa(c).staticAudioFocus = v })

    val aaPlaybackFocus = Row(R.string.carlink_advanced_aa_playback_focus_title, R.string.carlink_advanced_aa_playback_focus_description, options = opts(
        0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_always, 2 to R.string.carlink_advanced_option_never),
        read = { aa(it).playbackFocusMode.value },
        write = { c, v -> aa(c).playbackFocusMode = PlaybackFocusPolicy.Mode.fromInt(v) })

    val aaAudioBuffer = Row(R.string.carlink_advanced_aa_audio_buffer_title, R.string.carlink_advanced_aa_audio_buffer_description, options = opts(
        1 to R.string.carlink_advanced_option_1_x_shortest_delay, 2 to R.string.carlink_advanced_option_2_x,
        4 to R.string.carlink_advanced_option_4_x, 8 to R.string.carlink_advanced_option_8_x_default_steadiest),
        read = { aa(it).audioLatencyMultiplier }, write = { c, v -> aa(c).audioLatencyMultiplier = v })

    val aaAudioQueue = Row(R.string.carlink_advanced_aa_audio_queue_title, R.string.carlink_advanced_aa_audio_queue_description, options = opts(
        10 to R.string.carlink_advanced_option_10_chunks_shortest_delay, 20 to R.string.carlink_advanced_option_20_chunks,
        50 to R.string.carlink_advanced_option_50_chunks_default, 0 to R.string.carlink_advanced_option_unlimited),
        read = { aa(it).audioQueueCapacity }, write = { c, v -> aa(c).audioQueueCapacity = v })

    val aaMicSource = Row(R.string.carlink_advanced_aa_mic_source_title, R.string.carlink_advanced_aa_mic_source_description, options = opts(
        0 to R.string.carlink_advanced_option_automatic, 1 to R.string.carlink_advanced_option_raw_microphone,
        2 to R.string.carlink_advanced_option_voice_recognition, 3 to R.string.carlink_advanced_option_voice_communication,
        4 to R.string.carlink_advanced_option_bluetooth_headset),
        read = { aa(it).micInputSource }, write = { c, v -> aa(c).micInputSource = v })

    val aaMicAec = toggle(R.string.carlink_advanced_aa_mic_aec_title, R.string.carlink_advanced_aa_mic_aec_description,
        read = { aa(it).micEchoCanceler }, write = { c, v -> aa(c).micEchoCanceler = v })

    val aaMicNs = toggle(R.string.carlink_advanced_aa_mic_ns_title, R.string.carlink_advanced_aa_mic_ns_description,
        read = { aa(it).micNoiseSuppressor }, write = { c, v -> aa(c).micNoiseSuppressor = v })

    val aaMicAgc = toggle(R.string.carlink_advanced_aa_mic_agc_title, R.string.carlink_advanced_aa_mic_agc_description,
        read = { aa(it).micAutoGainControl }, write = { c, v -> aa(c).micAutoGainControl = v })

    val aaAac = toggle(R.string.carlink_advanced_aa_aac_title, R.string.carlink_advanced_aa_aac_description, lab = true,
        read = { aa(it).useAacAudio }, write = { c, v -> aa(c).useAacAudio = v })

    val aaRotary = toggle(R.string.carlink_advanced_aa_rotary_title, R.string.carlink_advanced_aa_rotary_description,
        read = { aa(it).enableRotary }, write = { c, v -> aa(c).enableRotary = v })

    val aaMediaKeys = Row(R.string.carlink_advanced_aa_media_keys_title, R.string.carlink_advanced_aa_media_keys_description, options = opts(
        0 to R.string.carlink_advanced_option_always, 1 to R.string.carlink_advanced_option_unless_bluetooth_audio_is_on,
        2 to R.string.carlink_advanced_option_never),
        read = { aa(it).mediaKeyRouting.value }, write = { c, v -> aa(c).mediaKeyRouting = MediaKeyRoutingPolicy.Mode.fromInt(v) })

    val aaVersionExchange = toggle(R.string.carlink_advanced_aa_version_exchange_title, R.string.carlink_advanced_aa_version_exchange_description, lab = true,
        read = { aa(it).nativeWifiVersionExchange }, write = { c, v -> aa(c).nativeWifiVersionExchange = v })

    val aaFpsCounter = toggle(R.string.carlink_advanced_aa_fps_counter_title, R.string.carlink_advanced_aa_fps_counter_description, lab = true,
        read = { aa(it).showFpsCounter }, write = { c, v -> aa(c).showFpsCounter = v })

    /** Rows of one engine in one tab, Lab rows only once Lab is unlocked. */
    fun rows(tab: Tab, carPlay: Boolean, lab: Boolean): List<Row> {
        val all = when (tab) {
            Tab.DISPLAY -> if (carPlay) listOf(cpScale, cpDock, cpHideTop, cpHideBottom, cpDirectOutput)
                else listOf(aaScreenMode, aaStretch, aaSwDecode, aaSwDecoder)
            Tab.SOUND -> if (carPlay) listOf(cpMediaStream, cpNavStream, cpFocus, cpYield)
                else listOf(aaSink, aaSeparate, aaStaticFocus, aaPlaybackFocus, aaAudioBuffer, aaAudioQueue,
                    aaMicSource, aaMicAec, aaMicNs, aaMicAgc, aaAac)
            Tab.CAR -> if (carPlay) listOf(cpFingers) else listOf(aaRotary, aaMediaKeys)
            Tab.CONNECTION -> if (carPlay) listOf(cpUsbCharging) else listOf(aaVersionExchange)
            Tab.GENERAL -> if (carPlay) listOf(cpDebug) else listOf(aaFpsCounter)
            Tab.NAVIGATION -> emptyList()
        }
        return all.filter { !it.lab || lab }
    }
}

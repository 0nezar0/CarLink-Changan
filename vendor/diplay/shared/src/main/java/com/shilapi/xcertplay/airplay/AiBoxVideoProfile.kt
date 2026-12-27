package com.shilapi.xcertplay.airplay

import android.content.Context
import android.media.MediaCodecList
import android.os.Build

/** Private trial settings, deliberately independent of DiPlay's global picture preferences. */
object AiBoxVideoProfile {
    private const val PREFS = "carlink_box_video"
    const val AVC = "h264"
    const val HEVC = "hevc"

    fun privateTrial(context: Context): Boolean = context.packageName == "com.carlink.app.aiboxtest" ||
        context.packageName == "com.carlink.app.aiboxtest.debug"
    /**
     * CarLink 10160: the box support (switches, settings, AI Box matching and video profile, AutoKit) also
     * in the official package, by the owner's request. Other trial-only behaviour stays on the trial
     * package: forced HEVC for every iPhone (Connection, CarPlaySettings) and the ADB permission grant.
     */
    fun boxSupport(context: Context): Boolean = privateTrial(context) ||
        context.packageName in OFFICIAL_PACKAGES

    /** CarLink 10163: the published official app is com.carlink.app.hudtest (build.yml release mode). */
    val OFFICIAL_PACKAGES = setOf("com.carlink.app", "com.carlink.app.debug", "com.carlink.app.hudtest")
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // CarLink: the driver's own switch for each box, on by default in the trial (owner, 10159). Read by the main and
    // :aa processes, so the switch is re-read from disk on each call and written with commit().
    @Suppress("DEPRECATION")
    private fun switches(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS)
    fun aiBoxEnabled(context: Context): Boolean =
        boxSupport(context) && runCatching { switches(context).getBoolean("aibox_enabled", true) }.getOrDefault(false)
    fun autoKitEnabled(context: Context): Boolean =
        boxSupport(context) && runCatching { switches(context).getBoolean("autokit_enabled", true) }.getOrDefault(false)
    fun setEnabled(context: Context, autoKit: Boolean, enabled: Boolean) {
        switches(context).edit().putBoolean(if (autoKit) "autokit_enabled" else "aibox_enabled", enabled).commit()
    }
    fun fps(context: Context, autoKit: Boolean = false): Int =
        prefs(context).getInt(if (autoKit) "autokit_fps" else "aibox_fps", 30).takeIf { it in listOf(24, 30, 60) } ?: 30
    fun setFps(context: Context, value: Int, autoKit: Boolean = false) {
        if (value in listOf(24, 30, 60)) prefs(context).edit().putInt(if (autoKit) "autokit_fps" else "aibox_fps", value).apply()
    }
    fun codec(context: Context): String = prefs(context).getString("aibox_codec", HEVC)
        ?.takeIf { it == AVC || it == HEVC } ?: HEVC
    fun setCodec(context: Context, value: String) {
        if (value == AVC || value == HEVC) prefs(context).edit().putString("aibox_codec", value).apply()
    }
    fun recovery(context: Context): Boolean = prefs(context).getBoolean("aibox_recovery", true)
    fun setRecovery(context: Context, enabled: Boolean) = prefs(context).edit().putBoolean("aibox_recovery", enabled).apply()

    fun hardwareHevc(): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals("video/hevc", true) } &&
                if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
                else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true) &&
                    !info.name.contains("software", true) && !info.name.contains("ffmpeg", true)
        }
    }.getOrDefault(false)

    /**
     * CarLink: diagnostic only. Whether the first hardware HEVC decoder reports the AI Box's actual size and
     * frame rate; offering HEVC is not proof that the box uses it or that this decoder carries it.
     */
    fun hevcCapability(width: Int, height: Int, fps: Int): String = runCatching {
        val info = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals("video/hevc", true) } &&
                if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
                else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true)
        } ?: return@runCatching "hevcDecoder=none"
        val video = info.getCapabilitiesForType("video/hevc").videoCapabilities
        val size = video?.isSizeSupported(width, height) == true
        val rate = size && video?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
        "hevcDecoder=${info.name} size=${width}x$height sizeSupported=$size fps=$fps rateSupported=$rate"
    }.getOrElse { "hevcDecoder=query-failed:${it.javaClass.simpleName}" }

    /** CarLink: apply only to a confirmed wired AI Box; never change pixel geometry, routing or global preferences. */
    fun apply(context: Context, base: AirPlayConfig): AirPlayConfig {
        val offer = when (codec(context)) {
            AVC -> false
            HEVC -> hardwareHevc() || base.hevc
            else -> base.hevc
        }
        val selected = AiBoxSettings.forSession(context, base) // CarLink: box-specific levels and physical interface size
        return selected.copy(main = selected.main.copy(fps = fps(context)), hevc = offer, aiBoxVideoRecovery = recovery(context))
    }
}

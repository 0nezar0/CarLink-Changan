package com.shilapi.xcertplay.airplay

import android.content.Context
import android.media.MediaCodecList
import android.os.Build

/** Private trial settings, deliberately independent of DiPlay's global picture preferences. */
object AiBoxVideoProfile {
    private const val PREFS = "carlink_box_video"
    const val AUTO = "auto"
    const val AVC = "h264"
    const val HEVC = "hevc"

    fun privateTrial(context: Context): Boolean = context.packageName == "com.carlink.app.aiboxtest" ||
        context.packageName == "com.carlink.app.aiboxtest.debug"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun fps(context: Context, autoKit: Boolean = false): Int =
        prefs(context).getInt(if (autoKit) "autokit_fps" else "aibox_fps", 30).takeIf { it in listOf(24, 30, 60) } ?: 30
    fun setFps(context: Context, value: Int, autoKit: Boolean = false) {
        if (value in listOf(24, 30, 60)) prefs(context).edit().putInt(if (autoKit) "autokit_fps" else "aibox_fps", value).apply()
    }
    fun codec(context: Context): String = prefs(context).getString("aibox_codec", AUTO)
        ?.takeIf { it in listOf(AUTO, AVC, HEVC) } ?: AUTO
    fun setCodec(context: Context, value: String) {
        if (value in listOf(AUTO, AVC, HEVC)) prefs(context).edit().putString("aibox_codec", value).apply()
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

    /** Never change display geometry, audio, authentication, routing or global preferences. */
    fun apply(context: Context, base: AirPlayConfig): AirPlayConfig {
        val offer = when (codec(context)) {
            AVC -> false
            HEVC -> base.hevc || hardwareHevc()
            else -> base.hevc
        }
        return base.copy(main = base.main.copy(fps = fps(context)), hevc = offer, aiBoxVideoRecovery = recovery(context))
    }
}

package com.carlink.legacy.aibox

import android.content.Context
import android.os.Build

/**
 * Isolated Android Auto settings for AI Box sessions so box tuning never alters direct phone AA.
 * On API 19 (Android 4.4.2), H.264 is the default codec because MediaCodec HEVC requires API 21+.
 */
object LegacyAiBoxSettings {
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_FPS = "aibox_fps"
    private const val KEY_CODEC = "aibox_codec"
    private const val KEY_GUARD = "aibox_video_guard"

    const val CODEC_AUTO = "auto"
    const val CODEC_H264 = "h264"
    const val CODEC_HEVC = "hevc"

    val FPS_CHOICES = listOf(30, 60)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun fps(context: Context): Int =
        prefs(context).getInt(KEY_FPS, 30).let { if (it in FPS_CHOICES) it else 30 }

    fun setFps(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_FPS, if (value in FPS_CHOICES) value else 30).apply()
    }

    fun codec(context: Context): String {
        val defaultCodec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) CODEC_AUTO else CODEC_H264
        val stored = prefs(context).getString(KEY_CODEC, defaultCodec) ?: defaultCodec
        return if (stored == CODEC_HEVC && Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) CODEC_H264 else stored
    }

    fun setCodec(context: Context, value: String) {
        val safe = when (value) {
            CODEC_AUTO, CODEC_H264, CODEC_HEVC -> value
            else -> CODEC_H264
        }
        prefs(context).edit().putString(KEY_CODEC, safe).apply()
    }

    fun videoGuard(context: Context): Boolean = prefs(context).getBoolean(KEY_GUARD, true)

    fun setVideoGuard(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GUARD, enabled).apply()
    }
}

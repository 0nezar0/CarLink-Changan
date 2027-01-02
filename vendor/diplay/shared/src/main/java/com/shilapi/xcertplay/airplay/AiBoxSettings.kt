package com.shilapi.xcertplay.airplay

import android.content.Context
import android.hardware.usb.UsbDevice
import com.shilapi.xcertplay.transport.IphoneUsbMatcher

/**
 * CarLink: independent CarPlay call/mic/day-night preferences. Null inherits direct CarPlay.
 * Physical size, density, resolution and existing media delay do not belong here.
 */
object AiBoxSettings {
    private const val PREFS = "carlink_aibox_settings"
    private const val KEY_CALL = "call_db"
    private const val KEY_MIC = "mic_db"
    private const val KEY_NIGHT = "night_mode"

    val CALL_CHOICES = listOf(-12, -9, -6, -3, 0, 3, 6)
    val MIC_CHOICES = listOf(-6, 0, 3, 6, 9, 12)
    val NIGHT_CHOICES = listOf("system", "day", "night")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun level(context: Context, key: String, choices: List<Int>): Int? =
        runCatching { prefs(context).let { if (it.contains(key)) it.getInt(key, 0) else null } }
            .getOrNull()?.takeIf { it in choices }

    private fun setLevel(context: Context, key: String, db: Int?, choices: List<Int>) {
        if (db != null && db !in choices) return
        prefs(context).edit().apply { if (db == null) remove(key) else putInt(key, db) }.apply()
    }

    fun callLevelDb(context: Context): Int? = level(context, KEY_CALL, CALL_CHOICES)
    fun setCallLevelDb(context: Context, db: Int?) = setLevel(context, KEY_CALL, db, CALL_CHOICES)
    fun micGainDb(context: Context): Int? = level(context, KEY_MIC, MIC_CHOICES)
    fun setMicGainDb(context: Context, db: Int?) = setLevel(context, KEY_MIC, db, MIC_CHOICES)

    fun nightModeKey(context: Context): String? = runCatching { prefs(context).getString(KEY_NIGHT, null) }
        .getOrNull()?.takeIf { it in NIGHT_CHOICES }
    fun setNightModeKey(context: Context, key: String?) {
        if (key != null && key !in NIGHT_CHOICES) return
        prefs(context).edit().apply { if (key == null) remove(KEY_NIGHT) else putString(KEY_NIGHT, key) }.apply()
    }

    /** Non-null confirms the actual wired session is a non-Apple box, even with both levels inherited. */
    internal data class Selected(val callDb: Int?, val micDb: Int?) {
        fun applyTo(base: AirPlayConfig): AirPlayConfig =
            base.copy(aiBoxCallLevelDb = callDb, aiBoxMicGainDb = micDb)
    }

    /** Never select by inventory, VID/PID alone, or an Apple-VID device with ambiguous identity. */
    internal fun forSelectedDevice(context: Context, device: UsbDevice, wired: Boolean): Selected? =
        if (wired && AiBoxVideoProfile.aiBoxEnabled(context) && IphoneUsbMatcher.isExperimentalAiBox(device))
            Selected(callLevelDb(context), micGainDb(context))
        else null
}

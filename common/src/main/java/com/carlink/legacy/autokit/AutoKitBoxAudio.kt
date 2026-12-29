package com.carlink.legacy.autokit

import android.content.Context
import com.carlink.legacy.autokit.LegacyAudioLevels as AudioLevels

/**
 * CarLink 10181: the AutoKit box's own call and microphone levels (owner's request): 10179 used
 * CarLink's shared Calls and Microphone levels, which also change direct CarPlay and Android Auto.
 * Kept with the box's other values; a stored value outside the choices reads as 0 dB.
 */
object AutoKitBoxAudio {
    private const val PREFS = "carlink_boxes"
    private const val KEY_CALL = "autokit_call_level_db"
    private const val KEY_MIC = "autokit_mic_gain_db"

    val CALL_CHOICES: List<Int> get() = AudioLevels.PLAYBACK_DB
    val MIC_CHOICES: List<Int> get() = AudioLevels.MIC_DB

    /** [stored] when it is one of [choices], else 0 dB. */
    fun valid(stored: Int, choices: List<Int>): Int = if (stored in choices) stored else 0

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun callLevelDb(context: Context): Int = valid(prefs(context).getInt(KEY_CALL, 0), CALL_CHOICES)
    fun micGainDb(context: Context): Int = valid(prefs(context).getInt(KEY_MIC, 0), MIC_CHOICES)

    fun setCallLevelDb(context: Context, db: Int) { prefs(context).edit().putInt(KEY_CALL, valid(db, CALL_CHOICES)).apply() }
    fun setMicGainDb(context: Context, db: Int) { prefs(context).edit().putInt(KEY_MIC, valid(db, MIC_CHOICES)).apply() }
}

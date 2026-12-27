package com.carlink.core.settings

import android.content.Context
import android.os.Bundle
import com.carlink.core.engine.AndroidAutoSettings

/**
 * The Advanced microphone choices and a Custom resolution live in DiAuto's own settings and are not
 * rewritten at every session start (unlike the size and the sound levels). A box session writes the
 * box's values there, so direct's values are saved before the first box session and put back before
 * the next direct session. Saved once per box run, so a second box session does not save the box's
 * own values as direct's.
 */
object AiBoxEngineRestore {
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_SAVED = "direct_saved"
    val KEYS = listOf("mic-input-source", "mic-echo-canceler", "mic-noise-suppressor", "mic-auto-gain-control", "resolutionId", "dpi-pixel-density")
    private val DEFAULTS: Map<String, Any> = mapOf(
        "mic-input-source" to 0, "mic-echo-canceler" to false, "mic-noise-suppressor" to false,
        "mic-auto-gain-control" to false, "resolutionId" to 0, "dpi-pixel-density" to 0,
    )

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Before a box session writes its values. */
    fun saveDirect(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(KEY_SAVED, false)) return
        val current = AndroidAutoSettings.readOrNull(context, KEYS) ?: return
        val e = p.edit()
        KEYS.forEach { key ->
            when (val v = DEFAULTS.getValue(key)) {
                is Boolean -> { e.putBoolean("direct_$key", current.getBoolean(key, v)); e.putBoolean("direct_has_$key", current.containsKey(key)) }
                is Int -> { e.putInt("direct_$key", current.getInt(key, v)); e.putBoolean("direct_has_$key", current.containsKey(key)) }
            }
        }
        e.putBoolean(KEY_SAVED, true).commit()
    }

    /** Before a direct session: puts direct's saved values back, once. */
    fun restoreDirect(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_SAVED, false)) return
        val bundle = Bundle()
        KEYS.forEach { key ->
            val had = p.getBoolean("direct_has_$key", false)
            when (val v = DEFAULTS.getValue(key)) {
                is Boolean -> if (had) bundle.putBoolean(key, p.getBoolean("direct_$key", v)) else bundle.putBoolean(key, v)
                is Int -> if (had) bundle.putInt(key, p.getInt("direct_$key", v)) else bundle.putInt(key, v)
            }
        }
        AndroidAutoSettings.write(context, bundle)
        p.edit().putBoolean(KEY_SAVED, false).commit()
    }
}

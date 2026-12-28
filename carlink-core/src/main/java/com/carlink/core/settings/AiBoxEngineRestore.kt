package com.carlink.core.settings

import android.content.Context
import android.os.Bundle
import com.carlink.core.connection.aa.AaSessionSettings
import com.carlink.core.engine.AndroidAutoSettings

/**
 * Some Android Auto values live only in DiAuto's own settings (the Advanced microphone choices, a Custom
 * resolution, the DPI) and are not rewritten at every session start. An AI Box session writes the box's
 * values there, so direct's are copied first and put back before the next session.
 *
 * Until then the copy is direct's settings: [AndroidAutoSettings.read] and [AndroidAutoSettings.write]
 * go through [overlayDirect] and [keepDirect], so Settings shows and changes direct's values, not the
 * box's, and AutoKit's Automatic size does not take the box's.
 */
object AiBoxEngineRestore {
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_SAVED = "direct_saved"
    private val DEFAULTS: Map<String, Any> = mapOf(
        "mic-input-source" to 0, "mic-echo-canceler" to false, "mic-noise-suppressor" to false,
        "mic-auto-gain-control" to false, "resolutionId" to 0, "dpi-pixel-density" to 0,
        AaSessionSettings.SIZE_PERCENT_KEY to 100,
    )
    val KEYS = DEFAULTS.keys.toList()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The engine holds the box's values: the Android Auto session running now, if any, is the box's. */
    fun boxInUse(context: Context): Boolean = prefs(context).getBoolean(KEY_SAVED, false)

    /** Before a box session writes its values. False when direct's could not be read: then the box must not write. */
    @Synchronized
    fun saveDirect(context: Context): Boolean {
        val p = prefs(context)
        if (p.getBoolean(KEY_SAVED, false)) return true
        val current = AndroidAutoSettings.readEngine(context, KEYS) ?: return false
        val e = p.edit()
        DEFAULTS.forEach { (key, default) ->
            when (default) {
                is Boolean -> e.putBoolean("direct_$key", current.getBoolean(key, default))
                is Int -> e.putInt("direct_$key", current.getInt(key, default))
            }
        }
        return e.putBoolean(KEY_SAVED, true).commit()
    }

    /** Before the next session: puts direct's values back, once. Kept for another try when the engine cannot be reached. */
    @Synchronized
    fun restoreDirect(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_SAVED, false)) return
        val bundle = Bundle()
        overlayDirect(context, bundle, KEYS)
        if (AndroidAutoSettings.writeEngine(context, bundle)) p.edit().putBoolean(KEY_SAVED, false).commit()
    }

    /** Puts direct's copied values over the box's in [values], as far as [wanted] (null: all) asks for them. */
    @Synchronized
    internal fun overlayDirect(context: Context, values: Bundle, wanted: List<String>?) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_SAVED, false)) return
        DEFAULTS.filterKeys { wanted == null || it in wanted }.forEach { (key, default) ->
            when (default) {
                is Boolean -> values.putBoolean(key, p.getBoolean("direct_$key", default))
                is Int -> values.putInt(key, p.getInt("direct_$key", default))
            }
        }
    }

    /** The driver changes direct's settings: what the copy holds goes there. Returns what is left for the engine. */
    @Synchronized
    internal fun keepDirect(context: Context, values: Bundle): Bundle {
        val p = prefs(context)
        if (!p.getBoolean(KEY_SAVED, false)) return values
        val rest = Bundle(values)
        val e = p.edit()
        DEFAULTS.forEach { (key, default) ->
            if (!values.containsKey(key)) return@forEach
            when (default) {
                is Boolean -> e.putBoolean("direct_$key", values.getBoolean(key, default))
                is Int -> e.putInt("direct_$key", values.getInt(key, default))
            }
            rest.remove(key)
        }
        e.commit()
        return rest
    }
}

package com.carlink.core.autokit

import android.content.Context

/**
 * CarLink 10187: the AutoKit box's Wi-Fi name (owner's request). Sent in the box settings as `wifiName`
 * (CPC200-CCPA documentation: riddle.conf CustomWifiName, the box's hostapd ssid). The box passes it to a
 * shell command unescaped, so only letters, digits, space, dot, dash and underscore are kept (1 to 32);
 * anything else is never sent. Empty (the default) sends nothing, as before. Not written to the log.
 * The box's Wi-Fi password has no documented setting, so it is not offered.
 */
object AutoKitBoxWifi {
    private const val PREFS = "carlink_boxes"
    private const val KEY_NAME = "autokit_wifi_name"
    private val SAFE = Regex("[A-Za-z0-9 ._-]{1,32}")

    /** The name to keep, "" for none, or null when it cannot be sent safely. */
    fun clean(raw: String): String? {
        val v = raw.trim()
        if (v.isEmpty()) return ""
        return v.takeIf { SAFE.matches(it) }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun name(context: Context): String = prefs(context).getString(KEY_NAME, "").orEmpty().let { clean(it) ?: "" }
    fun setName(context: Context, raw: String): Boolean {
        val v = clean(raw) ?: return false
        prefs(context).edit().putString(KEY_NAME, v).apply()
        return true
    }

    /** What the box settings carry this session, or null for nothing. */
    fun forSession(context: Context): String? = name(context).takeIf { it.isNotEmpty() }
}

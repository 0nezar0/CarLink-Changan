package com.carlink.legacy.autokit

import android.content.Context

/**
 * CarLink 10175: the AutoKit box's software version, as the box sends it at every connection
 * (car log 2026-12-21: `box version 2025.02.25.1521CAY`), kept so Settings can show it when the box
 * is not connected. Display only: nothing is sent to the box and nothing is updated from here.
 */
object AutoKitBoxInfo {
    private const val PREFS = "carlink_boxes"
    private const val KEY_VERSION = "autokit_version"
    const val MAX_LENGTH = 64

    /** The version to keep, or null for an empty or unreadable one (a bad one never replaces a good one). */
    fun cleanVersion(raw: String?): String? {
        val v = raw?.trim() ?: return null
        if (v.isEmpty() || v.length > MAX_LENGTH) return null
        if (v.any { it.code < 0x20 || it.code > 0x7E }) return null
        return v
    }

    fun saveVersion(context: Context, raw: String?) {
        val v = cleanVersion(raw) ?: return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_VERSION, null) != v) prefs.edit().putString(KEY_VERSION, v).apply()
    }

    fun version(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_VERSION, null)

    /**
     * CarLink 10186: the box's model, hardware version and type from its own box settings, for Settings'
     * Box information (owner's request). Only these keys, short and plain; nothing personal (no uuid,
     * serial or Bluetooth address).
     */
    val DETAIL_KEYS = listOf("productType", "hwVersion", "boxType")
    private val SAFE = Regex("[A-Za-z0-9._-]{1,32}")

    fun details(payload: ByteArray): Map<String, String> {
        val text = String(payload, Charsets.UTF_8)
        return DETAIL_KEYS.mapNotNull { key ->
            val v = Regex("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1)
            if (v != null && SAFE.matches(v)) key to v else null
        }.toMap()
    }

    fun saveDetails(context: Context, details: Map<String, String>) {
        if (details.isEmpty()) return
        val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        details.forEach { (k, v) -> if (k in DETAIL_KEYS) e.putString("autokit_$k", v) }
        e.apply()
    }

    fun detail(context: Context, key: String): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("autokit_$key", null)
}

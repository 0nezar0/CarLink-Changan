package com.carlink.core.autokit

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
}

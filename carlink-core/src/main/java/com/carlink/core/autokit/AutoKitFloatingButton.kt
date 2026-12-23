package com.carlink.core.autokit

import android.content.Context

/** CarLink 10188: the box's own floating button over its screen (owner's request); its switch in the Boxes tab. */
object AutoKitFloatingButton {
    private const val PREFS = "carlink_boxes"
    private const val KEY = "autokit_floating_button"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY, true)
    fun setEnabled(context: Context, on: Boolean) { prefs(context).edit().putBoolean(KEY, on).apply() }
}

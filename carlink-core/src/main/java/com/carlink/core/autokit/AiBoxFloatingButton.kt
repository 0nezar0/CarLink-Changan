package com.carlink.core.autokit

import android.content.Context

/** Independent from the direct projection switcher and AutoKit. Preserves the driver's old preference. */
object AiBoxFloatingButton {
    private const val PREFS = "carlink_boxes"
    private const val KEY = "aibox_floating_button"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY, true)
    fun setEnabled(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean(KEY, enabled).apply() }
}

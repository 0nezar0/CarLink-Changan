package com.carlink.legacy.connection

import android.content.Context

/**
 * Settings > Connection > Advanced > iPhone charging over USB, as in the main edition: the charging
 * current CarPlay offers the iPhone over the cable. The offer tells the iPhone how much it may draw;
 * it does not limit the car's USB port. Normal (2400 mA) is what Lite offered before this setting.
 */
object LegacyUsbCharging {
    const val NORMAL = "normal"
    const val REDUCED = "reduced"
    const val LOW = "low"
    val CHOICES = listOf(NORMAL, REDUCED, LOW)

    private const val PREFS = "carlink_legacy_settings"
    private const val KEY = "usb_charging_current"

    fun choice(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, NORMAL)
            ?.takeIf { it in CHOICES } ?: NORMAL

    fun setChoice(context: Context, value: String) {
        if (value in CHOICES) context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, value).apply()
    }

    fun milliAmps(context: Context): Int = when (choice(context)) {
        REDUCED -> 1500
        LOW -> 500
        else -> 2400
    }
}

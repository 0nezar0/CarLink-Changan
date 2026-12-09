package com.carlink.core.settings

import android.content.Context

/**
 * v1.6.5 (versionCode 10041) made Settings › Sound plays default to the car's Bluetooth by
 * writing `sound_car_bluetooth = true` once for every install that had never saved the key.
 *
 * The default is Through CarLink again, so this no longer writes anything: a missing key now
 * simply means Through CarLink, on fresh installs and on installs that never ran the old
 * migration. Whatever is already stored (the value an earlier build wrote, or a choice made in
 * Settings) is left exactly as it is. Only the "applied" flag is still set, so builds that
 * check it see the same state as before.
 */
object BluetoothAudioDefaultMigration {
    const val VERSION_CODE = 10041
    const val KEY_APPLIED = "bluetooth_audio_default_v10041"

    fun apply(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(UnifiedSettingsStore.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_APPLIED, false)) return
        prefs.edit().putBoolean(KEY_APPLIED, true).apply()
    }
}

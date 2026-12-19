package com.carlink.core.settings

import android.content.Context

/**
 * How and when phones connect. Engine settings stay in each engine; a host's own screen
 * preferences (CarLink's are `ui.UiPreferences`) live in the host.
 */
class CarLinkPreferences(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Start the right engine when a phone is plugged in. */
    var autoConnectUsb: Boolean
        get() = prefs.getBoolean(KEY_AUTO_USB, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_USB, value).apply()

    /** Start wireless projection when a paired phone's Bluetooth connects to the car. */
    var autoConnectBluetooth: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BLUETOOTH, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_BLUETOOTH, value).apply()

    /**
     * Open the host's main screen when the car starts; Home then connects the last phone by itself.
     * On by default since 1.0.3 (a head unit is the car's screen; the driver can turn it off).
     */
    var startOnBoot: Boolean
        get() = prefs.getBoolean(KEY_START_ON_BOOT, false)
        set(value) = prefs.edit().putBoolean(KEY_START_ON_BOOT, value).apply()

    /**
     * "Wireless through the stereo's Bluetooth module (experimental)": where this stereo's
     * Bluetooth is an external module (detect/ExternalBluetoothProbe), CarLink stops blocking
     * wireless and wireless Android Auto runs its handshake through the module
     * (DeviceEnvironment.moduleRoute). Off by default: untested on hardware. It replaced "Try
     * wireless on this stereo anyway" and keeps its key.
     */
    /** Settings › Connection › Root mode (advanced): grants and projection tweaks through `su` (RootMode). */
    var rootMode: Boolean
        get() = prefs.getBoolean(KEY_ROOT_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_ROOT_MODE, value).apply()

    /**
     * Settings › Connection › "Switch the car hotspot on" (advanced, #36): CarLink starts it when a session needs it.
     * On by default for every car; a value the driver stored (On or Off) is kept, because the default
     * only applies while the key is absent.
     */
    var autoCarHotspot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CAR_HOTSPOT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CAR_HOTSPOT, value).apply()

    /** "Android Auto on this screen (experimental)" (Settings › Connection, advanced): Home offers DiAuto's Self Mode. */
    var androidAutoOnScreen: Boolean
        get() = prefs.getBoolean(KEY_AA_ON_SCREEN, false)
        set(value) = prefs.edit().putBoolean(KEY_AA_ON_SCREEN, value).apply()

    // On by default (2026-11-04): a stereo with an external module connects wirelessly through it
    // out of the box, CarPlay included; the driver can still turn it off (Settings › Connection).
    /**
     * The driver chose this screen's own (Android) Bluetooth over a detected external module (Home's
     * Bluetooth chip). CarLink then treats the stereo as one without a module.
     */
    var useAndroidBluetooth: Boolean
        get() = prefs.getBoolean(KEY_USE_ANDROID_BT, false)
        set(value) = prefs.edit().putBoolean(KEY_USE_ANDROID_BT, value).apply()

    var wirelessOnExternalBluetooth: Boolean
        get() = prefs.getBoolean(KEY_WIRELESS_EXTERNAL_BT, true)
        set(value) = prefs.edit().putBoolean(KEY_WIRELESS_EXTERNAL_BT, value).apply()

    /**
     * Set when the driver cancels or disconnects; cleared when they connect again, and on its own
     * after [PAUSE_MILLIS]. Keeps automatic starts from reconnecting right after the driver
     * stopped, without leaving a "paused · Resume" state behind (user feedback, 2026-10-09).
     */
    var autoConnectPaused: Boolean
        // Every CarLink process reads the same value from the shared owner record (each process kept its own
        // copy of these preferences: a pause set in one did not reach another, CS75 2026-12-16); the stored
        // preference counts until the record has one.
        get() = runCatching { com.carlink.core.connection.SharedOwner.get(app).paused() }.getOrNull() ?: storedPause()
        set(value) {
            prefs.edit().putBoolean(KEY_PAUSED, value).putLong(KEY_PAUSED_AT, System.currentTimeMillis()).apply()
            runCatching { com.carlink.core.connection.SharedOwner.get(app).setPaused(value) }
        }

    private fun storedPause(): Boolean {
        if (!prefs.getBoolean(KEY_PAUSED, false)) return false
        val at = prefs.getLong(KEY_PAUSED_AT, 0L)
        return System.currentTimeMillis() - at in 0 until PAUSE_MILLIS
    }

    companion object {
        private const val PREFS = "carlink"
        private const val KEY_AUTO_USB = "auto_connect_usb"
        private const val KEY_AUTO_BLUETOOTH = "auto_connect_bluetooth"
        private const val KEY_START_ON_BOOT = "start_on_boot"
        private const val KEY_WIRELESS_EXTERNAL_BT = "wireless_on_external_bluetooth"
        private const val KEY_USE_ANDROID_BT = "use_android_bluetooth"
        private const val KEY_ROOT_MODE = "root_mode"
        private const val KEY_AUTO_CAR_HOTSPOT = "auto_car_hotspot"
        private const val KEY_AA_ON_SCREEN = "android_auto_on_screen"
        private const val KEY_PAUSED_AT = "auto_connect_paused_at"
        const val PAUSE_MILLIS = 10 * 60_000L
        private const val KEY_PAUSED = "auto_connect_paused"
    }
}

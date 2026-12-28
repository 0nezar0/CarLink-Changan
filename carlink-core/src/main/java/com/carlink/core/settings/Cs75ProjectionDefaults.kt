package com.carlink.core.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import com.carlink.core.engine.AndroidAutoSettings
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.airplay.AirPlayDisplaySettings

/**
 * CarPlay and Android Auto starting values for [CarBrand.CHANGAN_CS75_PLUS] only.
 *
 * Applied the first time that entry is selected, and once when a saved generic Changan
 * choice is migrated to it:
 * - CarPlay width **Automatic** (calculated from display metrics when available).
 * - CarPlay **HEVC** on (Advanced setting `cp_hevc`), and kept on: only the driver's own Off ([HevcChoice]) turns it
 *   off ([hevcOverride]); no policy or safety fallback does.
 * - Android Auto pixel density **Automatic** (the engine computes it for the display).
 * - Car status-bar hide **on** (all apps except the car's home screen), with no question asked.
 *   Written once ([KEY_HIDE_BAR_DEFAULT_APPLIED]) and only when the driver never stored a hide
 *   mode, so an explicit Off, or a saved mode, is kept. It also reaches a CS75 Plus choice that
 *   was made before this default existed.
 * - Settings › Sound plays **through CarLink**: CarLink takes the car's app source (`connection/FceWheelKeys`),
 *   so the sound comes out without the wheel's Bluetooth key and the wheel's Next, Previous and
 *   play/pause reach CarPlay and Android Auto (2.0.25). Written once ([KEY_SOUND_CARLINK_DEFAULT_APPLIED]),
 *   also on a CS75 Plus chosen earlier: the car's Bluetooth stored by the 2.0.18–2.0.25 default cannot be
 *   told apart from a choice and is switched too; a later choice in Settings is kept.
 *
 * The former default values (400 mm and 200 dpi) are migrated once for the Custom preset.
 * Other advanced values are left alone. Other brands, including generic
 * [CarBrand.CHANGAN], are not written. A one-shot flag in [CarBrandStore.PREFS] stops a later
 * explicit change from being overwritten. Interface size is set to [InterfaceSize.CUSTOM] when
 * the width or DPI default is written, so [com.carlink.core.connection.CarPlaySettingsPolicy]
 * and Android Auto session mapping do not replace them with the Medium preset on the next
 * connection.
 */
object Cs75ProjectionDefaults {
    private const val LEGACY_CARPLAY_WIDTH_MM = 400
    private const val LEGACY_AA_DPI = 200
    private const val AUTO_AA_DPI = 0
    private const val KEY_AUTO_SIZE_MIGRATED = "cs75_auto_size_migrated"
    const val KEY_APPLIED = "cs75_projection_defaults_applied"
    const val KEY_HIDE_BAR_DEFAULT_APPLIED = "cs75_hide_bar_default_applied"
    const val KEY_SOUND_CARLINK_DEFAULT_APPLIED = "cs75_sound_carlink_default_applied"

    private const val AIRPLAY_PREFS = "xcertplay_airplay"
    private const val KEY_WIDTH_PHYSICAL_MM = "display_width_physical_mm"
    private const val KEY_HEVC_ENABLED = "hevc_enabled"
    const val AA_DPI_KEY = "dpi-pixel-density"

    fun applyIfUnset(context: Context) {
        val app = context.applicationContext
        val flagPrefs = app.getSharedPreferences(CarBrandStore.PREFS, Context.MODE_PRIVATE)
        applyHideBarDefaultOnce(app, flagPrefs)
        applySoundCarLinkDefaultOnce(app, flagPrefs)
        repairStoredHevcOff(app)
        if (flagPrefs.getBoolean(KEY_APPLIED, false)) {
            migrateLegacySizeDefaults(app, flagPrefs)
            return
        }

        val store = UnifiedSettingsStore(app)
        val settings = store.load()
        val air = airplayPrefs(app)
        if (!air.contains(KEY_WIDTH_PHYSICAL_MM)) {
            AirPlayPersistence.saveWidthPhysicalMmSetting(app, AirPlayDisplaySettings.AUTOMATIC_WIDTH_PHYSICAL_MM)
        }
        if (settings.interfaceSize != InterfaceSize.CUSTOM || settings.androidAutoSize != InterfaceSize.CUSTOM) {
            store.save(settings.copy(interfaceSize = InterfaceSize.CUSTOM, androidAutoSize = InterfaceSize.CUSTOM))
        }
        // DiAuto treats a missing DPI preference as Automatic. Do not replace any stored DPI.
        if (!air.contains(KEY_HEVC_ENABLED)) {
            AirPlayPersistence.saveHevcEnabled(app, true)
        }

        flagPrefs.edit().putBoolean(KEY_AUTO_SIZE_MIGRATED, true).putBoolean(KEY_APPLIED, true).apply()
    }

    private fun migrateLegacySizeDefaults(app: Context, prefs: SharedPreferences) {
        if (prefs.getBoolean(KEY_AUTO_SIZE_MIGRATED, false)) return
        val stored = UnifiedSettingsStore(app).load()
        if (stored.interfaceSize == InterfaceSize.CUSTOM) {
            if (airplayPrefs(app).getInt(KEY_WIDTH_PHYSICAL_MM, -1) == LEGACY_CARPLAY_WIDTH_MM) {
                AirPlayPersistence.saveWidthPhysicalMmSetting(app, AirPlayDisplaySettings.AUTOMATIC_WIDTH_PHYSICAL_MM)
            }
        }
        if (stored.androidAutoSize == InterfaceSize.CUSTOM) {
            val old = AndroidAutoSettings.readOrNull(app, listOf(AA_DPI_KEY)) ?: return
            if (old.getInt(AA_DPI_KEY, AUTO_AA_DPI) == LEGACY_AA_DPI) {
                val updated = Bundle().apply { putInt(AA_DPI_KEY, AUTO_AA_DPI) }
                if (!AndroidAutoSettings.write(app, updated)) return
            }
        }
        prefs.edit().putBoolean(KEY_AUTO_SIZE_MIGRATED, true).apply()
    }

    /** An off an earlier policy write left behind (the driver never chose it) is turned back on for the CS75 Plus. */
    private fun repairStoredHevcOff(app: Context) {
        if (HevcChoice.userChoice(app) != null) return
        if (airplayPrefs(app).contains(KEY_HEVC_ENABLED) && !AirPlayPersistence.loadHevcEnabled(app)) {
            AirPlayPersistence.saveHevcEnabled(app, true)
        }
    }

    private fun applyHideBarDefaultOnce(app: Context, flagPrefs: SharedPreferences) {
        if (flagPrefs.getBoolean(KEY_HIDE_BAR_DEFAULT_APPLIED, false)) return
        val store = UnifiedSettingsStore(app)
        if (!store.hasHideCarStatusBarMode()) {
            store.save(store.load().copy(hideCarStatusBarMode = HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER))
        }
        flagPrefs.edit().putBoolean(KEY_HIDE_BAR_DEFAULT_APPLIED, true).apply()
    }

    private fun applySoundCarLinkDefaultOnce(app: Context, flagPrefs: SharedPreferences) {
        if (flagPrefs.getBoolean(KEY_SOUND_CARLINK_DEFAULT_APPLIED, false)) return
        val store = UnifiedSettingsStore(app)
        val settings = store.load()
        if (settings.soundThroughCarBluetooth) store.save(settings.copy(soundThroughCarBluetooth = false))
        flagPrefs.edit().putBoolean(KEY_SOUND_CARLINK_DEFAULT_APPLIED, true).apply()
    }

    /**
     * CarPlay HEVC on the CS75 Plus: the driver's own choice ([HevcChoice]) or **on**. Nothing the app
     * decides on its own turns it off there: not Automatic picture (no decoder found, a stereo quirk),
     * not [com.carlink.core.connection.CarPlayHevcMemory]'s "failed attempt" fallback, and not a stored
     * off left by an earlier policy write. Null on every other brand, where the picture policy still
     * decides ([shouldSuppressHevcWrite] only keeps a driver's Off).
     */
    fun hevcOverride(context: Context): Boolean? =
        if (isCs75Selected(context)) HevcChoice.userChoice(context) ?: true else null

    /**
     * Automatic picture wants to write [incoming]; true when the write must be skipped because the driver
     * chose Off ([HevcChoice]). A safety "off" from the policy is still written (other brands only: the
     * CS75 Plus goes through [hevcOverride] and is never switched off by the policy).
     */
    fun shouldSuppressHevcWrite(context: Context, incoming: Boolean): Boolean =
        HevcChoice.blocksPolicyWrite(HevcChoice.userChoice(context), incoming)

    /** Keep a width already stored for CS75, so a size preset cannot replace Automatic or a typed value. */
    fun shouldPreserveWidth(context: Context): Boolean {
        if (!isCs75Selected(context)) return false
        return airplayPrefs(context).contains(KEY_WIDTH_PHYSICAL_MM)
    }

    private fun isCs75Selected(context: Context): Boolean =
        CarBrandStore(context).chosen()?.isChanganCs75Plus == true

    private fun airplayPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(AIRPLAY_PREFS, Context.MODE_PRIVATE)
}

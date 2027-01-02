package com.carlink.legacy.car

import android.content.Context
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarBrandPresets
import com.shilapi.xcertplay.airplay.AirPlayIcon
import com.shilapi.xcertplay.decodeAirPlayIcon

/** Default icon for direct CarPlay's car button. An icon the driver saved always takes precedence. */
internal object CarLinkCarPlayIcon {
    fun automatic(context: Context): AirPlayIcon? {
        if (LegacySettingsPrefs.carBrand(context) != LegacySettingsPrefs.BRAND_CHANGAN) return null
        if (AirPlayPersistence.loadCustomAirPlayIconFile(context)?.length()?.let { it > 0L } == true) return null
        val bytes = CarBrandPresets.ALL.firstOrNull { it.id == "changan" }?.loadBytes(context) ?: return null
        return decodeAirPlayIcon(bytes)
    }
}

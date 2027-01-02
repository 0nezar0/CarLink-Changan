package com.carlink.core.connection

import com.carlink.core.settings.CarBrand

/**
 * The icon of CarPlay's "back to the car" button ([com.shilapi.xcertplay.CarPlayHostIntegration.carButtonIcon]).
 * [CarBrand.CHANGAN] and [CarBrand.CHANGAN_CS75_PLUS] get the same Changan logo. Every other brand, and no brand, gets CarLinkBox's launcher
 * icon, also on a BYD head unit, where DiPlay would otherwise send the BYD logo.
 */
object CarPlayCarButton {
    // The PNG is the 192x192 rendering of app/res/drawable/carlink_icon_legacy.xml.
    fun icon(brand: CarBrand?): Int =
        if (brand == CarBrand.CHANGAN || brand?.isChanganCs75Plus == true) com.carlink.core.R.raw.carlink_changan_home
        else com.carlink.core.R.raw.carlink_box_home
}

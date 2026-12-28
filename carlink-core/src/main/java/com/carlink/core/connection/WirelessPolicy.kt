package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.settings.ConnectionMethod
import com.carlink.core.settings.UnifiedSettings
import com.carlink.core.settings.WifiEnvironment
import com.carlink.core.settings.WirelessPath
import com.carlink.core.settings.isValid

/**
 * Which wireless paths a session tries, in order (design/REBUILD_V2.md §3).
 *
 * The receiver's own link comes first because it is what every shipping product uses and what
 * the engines' authors recommend: Open Headunit rates Wi-Fi Direct "Best for stability. No
 * hotspot required", and it is the path proven for both engines on the user's tablet (DA§3,
 * DP§11.1). A head unit's own hotspot is preferred for CarPlay when its details are known (DiPlay's
 * maintainer recommends it on 5 GHz). The shared router ("Same Wi-Fi") is never chosen
 * automatically: Android Auto then takes the phone off its Wi-Fi internet and needs a typed
 * password and the exact BSSID, and CarPlay needs a router that passes multicast DNS
 * (DA§10.2, DP§3.4). The driver can still pick it.
 */
object WirelessPolicy {
    /** What the policy needs to know about this device and the phone. */
    data class Inputs(
        val engine: Engine,
        val settings: UnifiedSettings,
        val wifi: WifiEnvironment,
        /** True on a car head unit, false on a tablet or phone used as the display. */
        val headUnit: Boolean,
        /** The path that last connected for this phone, if any. */
        val lastWorking: WirelessPath? = null,
        /** False when this screen has no Wi-Fi Direct (WifiDirectSupport). */
        val wifiDirect: Boolean = true,
    )

    /** The paths to try in order; never empty. */
    fun candidates(inputs: Inputs): List<WirelessPath> {
        val s = inputs.settings
        return when (s.connectionMethod) {
            ConnectionMethod.SAME_WIFI -> listOf(WirelessPath.SAME_WIFI)
            ConnectionMethod.CAR_HOTSPOT -> listOf(WirelessPath.CAR_HOTSPOT)
            ConnectionMethod.WIFI_DIRECT -> listOf(WirelessPath.WIFI_DIRECT)
            ConnectionMethod.HEADUNIT_SERVER ->
                if (inputs.engine == Engine.ANDROID_AUTO) listOf(WirelessPath.HEADUNIT_SERVER) else automatic(inputs)
            ConnectionMethod.AUTOMATIC -> automatic(inputs)
        }
    }

    private fun automatic(inputs: Inputs): List<WirelessPath> {
        // CarLink: the owner's Automatic order is Same Wi-Fi, then the car hotspot, then Wi-Fi Direct last.
        // USB comes before all of them: a plugged-in phone holds automatic wireless starts (SessionManager.usbHolds).
        val hotspot = hotspotUsable(inputs.settings, inputs.wifi)
        return buildList {
            if (sameWifiJoined(inputs.settings, inputs.wifi)) add(WirelessPath.SAME_WIFI)
            if (hotspot) add(WirelessPath.CAR_HOTSPOT)
            if (inputs.wifiDirect) add(WirelessPath.WIFI_DIRECT)
            // No Wi-Fi Direct and no hotspot details: the car hotspot is the way left, so its
            // pre-flight asks for it instead of Wi-Fi Direct failing again (#11).
            if (isEmpty() || (!inputs.wifiDirect && WirelessPath.CAR_HOTSPOT !in this)) add(WirelessPath.CAR_HOTSPOT)
        }
    }

    /**
     * CarLink: Same Wi-Fi can start only when this screen is on a saved network with its details.
     * Otherwise its pre-flight blocks the whole start, so Automatic leaves it out and goes on.
     */
    private fun sameWifiJoined(settings: UnifiedSettings, wifi: WifiEnvironment): Boolean {
        val joined = wifi.joinedSsid ?: return false
        val saved = com.carlink.core.settings.SameWifiNetworks.pick(settings, joined)
        return saved.isValid() && saved.ssid == joined &&
            (saved.password.isNotEmpty() || wifi.joinedOpen == true || saved.security == com.carlink.core.settings.WifiDetails.OPEN)
    }

    /**
     * The car's hotspot can be handed to a phone: its name and password are known (typed by the
     * driver, or read from the system where the firmware allows it) and it is not known to be off.
     */
    fun hotspotUsable(settings: UnifiedSettings, wifi: WifiEnvironment): Boolean =
        (settings.carHotspot.isValid() && settings.carHotspot.password.isNotEmpty() && wifi.carHotspotOn != false) ||
            (wifi.systemHotspot != null && wifi.carHotspotOn == true)
}

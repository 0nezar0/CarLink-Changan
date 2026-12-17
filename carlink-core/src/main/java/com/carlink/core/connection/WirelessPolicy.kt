package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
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
 * automatically for Android Auto: it takes the phone off its Wi-Fi internet and needs a typed
 * password and the exact BSSID (DA§10.2). For CarPlay it is, after the car's hotspot and before
 * Wi-Fi Direct, only when this screen is on the saved network and no iPhone has failed on it
 * ([sameWifiReady]): on the CS75 an iPhone connects only on the car's hotspot or a shared network,
 * and the driver should not have to switch the method at every phone change. CarPlay still needs a
 * router that passes multicast DNS (DP§3.4), so a failure there moves on to the next path.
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
            ConnectionMethod.AUTOMATIC -> automatic(inputs)
        }
    }

    /** A final device-specific order; generic per-phone ranking must not reorder it. */
    internal fun cs75AaChoice(
        request: SessionRequest,
        inputs: Inputs,
        candidates: List<WirelessPath>,
        fingerprintMatches: Boolean,
        serverReady: () -> Boolean,
    ): WirelessPathChoice? {
        if (!fingerprintMatches || request.engine != Engine.ANDROID_AUTO ||
            request.transport != Transport.WIRELESS || request.selfMode ||
            inputs.settings.connectionMethod != ConnectionMethod.AUTOMATIC ||
            !serverReady()
        ) return null
        val priority = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.CAR_HOTSPOT)
        val order = priority + candidates.filterNot { it in priority }
        val detail = "path choice order=$order reason=cs75-aa-native-bt-refused" +
            " lastWorking=${inputs.lastWorking ?: "none"}" +
            " canProbe=${canProbeHeadUnitServer(inputs.settings, inputs.wifi)}"
        return WirelessPathChoice(order, detail)
    }

    /** CarPlay on the shared network in Automatic: this screen is on the saved network and no iPhone failed on it. */
    fun sameWifiReady(settings: UnifiedSettings, wifi: WifiEnvironment): Boolean {
        val saved = settings.homeWifi
        return saved.isValid() && (saved.password.isNotEmpty() || wifi.joinedOpen == true) &&
            wifi.joinedSsid == saved.ssid && !wifi.carPlayRefusedJoined
    }

    /**
     * Automatic CarPlay does not use Same Wi-Fi while this screen is on an iPhone's Personal Hotspot: in
     * the owner's car it failed 5 of 5 times there and worked on a network from a third device (an
     * Android phone's hotspot). Same Wi-Fi chosen by hand is left as the driver set it.
     */
    fun iphoneHotspotSkipsSameWifi(engine: Engine, wifi: WifiEnvironment): Boolean =
        engine == Engine.CARPLAY && wifi.joinedIphoneHotspot

    /** A TCP-only fallback needs an existing local link, not Bluetooth or a new Direct group. */
    fun canProbeHeadUnitServer(settings: UnifiedSettings, wifi: WifiEnvironment): Boolean = when (settings.connectionMethod) {
        ConnectionMethod.CAR_HOTSPOT -> wifi.carHotspotOn == true
        ConnectionMethod.SAME_WIFI -> wifi.joinedNetworks > 0 &&
            (settings.homeWifi.ssid.isBlank() || wifi.joinedSsid == null || wifi.joinedSsid == settings.homeWifi.ssid)
        ConnectionMethod.AUTOMATIC, ConnectionMethod.WIFI_DIRECT ->
            wifi.joinedNetworks > 0 || wifi.carHotspotOn == true
    }

    private fun automatic(inputs: Inputs): List<WirelessPath> {
        val hotspot = hotspotUsable(inputs.settings, inputs.wifi)
        val order = buildList {
            if (hotspot && inputs.headUnit && inputs.engine == Engine.CARPLAY) add(WirelessPath.CAR_HOTSPOT)
            // Never on an iPhone's Personal Hotspot ([iphoneHotspotSkipsSameWifi]): Wi-Fi Direct is tried instead.
            if (inputs.engine == Engine.CARPLAY && sameWifiReady(inputs.settings, inputs.wifi) &&
                !iphoneHotspotSkipsSameWifi(inputs.engine, inputs.wifi)) add(WirelessPath.SAME_WIFI)
            if (inputs.wifiDirect) add(WirelessPath.WIFI_DIRECT)
            // No Wi-Fi Direct and no hotspot details: the car hotspot is the way left, so its
            // pre-flight asks for it instead of Wi-Fi Direct failing again (#11).
            if ((hotspot || !inputs.wifiDirect) && WirelessPath.CAR_HOTSPOT !in this) add(WirelessPath.CAR_HOTSPOT)
        }
        // What worked last time for this phone goes first, as long as Automatic would use it.
        val last = inputs.lastWorking
        val ranked = if (last != null && last in order) listOf(last) + (order - last) else order
        return sameWifiBeforeWifiDirect(ranked)
    }

    /**
     * Same Wi-Fi, when Automatic uses it (this screen is on the saved network and it is not an iPhone's
     * hotspot), is tried before Wi-Fi Direct even when Wi-Fi Direct worked last: in the owner's car a
     * network from a third device (an Android phone's hotspot) connected and Wi-Fi Direct did not.
     */
    private fun sameWifiBeforeWifiDirect(paths: List<WirelessPath>): List<WirelessPath> {
        val same = paths.indexOf(WirelessPath.SAME_WIFI)
        val direct = paths.indexOf(WirelessPath.WIFI_DIRECT)
        if (same < 0 || direct < 0 || same < direct) return paths
        return paths.toMutableList().apply { removeAt(same); add(direct, WirelessPath.SAME_WIFI) }
    }

    /**
     * The car's hotspot can be handed to a phone: its name and password are known (typed by the
     * driver, or read from the system where the firmware allows it) and it is not known to be off.
     */
    fun hotspotUsable(settings: UnifiedSettings, wifi: WifiEnvironment): Boolean =
        (settings.carHotspot.isValid() && settings.carHotspot.password.isNotEmpty() && wifi.carHotspotOn != false) ||
            (wifi.systemHotspot != null && wifi.carHotspotOn == true)
}

/** A non-null [fixedOrderNote] pins the complete order and explains each started attempt. */
data class WirelessPathChoice(val paths: List<WirelessPath>, val fixedOrderNote: String? = null)

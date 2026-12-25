package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import com.carlink.core.settings.ConnectionMethod
import com.carlink.core.settings.UnifiedSettings
import com.carlink.core.settings.WifiEnvironment
import com.carlink.core.settings.WirelessPath
import com.carlink.core.settings.isValid

/**
 * Automatic network preference (owner, 2026-12-26): car hotspot, the saved joined
 * shared network, then Wi-Fi Direct. USB arbitration happens in SessionManager.
 * A phone's historical route is diagnostic only in Automatic; manual methods keep their path.
 * The phone head unit server is a transport fallback on an existing network, not a new topology.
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
        /** Saved hotspot can be enabled by the app when off. */
        val canAutoStartHotspot: Boolean = false,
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
        val order = serverBeforeDirect(candidates, inputs)
        val detail = "path choice order=$order reason=cs75-aa-native-bt-refused" +
            " lastWorking=${inputs.lastWorking ?: "none"}" +
            " canProbe=${canProbeHeadUnitServer(inputs.settings, inputs.wifi)}"
        return WirelessPathChoice(order, detail)
    }

    /** The screen is on the saved network; CarPlay also respects a prior iPhone refusal. */
    fun sameWifiReady(settings: UnifiedSettings, wifi: WifiEnvironment, engine: Engine = Engine.CARPLAY): Boolean {
        val saved = settings.homeWifi
        return saved.isValid() && (saved.password.isNotEmpty() || wifi.joinedOpen == true) &&
            wifi.joinedSsid == saved.ssid && (engine != Engine.CARPLAY || !wifi.carPlayRefusedJoined)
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
        val hotspot = hotspotUsable(inputs.settings, inputs.wifi) ||
            (inputs.canAutoStartHotspot && inputs.settings.carHotspot.isValid() &&
                inputs.settings.carHotspot.password.isNotEmpty())
        return buildList {
            if (hotspot) add(WirelessPath.CAR_HOTSPOT)
            if (sameWifiReady(inputs.settings, inputs.wifi, inputs.engine) &&
                !iphoneHotspotSkipsSameWifi(inputs.engine, inputs.wifi)) add(WirelessPath.SAME_WIFI)
            if (inputs.wifiDirect) add(WirelessPath.WIFI_DIRECT)
            if (isEmpty()) add(WirelessPath.CAR_HOTSPOT) // Preflight explains what's missing.
        }
    }

    /** Preserve the proven TCP-only fallback, after the usable preferred topologies but before Direct. */
    internal fun serverBeforeDirect(candidates: List<WirelessPath>, inputs: Inputs): List<WirelessPath> {
        val hotspot = hotspotUsable(inputs.settings, inputs.wifi) ||
            (inputs.canAutoStartHotspot && inputs.settings.carHotspot.isValid() &&
                inputs.settings.carHotspot.password.isNotEmpty())
        val preferred = listOf(WirelessPath.CAR_HOTSPOT, WirelessPath.SAME_WIFI).filter {
            it in candidates && (it != WirelessPath.CAR_HOTSPOT || hotspot)
        }
        return (preferred + WirelessPath.HEADUNIT_SERVER + candidates.filterNot { it in preferred }).distinct()
    }

    internal fun automaticOrderNote(paths: List<WirelessPath>, inputs: Inputs): String =
        "path choice order=$paths reason=owner-automatic-priority lastWorking=${inputs.lastWorking ?: "none"}" +
            " canProbe=${canProbeHeadUnitServer(inputs.settings, inputs.wifi)}"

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

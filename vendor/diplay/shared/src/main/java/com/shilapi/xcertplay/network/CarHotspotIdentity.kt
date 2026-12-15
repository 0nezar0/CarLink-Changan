package com.shilapi.xcertplay.network

// CarLink: new file (see docs/VENDOR_CHANGES.md).

/**
 * CarLink: which AirPlay receiver identity wireless CarPlay advertises (Bonjour `deviceid`, the AirPlay
 * config and iAP2 StartSession 0x4301).
 *
 * Upstream uses the hotspot interface's MAC when it is known. On the car's own hotspot (MANUAL_HOTSPOT)
 * that is the AP MAC. v1.6.5's car-hotspot wrapper (CarHotspotSharedLanManager) left `bssid` unset there, so the
 * saved identity was advertised, the same one shared Wi-Fi uses. This restores that for the car hotspot only;
 * every other backend keeps upstream's choice.
 */
internal object CarHotspotIdentity {
    /** The interface MAC to advertise, or null to advertise the saved identity. */
    fun interfaceIdentity(backend: WirelessHotspotBackend, interfaceBssid: String?): String? =
        if (backend == WirelessHotspotBackend.MANUAL_HOTSPOT) null else interfaceBssid
}

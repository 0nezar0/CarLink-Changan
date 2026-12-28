package com.shilapi.xcertplay.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// CarLink: the car hotspot advertises the saved AirPlay receiver identity, as in v1.6.5.
class CarHotspotIdentityTest {
    private val apMac = "AA:BB:CC:DD:EE:FF"

    @Test fun carHotspotUsesTheSavedIdentityNotTheApMac() {
        assertNull(CarHotspotIdentity.interfaceIdentity(WirelessHotspotBackend.MANUAL_HOTSPOT, apMac))
        assertNull(CarHotspotIdentity.interfaceIdentity(WirelessHotspotBackend.MANUAL_HOTSPOT, null))
    }

    @Test fun otherBackendsKeepTheInterfaceIdentity() {
        for (backend in listOf(
            WirelessHotspotBackend.WIFI_P2P,
            WirelessHotspotBackend.LOCAL_ONLY_HOTSPOT,
            WirelessHotspotBackend.EXISTING_WIFI,
        )) {
            assertEquals(backend.name, apMac, CarHotspotIdentity.interfaceIdentity(backend, apMac))
            assertNull(backend.name, CarHotspotIdentity.interfaceIdentity(backend, null))
        }
    }
}

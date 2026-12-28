package com.carlink.app.diagnostics

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStatusTilesTest {
    @Test fun androidAutoOnTheCarHotspotHidesAudioDecodeTimeAndWifi() {
        val shown = ConnectionStatusTiles.visibility(Engine.ANDROID_AUTO, Transport.WIRELESS, WirelessPath.CAR_HOTSPOT)
        assertFalse(shown.audio)
        assertFalse(shown.decodeLatency)
        assertFalse(shown.wifi)
    }

    @Test fun carPlayOnTheSameWifiKeepsAudioAndWifi() {
        val shown = ConnectionStatusTiles.visibility(Engine.CARPLAY, Transport.WIRELESS, WirelessPath.SAME_WIFI)
        assertTrue(shown.audio)
        assertTrue(shown.decodeLatency)
        assertTrue(shown.wifi)
    }

    @Test fun androidAutoOnAnotherWirelessPathKeepsTheWifiTiles() {
        assertTrue(ConnectionStatusTiles.visibility(Engine.ANDROID_AUTO, Transport.WIRELESS, WirelessPath.HEADUNIT_SERVER).wifi)
    }

    @Test fun usbShowsNoWifiTiles() {
        assertFalse(ConnectionStatusTiles.visibility(Engine.CARPLAY, Transport.USB, null).wifi)
    }

    @Test fun aStaleReadingStopsTheRateTiles() {
        assertTrue(ConnectionStatusTiles.ratesStopped(20_000L))
        assertFalse(ConnectionStatusTiles.ratesStopped(null))
    }
}

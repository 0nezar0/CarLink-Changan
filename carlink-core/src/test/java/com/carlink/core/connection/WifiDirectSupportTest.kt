package com.carlink.core.connection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "This screen has no Wi-Fi Direct" is remembered only for the framework's P2P_UNSUPPORTED answer. */
class WifiDirectSupportTest {
    @Test fun onlyP2pUnsupportedIsRemembered() {
        assertTrue(WifiDirectSupport.provesUnsupported(
            "Could not establish WIFI_P2P hotspot: Wi-Fi P2P createGroup failed: Wi-Fi P2P is unsupported (code=1)"))
    }

    @Test fun passingWifiDirectFailuresAreNeverRemembered() {
        listOf(
            null,
            "Could not establish WIFI_P2P hotspot: Wi-Fi Direct channel selection did not respond",
            "Could not establish WIFI_P2P hotspot: Wi-Fi Direct channel selection did not answer; creating the group without a channel",
            "Could not establish WIFI_P2P hotspot: Wi-Fi P2P createGroup failed: Wi-Fi P2P is busy (code=2)",
            "Could not establish WIFI_P2P hotspot: Wi-Fi P2P createGroup failed: generic error (code=0)",
            "Could not establish WIFI_P2P hotspot: Timed out after 20000ms waiting for Wi-Fi P2P group creation",
            "Could not establish WIFI_P2P hotspot: Wi-Fi Direct did not respond",
        ).forEach { assertFalse(it.toString(), WifiDirectSupport.provesUnsupported(it)) }
    }
}

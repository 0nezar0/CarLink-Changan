package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import com.carlink.core.settings.ConnectionMethod
import com.carlink.core.settings.UnifiedSettings
import com.carlink.core.settings.WifiDetails
import com.carlink.core.settings.WifiEnvironment
import com.carlink.core.settings.WirelessPath.CAR_HOTSPOT
import com.carlink.core.settings.WirelessPath.HEADUNIT_SERVER
import com.carlink.core.settings.WirelessPath.SAME_WIFI
import com.carlink.core.settings.WirelessPath.WIFI_DIRECT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessPolicyTest {
    private val home = WifiDetails("Home", "homepassword")
    private val hotspot = WifiDetails("CarAP", "carpassword")
    private val onHome = WifiEnvironment(1, "Home", carHotspotOn = null, joinedBssid = "AA:BB:CC:DD:EE:FF", joinedInterface = "wlan0")

    private fun paths(engine: Engine, settings: UnifiedSettings, wifi: WifiEnvironment = onHome, headUnit: Boolean = false,
                      last: com.carlink.core.settings.WirelessPath? = null) =
        WirelessPolicy.candidates(WirelessPolicy.Inputs(engine, settings, wifi, headUnit, last))

    @Test fun cs75KeepsPhoneServerFallbackEvenWhenPathMemoryIsForgotten() {
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, null, null)
        val wifi = onHome.copy(joinedNetworks = 0, joinedSsid = null, carHotspotOn = false)
        for (last in listOf(null, HEADUNIT_SERVER, WIFI_DIRECT)) {
            val inputs = WirelessPolicy.Inputs(Engine.ANDROID_AUTO, UnifiedSettings(), wifi, headUnit = true, lastWorking = last)
            val preferred = WirelessPolicy.cs75AaChoice(request, inputs, WirelessPolicy.candidates(inputs),
                HeadUnitQuirks.aaNativeBluetoothRefused(28, "sun8iw17p1", "exdroid")) { true }!!
            assertEquals(listOf(HEADUNIT_SERVER, WIFI_DIRECT), preferred.paths)
            assertEquals("path choice order=[HEADUNIT_SERVER, WIFI_DIRECT] reason=cs75-aa-native-bt-refused lastWorking=${last ?: "none"} canProbe=false",
                preferred.fixedOrderNote)
        }
    }

    @Test fun cs75PriorityPreservesOtherCandidatesInTheirOriginalOrder() {
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, null, null)
        val inputs = WirelessPolicy.Inputs(Engine.ANDROID_AUTO, UnifiedSettings(homeWifi = home, carHotspot = hotspot), onHome, headUnit = true)
        val preferred = WirelessPolicy.cs75AaChoice(request, inputs, listOf(SAME_WIFI, WIFI_DIRECT, CAR_HOTSPOT),
            fingerprintMatches = true) { true }!!
        assertEquals(listOf(CAR_HOTSPOT, SAME_WIFI, HEADUNIT_SERVER, WIFI_DIRECT), preferred.paths)
        assertTrue(preferred.fixedOrderNote!!.endsWith("canProbe=true"))
    }

    @Test fun cs75PriorityDoesNotOverrideManualCarPlayUsbOrRealBlockers() {
        val aa = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, null, null)
        val inputs = WirelessPolicy.Inputs(Engine.ANDROID_AUTO, UnifiedSettings(), onHome, headUnit = true)
        for ((sdk, hw, board) in listOf(Triple(29, "sun8iw17p1", "exdroid"),
            Triple(28, "sun8iw17p2", "exdroid"), Triple(28, "sun8iw17p1", "other"))) {
            assertNull(WirelessPolicy.cs75AaChoice(aa, inputs, listOf(WIFI_DIRECT),
                HeadUnitQuirks.aaNativeBluetoothRefused(sdk, hw, board)) { error("irrelevant preflight") })
        }
        for (method in listOf(ConnectionMethod.CAR_HOTSPOT, ConnectionMethod.SAME_WIFI, ConnectionMethod.WIFI_DIRECT)) {
            assertNull(WirelessPolicy.cs75AaChoice(aa, inputs.copy(settings = UnifiedSettings(connectionMethod = method)),
                listOf(WIFI_DIRECT), true) { error("manual preflight must not change") })
        }
        assertNull(WirelessPolicy.cs75AaChoice(aa.copy(engine = Engine.CARPLAY), inputs.copy(engine = Engine.CARPLAY),
            listOf(SAME_WIFI), true) { error("CarPlay preflight must not change") })
        assertNull(WirelessPolicy.cs75AaChoice(aa.copy(transport = Transport.USB), inputs, listOf(WIFI_DIRECT), true) { true })
        assertNull(WirelessPolicy.cs75AaChoice(aa.copy(selfMode = true), inputs, listOf(WIFI_DIRECT), true) { true })
        assertNull(WirelessPolicy.cs75AaChoice(aa, inputs, listOf(WIFI_DIRECT), true) { false })
    }

    @Test fun automaticPicksReadySharedRouterForAndroidAuto() {
        assertEquals(listOf(SAME_WIFI, WIFI_DIRECT), paths(Engine.ANDROID_AUTO, UnifiedSettings(homeWifi = home)))
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.ANDROID_AUTO, UnifiedSettings(homeWifi = home), onHome.copy(joinedSsid = "Other")))
    }

    @Test fun carPlayTakesTheSavedNetworkThisScreenIsOnBeforeWifiDirect() {
        assertEquals(listOf(SAME_WIFI, WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home)))
        assertEquals("after the car's hotspot", listOf(CAR_HOTSPOT, SAME_WIFI, WIFI_DIRECT),
            paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home, carHotspot = hotspot), headUnit = true))
        assertEquals("owner priority beats path memory", listOf(CAR_HOTSPOT, SAME_WIFI, WIFI_DIRECT),
            paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home, carHotspot = hotspot), headUnit = true, last = SAME_WIFI))
    }

    @Test fun carPlaySkipsASavedNetworkItCannotUse() {
        val s = UnifiedSettings(homeWifi = home)
        assertEquals("not on it", listOf(WIFI_DIRECT), paths(Engine.CARPLAY, s, onHome.copy(joinedSsid = "Other")))
        assertEquals("an iPhone failed on it", listOf(WIFI_DIRECT), paths(Engine.CARPLAY, s, onHome.copy(carPlayRefusedJoined = true)))
        assertEquals("nothing saved", listOf(WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings()))
    }

    @Test fun knownHotspotComesFirstForBothEngines() {
        val s = UnifiedSettings(carHotspot = hotspot)
        assertEquals(listOf(CAR_HOTSPOT, WIFI_DIRECT), paths(Engine.CARPLAY, s, headUnit = true))
        assertEquals(listOf(CAR_HOTSPOT, WIFI_DIRECT), paths(Engine.ANDROID_AUTO, s, headUnit = true))
        assertEquals(listOf(CAR_HOTSPOT, WIFI_DIRECT), paths(Engine.CARPLAY, s, headUnit = false))
    }

    @Test fun hotspotNeedsKnownDetailsAndNotOff() {
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings(carHotspot = hotspot), onHome.copy(carHotspotOn = false), headUnit = true))
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings(carHotspot = WifiDetails("Open", "")), headUnit = true))
        val readable = onHome.copy(carHotspotOn = true, systemHotspot = hotspot)
        assertEquals(listOf(CAR_HOTSPOT, WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings(), readable, headUnit = true))
    }

    @Test fun savedHotspotCanBeFirstWhenTheAppCanEnableIt() {
        val inputs = WirelessPolicy.Inputs(Engine.ANDROID_AUTO, UnifiedSettings(homeWifi = home, carHotspot = hotspot),
            onHome.copy(carHotspotOn = false), headUnit = true, lastWorking = WIFI_DIRECT, canAutoStartHotspot = true)
        assertEquals(listOf(CAR_HOTSPOT, SAME_WIFI, WIFI_DIRECT), WirelessPolicy.candidates(inputs))
        assertEquals(listOf(SAME_WIFI, WIFI_DIRECT), WirelessPolicy.candidates(inputs.copy(canAutoStartHotspot = false)))
    }

    @Test fun noWifiDirectLeavesTheHotspot() {
        // #11: Automatic skips Wi-Fi Direct; without hotspot details the hotspot is still listed,
        // so its pre-flight asks for them instead of Wi-Fi Direct failing again.
        fun noP2p(engine: Engine, s: UnifiedSettings, last: com.carlink.core.settings.WirelessPath? = null) =
            WirelessPolicy.candidates(WirelessPolicy.Inputs(engine, s, onHome, headUnit = true, lastWorking = last, wifiDirect = false))
        Engine.entries.forEach { assertEquals(listOf(CAR_HOTSPOT), noP2p(it, UnifiedSettings())) }
        assertEquals(listOf(CAR_HOTSPOT), noP2p(Engine.CARPLAY, UnifiedSettings(carHotspot = hotspot), last = WIFI_DIRECT))
        // The driver's explicit choice is still honoured.
        assertEquals(listOf(WIFI_DIRECT), noP2p(Engine.CARPLAY, UnifiedSettings(connectionMethod = ConnectionMethod.WIFI_DIRECT)))
    }

    @Test fun pathMemoryDoesNotOverrideOwnerPriority() {
        val s = UnifiedSettings(carHotspot = hotspot)
        assertEquals(listOf(CAR_HOTSPOT, WIFI_DIRECT), paths(Engine.ANDROID_AUTO, s, last = CAR_HOTSPOT))
        // A remembered path Automatic would not use is ignored.
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.ANDROID_AUTO, UnifiedSettings(), last = SAME_WIFI))
    }

    @Test fun explicitMethodsAreHonoured() {
        assertEquals(listOf(SAME_WIFI), paths(Engine.CARPLAY, UnifiedSettings(connectionMethod = ConnectionMethod.SAME_WIFI)))
        assertEquals(listOf(CAR_HOTSPOT), paths(Engine.ANDROID_AUTO, UnifiedSettings(connectionMethod = ConnectionMethod.CAR_HOTSPOT)))
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.CARPLAY, UnifiedSettings(connectionMethod = ConnectionMethod.WIFI_DIRECT)))
    }

    @Test fun retiredChoicesHaveCompatibleReplacements() {
        assertEquals(4, ConnectionMethod.entries.size)
        assertEquals(ConnectionMethod.AUTOMATIC, ConnectionMethod.fromStored("HEADUNIT_SERVER"))
        assertEquals(ConnectionMethod.CAR_HOTSPOT, ConnectionMethod.fromStored("NATIVE_ANDROID_AUTO"))
        ConnectionMethod.entries.forEach { assertEquals(it, ConnectionMethod.fromStored(it.name)) }
    }

    @Test fun directTcpFallbackRequiresAnExistingLocalNetwork() {
        val disconnected = onHome.copy(joinedNetworks = 0, joinedSsid = null, carHotspotOn = false)
        for (method in ConnectionMethod.entries) {
            assertEquals(method.name, false, WirelessPolicy.canProbeHeadUnitServer(
                UnifiedSettings(connectionMethod = method), disconnected))
        }
        val same = UnifiedSettings(connectionMethod = ConnectionMethod.SAME_WIFI, homeWifi = home)
        assertEquals(true, WirelessPolicy.canProbeHeadUnitServer(same, onHome))
        assertEquals(false, WirelessPolicy.canProbeHeadUnitServer(same, onHome.copy(joinedSsid = "Other")))
        val ap = UnifiedSettings(connectionMethod = ConnectionMethod.CAR_HOTSPOT)
        assertEquals(false, WirelessPolicy.canProbeHeadUnitServer(ap, onHome))
        assertEquals(true, WirelessPolicy.canProbeHeadUnitServer(ap, disconnected.copy(carHotspotOn = true)))
    }

    @Test fun carPlayNeverStartsSameWifiOnAnIphoneHotspot() {
        // Owner's car: Same Wi-Fi on the iPhone's own hotspot failed 5 of 5; Wi-Fi Direct is tried instead.
        val onIphone = onHome.copy(joinedIphoneHotspot = true)
        val s = UnifiedSettings(homeWifi = home)
        assertEquals(listOf(WIFI_DIRECT), paths(Engine.CARPLAY, s, onIphone))
        assertEquals("not even when it worked last", listOf(WIFI_DIRECT), paths(Engine.CARPLAY, s, onIphone, last = SAME_WIFI))
        assertEquals("the car's hotspot still comes first", listOf(CAR_HOTSPOT, WIFI_DIRECT),
            paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home, carHotspot = hotspot), onIphone, headUnit = true))
        assertEquals("Same Wi-Fi chosen by hand is the driver's choice",
            listOf(SAME_WIFI), paths(Engine.CARPLAY, s.copy(connectionMethod = ConnectionMethod.SAME_WIFI), onIphone))
        assertEquals("another network keeps Same Wi-Fi", listOf(SAME_WIFI, WIFI_DIRECT), paths(Engine.CARPLAY, s))
    }

    @Test fun carPlayTriesSameWifiBeforeWifiDirectEvenWhenWifiDirectWorkedLast() {
        val s = UnifiedSettings(homeWifi = home)
        assertEquals(listOf(SAME_WIFI, WIFI_DIRECT), paths(Engine.CARPLAY, s, last = WIFI_DIRECT))
        assertEquals("the car's hotspot that worked last still leads", listOf(CAR_HOTSPOT, SAME_WIFI, WIFI_DIRECT),
            paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home, carHotspot = hotspot), headUnit = true, last = CAR_HOTSPOT))
        assertEquals("Wi-Fi Direct stays last", listOf(CAR_HOTSPOT, SAME_WIFI, WIFI_DIRECT),
            paths(Engine.CARPLAY, UnifiedSettings(homeWifi = home, carHotspot = hotspot), headUnit = true, last = WIFI_DIRECT))
        assertEquals("not on the saved network: Wi-Fi Direct as before", listOf(WIFI_DIRECT),
            paths(Engine.CARPLAY, s, onHome.copy(joinedSsid = "Other"), last = WIFI_DIRECT))
    }
}

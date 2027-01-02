package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportLogPrivacyTest {
    private val filter = ExportLogPrivacy(listOf("Offline Wi-Fi Key"))

    @Test fun legacyLocationPhoneAndRoadValuesAreMaskedInSharedSystemLog() {
        assertEquals("Gps Location[****]", filter.redact("Gps Location[gps 24.123,46.456 hAcc=5 elapsed=123]"))
        assertEquals("latitudeDegrees=**** mLongitude=**** latitudeE7=****", filter.redact("latitudeDegrees=24.123 mLongitude=46.456 latitudeE7=241230000"))
        assertEquals("callerNumber=**** state=connected", filter.redact("callerNumber=0551234567 state=connected"))
        assertEquals("mobileNumber=**** state=connected", filter.redact("mobileNumber=٠٥٥١٢٣٤٥٦٧ state=connected"))
        assertEquals("Nav: NextTurnDetail road=**** hasNextTurn=true", filter.redact("Nav: NextTurnDetail road=Example Street hasNextTurn=true"))
        assertEquals("last fix ****", filter.redact("last fix [position]"))
        assertEquals("latency=24.1ms video=1920x720 destination=5277", filter.redact("latency=24.1ms video=1920x720 destination=5277"))
    }

    @Test fun masksBothGpsRepresentationsInSystemTraceWithoutDroppingFrameMetadata() {
        val prefix = "12-09 00:30:12.317  4284 12121 I xcertplay-usb: "
        val sentence = "\$GPGGA,123456.00,2440.0000,N,04642.0000,E,1,08,0.5,10.0,M"
        assertEquals(prefix + "  [0] NMEA: ****", filter.redact(prefix + """  [0] NMEA: "$sentence\r\n""""))
        assertEquals(prefix + "  raw-body=****", filter.redact(prefix + "  raw-body=00 90 00 00 24 47 ... (+120B)"))
        assertEquals(prefix + "  [7] param: ****", filter.redact(prefix + "  [7] param: \"unlabelled private data\""))
        assertEquals(prefix + "GNSS payload ****", filter.redact(prefix + "GNSS payload $sentence"))
        val summary = prefix + "IAP2 TX [wireless-tunnel] 0xfffb LocationInformation frame=150B body=1 params"
        assertEquals(summary, filter.redact(summary))
    }

    @Test fun hidesContactDetailsDeviceIdentifiersAndLinkTokensButKeepsDiagnosticStatus() {
        val input = "name=My Private Device addr=…ABCD email=person@example.org vin=TESTVIN1234567890 token=abcd peer=2001:db8::9876"
        val masked = filter.redact(input)
        assertEquals("name=**** addr=**** email=**** vin=**** token=**** peer=****", masked)
        val timing = "AIRPLAY_TIMING SETUP rtsp://[ip]/390379762414864987 conn+120ms status=200"
        assertEquals("AIRPLAY_TIMING SETUP rtsp://**** conn+120ms status=200", filter.redact(timing))
        assertEquals("Dialed **** then connected", filter.redact("Dialed +966 555 012345 then connected"))
        assertEquals("CarLink connected on SAME_WIFI in 4870 ms #s11", filter.redact("CarLink connected on SAME_WIFI in 4870 ms #s11"))
    }

    @Test fun hidesTheIphoneUsbSerialButKeepsUsbStates() {
        val prefix = "12-11 00:51:08.509  4290 10020 I xcertplay-usb: "
        // Synthetic serial in the iPhone's format, not a real device.
        val line = "iap2 rx=0x4e0e device-transport-identifier bluetooth=**** usb=00001234000ABCDEF0123456; resending 0x5703"
        assertEquals(
            prefix + "iap2 rx=0x4e0e device-transport-identifier bluetooth=**** usb=****; resending 0x5703",
            filter.redact(prefix + line),
        )
        assertEquals("usbTransportIdentifier=****", filter.redact("usbTransportIdentifier=00001234000ABCDEF0123456"))
        assertEquals("device **** attached", filter.redact("device 00001234-000ABCDEF0123456 attached"))
        assertEquals("usb=false wired=true", filter.redact("usb=false wired=true"))
        assertEquals("usb=[identifier]; resending", filter.redact("usb=[identifier]; resending"))
    }

    @Test fun hidesAVehicleIdentificationNumberWhateverFieldCarriesIt() {
        // Synthetic VIN, not a real car.
        assertEquals("FCE: setting system fce_vin_info=****", filter.redact("FCE: setting system fce_vin_info=TESTA2DKR4KA00001"))
        assertEquals("car **** ready", filter.redact("car TESTA2DKR4KA00001 ready"))
        // Letters only, digits only, or another length are not a VIN.
        assertEquals("ABCDEFGHJKLMNPRST", filter.redact("ABCDEFGHJKLMNPRST"))
        assertEquals("count=12345678901234567", filter.redact("count=12345678901234567"))
        assertEquals("A2DKR4KA0000", filter.redact("A2DKR4KA0000"))
    }

    @Test fun literalSecretsAreRemovedEvenWhenNoFieldNameIsPresent() {
        assertEquals("joining **** in 120 ms", filter.redact("joining Offline Wi-Fi Key in 120 ms"))
    }

    @Test fun redactingTwiceIsSafeAndPlainVersionsStayReadable() {
        val source = "lat=24.12345 lon=46.54321 password=\"long example\" build=v2.0.10"
        val masked = filter.redact(source)
        assertFalse(masked.contains("24.12345"))
        assertTrue(masked.endsWith("build=v2.0.10"))
        assertEquals(masked, filter.redact(masked))
    }

    @Test fun theWordSessionInATagOrASentenceIsNotAField() {
        val tag = "12-09 07:26:42.018  4286  4286 I CarLink-Session: start ANDROID_AUTO WIRELESS known=true #s1"
        assertEquals(tag, filter.redact(tag))
        val guidance = "Route guidance this session: 0x5201=0 0x5202=0 source=none navigation_enabled=false"
        assertEquals(guidance, filter.redact(guidance))
    }

    @Test fun aSessionValueIsStillMasked() {
        assertEquals("event ACL_CONNECTED session=****", filter.redact("event ACL_CONNECTED session=abc123"))
        assertEquals("""{"session":****,"state":"up"}""", filter.redact("""{"session":"abc123","state":"up"}"""))
        assertEquals("sessionId=**** rtsp-session: **** AirPlay session=****",
            filter.redact("sessionId=7F3A rtsp-session: 991 AirPlay session=42"))
    }

    @Test fun aSavedPasswordIsMaskedInAnyLetterCase() {
        assertEquals("joining **** and ****", filter.redact("joining OFFLINE WI-FI KEY and offline wi-fi key"))
        assertEquals("psk=****", ExportLogPrivacy(listOf("s3cretPass")).redact("psk=S3CRETPASS"))
        assertEquals("seen ****1", ExportLogPrivacy(listOf("s3cretPass")).redact("seen S3cretPass1"))
    }

    @Test fun aSavedNetworkNameIsMaskedOnlyAsAWholeWord() {
        val names = ExportLogPrivacy(knownPrivateNames = listOf("Home"))
        assertEquals("joined **** at 07:20, HomeScreen shown", names.redact("joined HOME at 07:20, HomeScreen shown"))
        assertEquals("ssid=****", names.redact("ssid=home"))
    }

    @Test fun aSettingStateIsNotHiddenButAValueIs() {
        assertEquals("location=true speed=disabled gps=off", filter.redact("location=true speed=disabled gps=off"))
        assertEquals("location=**** speed=****", filter.redact("location=Riyadh speed=87"))
        assertEquals("audioDevice type=A2DP name=?", filter.redact("audioDevice type=A2DP name=?"))
        assertEquals("audioDevice type=A2DP name=****", filter.redact("audioDevice type=A2DP name=M…e(8)"))
    }

    @Test fun aBracketedHostIsMaskedWhole() {
        assertEquals("host=**** port=7000", filter.redact("host=[fe80::1c2:3%wlan0] port=7000"))
    }

    @Test fun dottedAndDashedSessionKeysAreMasked() {
        assertEquals("rtsp.session=**** ssl-session=**** ssl.session.id=****",
            filter.redact("rtsp.session=991 ssl-session=AB12CD ssl.session.id=EF34"))
    }

    @Test fun masksASubnetWrittenWithAStar() {
        assertEquals("NetworkDiscovery: Scanning subnet: ****", filter.redact("NetworkDiscovery: Scanning subnet: 192.168.43.*"))
        assertEquals("CarLink v2.5.1 trial", filter.redact("CarLink v2.5.1 trial"))
    }
}

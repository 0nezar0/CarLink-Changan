package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionFactsSummaryTest {
    private fun lines(vararg rows: Triple<Long, LogSource, String>): List<LogLine> =
        rows.map { LogLine(it.first, it.second, null, it.third) }.sortedByDescending { it.timeMillis }

    @Test fun androidAutoSessionFromTheCarLogShowsPathStandardAndDecoder() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start ANDROID_AUTO WIRELESS known=true #s5"),
            Triple(2, LogSource.CARLINK, "CarLink: Automatic picture: Android Auto 1080p (panel) 30 fps engine's choice; decoder OMX.allwinner.video.decoder.avc; low-end"),
            Triple(3, LogSource.CARLINK, "CarLink: ANDROID_AUTO starting on HEADUNIT_SERVER (attempt 1) #s5"),
            Triple(4, LogSource.ANDROID_AUTO, "Decoder capability: codec=OMX.allwinner.video.decoder.avc mime=video/avc target=1920x1080@30"),
            Triple(5, LogSource.ANDROID_AUTO, "Configuring decoder: OMX.allwinner.video.decoder.avc for 1920x1080, max-input-size=1530KB"),
            Triple(6, LogSource.CARLINK, "CarLink: ANDROID_AUTO connected on HEADUNIT_SERVER in 4979 ms #s5"),
            Triple(7, LogSource.CARLINK, "CarLink: ANDROID_AUTO stopped in 1379 ms #s5"),
        ))
        assertEquals(
            """
            ==== Last session facts ====
            ANDROID_AUTO #s5 (last session)
              Connection type: HEADUNIT_SERVER
              Wi-Fi standard: unknown (Android 9 does not report the Wi-Fi standard, and no Wi-Fi reading was recorded for this session)
              Video codec: H.264 1920x1080
              Decoder: OMX.allwinner.video.decoder.avc
            """.trimIndent(),
            text,
        )
    }

    @Test fun carPlayUsesItsDecoderLineAndMarksARunningSessionCurrent() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s2"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY starting on CAR_HOTSPOT (attempt 1) #s2"),
            Triple(3, LogSource.CARLINK, "CarLink: CARPLAY connected on CAR_HOTSPOT in 12800 ms #s2"),
            Triple(4, LogSource.CARPLAY, "Video: decoder=OMX.allwinner.video.decoder.hevc mime=video/hevc size=1920x720 operatingRate=30"),
        ))
        assertTrue(text, text.contains("CARPLAY #s2 (current session)"))
        assertTrue(text, text.contains("Connection type: CAR_HOTSPOT\n"))
        assertTrue(text, text.contains("Video codec: HEVC 1920x720"))
        assertTrue(text, text.contains("Decoder: OMX.allwinner.video.decoder.hevc"))
    }

    @Test fun aFailedDirectAttemptThatWentThroughTheHeadUnitServerSaysSo() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start ANDROID_AUTO WIRELESS known=true #s3"),
            Triple(2, LogSource.CARLINK, "CarLink: ANDROID_AUTO starting on WIFI_DIRECT (attempt 1) #s3"),
            Triple(3, LogSource.CARLINK, "CarLink: ANDROID_AUTO: found the phone's head unit server on WIFI_DIRECT; connecting through it #s3"),
            Triple(4, LogSource.CARLINK, "CarLink: ANDROID_AUTO stopped in 100 ms #s3"),
        ))
        assertTrue(text, text.contains("Connection type: WIFI_DIRECT (went through the phone's head unit server)"))
        assertTrue(text, text.contains("Decoder: unknown (no decoder line for this session in the log)"))
    }

    @Test fun withoutAnEngineDecoderLineTheAutomaticPictureDecoderIsMarkedAsSuch() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s1"),
            Triple(2, LogSource.CARLINK, "CarLink: Automatic picture: CarPlay 100%; decoder OMX.allwinner.video.decoder.avc; low-end"),
            Triple(3, LogSource.CARLINK, "CarLink: CARPLAY starting on WIFI_DIRECT (attempt 1) #s1"),
        ))
        assertTrue(text, text.contains("Connection type: WIFI_DIRECT (started, not connected)"))
        assertTrue(text, text.contains("Decoder: OMX.allwinner.video.decoder.avc (Automatic picture choice; no decoder line from the engine)"))
    }

    private fun wifiLine(text: String) = text.lines().first { it.trimStart().startsWith("Wi-Fi standard:") }.trim()

    @Test fun sameWifiShowsTheRecordedStationFactsAndKeepsTheCodecLine() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s4"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY connected on SAME_WIFI in 3000 ms #s4"),
            Triple(3, LogSource.CARLINK, "CarLink: Wi-Fi facts CARPLAY #s4 path=SAME_WIFI sdk=28 role=station freq=5180 link=433"),
            Triple(4, LogSource.CARPLAY, "Video: decoder=OMX.allwinner.video.decoder.avc mime=video/avc size=1920x720"),
            Triple(5, LogSource.CARLINK, "CarLink: CARPLAY stopped in 10 ms #s4"),
        ))
        assertEquals("Wi-Fi standard: likely Wi-Fi 5 or 6 (5 GHz, 5180 MHz, 433 Mbps); Android 9 does not report the Wi-Fi standard", wifiLine(text))
        assertTrue(text, text.contains("Video codec: H.264 1920x720"))
    }

    @Test fun anAdvertisedHtAccessPointIsNamedAsAdvertisedNotAsTheLink() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start ANDROID_AUTO WIRELESS known=true #s6"),
            Triple(2, LogSource.CARLINK, "CarLink: ANDROID_AUTO connected on SAME_WIFI in 3000 ms #s6"),
            Triple(3, LogSource.CARLINK, "CarLink: Wi-Fi facts ANDROID_AUTO #s6 path=SAME_WIFI sdk=28 role=station freq=2437 link=72 scan=ht/40"),
        ))
        assertEquals("Wi-Fi standard: access point advertises Wi-Fi 4 (802.11n) (2.4 GHz, 2437 MHz, 72 Mbps, 40 MHz wide); Android 9 does not report the Wi-Fi standard for the link itself", wifiLine(text))
    }

    @Test fun androidElevenReportsTheRealStandard() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s7"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY connected on SAME_WIFI in 3000 ms #s7"),
            Triple(3, LogSource.CARLINK, "CarLink: Wi-Fi facts CARPLAY #s7 path=SAME_WIFI sdk=30 role=station freq=5180 link=600 standard=6"),
        ))
        assertEquals("Wi-Fi standard: Wi-Fi 6 (802.11ax) (reported by Android)", wifiLine(text))
    }

    @Test fun carPlayHotspotShowsTheLoggedBandButNotAGuessedStandard() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s8"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY connected on CAR_HOTSPOT in 3000 ms #s8"),
            Triple(3, LogSource.CARPLAY, "wireless hotspot backend=Manual hotspot iface=wlan1 family=IPv4 band=5 GHz channel=149 frequency=5745MHz"),
        ))
        assertEquals("Wi-Fi standard: unknown (5 GHz, 5745 MHz; the car is the access point, and Android 9 does not report its Wi-Fi standard)", wifiLine(text))
    }

    @Test fun aRequestedDirectChannelIsNotPresentedAsTheActualOne() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY WIRELESS known=true #s9"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY connected on WIFI_DIRECT in 3000 ms #s9"),
            Triple(3, LogSource.CARPLAY, "Wi-Fi P2P ready mode=FIXED band=5 GHz channel=36 frequencyMHz=5180 verified=false"),
        ))
        assertEquals("Wi-Fi standard: unknown (only the requested channel was logged (5 GHz, 5180 MHz), not the actual one; the car is the Wi-Fi Direct group owner, and Android 9 does not report the group's Wi-Fi standard)", wifiLine(text))
    }

    @Test fun usbHasNoWifiStandard() {
        val text = SessionFactsSummary.summarize(lines(
            Triple(1, LogSource.CARLINK, "CarLink: start CARPLAY USB known=true #s1"),
            Triple(2, LogSource.CARLINK, "CarLink: CARPLAY connected on USB in 3000 ms #s1"),
        ))
        assertEquals("Wi-Fi standard: not applicable (USB)", wifiLine(text))
    }

    @Test fun noSessionIsSaidPlainly() {
        assertEquals("==== Last session facts ====\nNo session recorded in this log.", SessionFactsSummary.summarize(emptyList()))
    }
}

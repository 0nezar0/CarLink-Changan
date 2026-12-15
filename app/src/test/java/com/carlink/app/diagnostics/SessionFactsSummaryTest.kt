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
              Standard: H.264 1920x1080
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
        assertTrue(text, text.contains("Standard: HEVC 1920x720"))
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

    @Test fun noSessionIsSaidPlainly() {
        assertEquals("==== Last session facts ====\nNo session recorded in this log.", SessionFactsSummary.summarize(emptyList()))
    }
}

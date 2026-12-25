package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10186 and 10196: the box sessions in the exported log's summary (car logs 2026-12-22 and 2026-12-24).
class BoxSessionSummaryTest {
    private fun line(t: Long, text: String) = LogLine(t, LogSource.CARLINK, null, text)

    @Test fun theCarLogsIphoneSessionIsSummarized() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1_000, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2_100, "AutoKit: CarPlayBox: box version 2025.02.25.1521CAY"),
            line(15_700, "AutoKit: CarPlayBox: phone type=3"),
            line(19_200, "AutoKit: CarPlayBox: RX connection phase=8"),
            line(19_200, "AutoKit: CarPlayBox: video 1920x720 codec=AVC"),
            line(19_300, "AutoKit: decoder name=OMX.allwinner.video.decoder.avc"),
            line(19_500, "AutoKit: CarPlayBox: keyframe requested (input busy, dropped 1)"),
            line(19_750, "AutoKit: first video frame rendered"),
        ))
        assertEquals("""
            AUTOKIT box 1314:1521
              Box version: 2025.02.25.1521CAY
              Box sessions in this log: 1 (Android Auto 0, CarPlay 1, no phone 0)
              Newest session: CarPlay (iPhone), still running at export
            CARPLAY through the box (current session)
              Connection type: the box on USB; the phone wireless to the box
              Video codec: H.264 1920x720
              Decoder: OMX.allwinner.video.decoder.avc
              First picture: 18.8 s after the session start
              iPhone refusals (phase 13): 0 this session, 0 in the log
              Full frame asked (at most once a second): after a dropped frame 1, while the picture waited 0
              Ended: still running at export
        """.trimIndent(), text)
    }

    /** The evening's car log: Android Auto through the box, then CarPlay; a reconnect writes only phoneType=. */
    @Test fun eachPhoneTypeGetsItsNewestSession() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2, "AutoKit: CarPlayBox: phone type=5"),
            line(3, "AutoKit: CarPlayBox: video 1920x1080 codec=AVC"),
            line(4, "AutoKit: CarPlayBox: link lost (user exit)"),
            line(10, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(11, "AutoKit: android-auto-fill source=1920x1080 phoneType=5 (remembered) screen=1920x720 view=1920x1080"),
            line(12, "AutoKit: CarPlayBox: video 1920x1080 codec=AVC"),
            line(13, "AutoKit: CarPlayBox: link lost (USB write failed)"),
            line(20, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(21, "AutoKit: CarPlayBox: link lost (user exit)"),
            line(30, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(31, "AutoKit: CarPlayBox: phone type=3"),
            line(32, "AutoKit: CarPlayBox: video 1920x720 codec=AVC"),
        ))!!
        assertTrue(text.contains("Box sessions in this log: 4 (Android Auto 2, CarPlay 1, no phone 1)"))
        assertTrue(text.contains("Newest session: CarPlay (iPhone), still running at export"))
        assertTrue(text.contains("ANDROID_AUTO through the box (last session)\n  Connection type: the box on USB; the phone wireless to the box\n  Video codec: H.264 1920x1080"))
        assertTrue(text.contains("  Ended: USB write failed\nCARPLAY through the box (current session)"))
        assertTrue(text.contains("Decoder: unknown (no decoder name line for this session in the log)"))
        assertTrue(text.endsWith("Ended: still running at export"))
        // The refusals belong to CarPlay only.
        assertEquals(1, Regex("iPhone refusals").findAll(text).count())
    }

    @Test fun refusalsAndTheEndAreCounted() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2, "AutoKit: CarPlayBox: phone type=3"),
            line(3, "AutoKit: CarPlayBox: RX connection phase=13"),
            line(4, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(5, "AutoKit: CarPlayBox: phone type=3"),
            line(6, "AutoKit: CarPlayBox: RX connection phase=13"),
            line(7, "AutoKit: CarPlayBox: link lost (user exit)"),
        ))!!
        assertTrue(text.contains("Box sessions in this log: 2 (Android Auto 0, CarPlay 2, no phone 0)"))
        assertTrue(text.contains("iPhone refusals (phase 13): 1 this session, 2 in the log"))
        assertTrue(text.contains("First picture: none in this session"))
        assertTrue(text.contains("Newest session: CarPlay (iPhone), ended (user exit)"))
        assertTrue(text.contains("CARPLAY through the box (last session)"))
        assertTrue(text.endsWith("Ended: user exit"))
    }

    @Test fun aSessionWithNoPhoneHasNoPhoneEntry() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2, "AutoKit: CarPlayBox: link lost (user exit)"),
        ))!!
        assertTrue(text.contains("Newest session: no phone yet, ended (user exit)"))
        assertFalse(text.contains("through the box"))
    }

    @Test fun noBoxSessionGivesNothing() = assertNull(BoxSessionSummary.summarize(listOf(line(1, "CarLink: process started"))))

    /** CarLink 10201: the box's pictures a second, from its meter lines of that session only. */
    @Test fun thePictureCountIsSummedPerSession() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2, "AutoKit: CarPlayBox: phone type=5"),
            line(5_000, "AutoKit: video window=5000ms received=100 shown=90 dropped=5 held=0 hidden=0"),
            line(10_000, "AutoKit: video window=5000ms received=120 shown=110 dropped=3 held=0 hidden=4"),
            line(20_000, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(20_001, "AutoKit: CarPlayBox: phone type=3"),
            line(25_000, "AutoKit: video window=5000ms received=150 shown=148 dropped=0 held=2 hidden=0"),
        ))!!
        assertTrue(text, text.contains("ANDROID_AUTO through the box (last session)"))
        assertTrue(text, text.contains("  Picture from the box: 20.0 frames a second shown on average, 22.0 received, 8 dropped, 0 held, 4 while hidden, over 10 s\n"))
        assertTrue(text, text.contains("  Picture from the box: 29.6 frames a second shown on average, 30.0 received, 0 dropped, 2 held, 0 while hidden, over 5 s\n"))
    }

    @Test fun noMeterLineMeansNoPictureCount() {
        val text = BoxSessionSummary.summarize(listOf(line(1, "AutoKit: CarPlayBox: session start on 1314:1521"), line(2, "AutoKit: CarPlayBox: phone type=3")))!!
        assertFalse(text, text.contains("Picture from the box"))
    }
}

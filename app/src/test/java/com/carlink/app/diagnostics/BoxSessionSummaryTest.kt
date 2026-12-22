package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// CarLink 10186: the box session in the exported log's summary (car log 2026-12-22 23:31).
class BoxSessionSummaryTest {
    private fun line(t: Long, text: String) = LogLine(t, LogSource.CARLINK, null, text)

    @Test fun theCarLogsIphoneSessionIsSummarized() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1_000, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2_100, "AutoKit: CarPlayBox: box version 2025.02.25.1521CAY"),
            line(15_700, "AutoKit: CarPlayBox: phone type=3"),
            line(19_200, "AutoKit: CarPlayBox: RX connection phase=8"),
            line(19_200, "AutoKit: CarPlayBox: video 1920x720 codec=AVC"),
            line(19_500, "AutoKit: CarPlayBox: keyframe requested (input busy, dropped 1)"),
            line(19_750, "AutoKit: first video frame rendered"),
        ))
        assertEquals("""
            AUTOKIT box (current session)
              Box sessions in this log: 1
              Phone: CarPlay (iPhone)
              Box version: 2025.02.25.1521CAY
              Video codec: H.264 1920x720
              First picture: 18.8 s after the session start
              iPhone refusals (phase 13): 0 this session, 0 in the log
              Full frame asked (at most once a second): after a dropped frame 1, while the picture waited 0
              Ended: still running at export
        """.trimIndent(), text)
    }

    @Test fun refusalsAndTheEndAreCounted() {
        val text = BoxSessionSummary.summarize(listOf(
            line(1, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(2, "AutoKit: CarPlayBox: RX connection phase=13"),
            line(3, "AutoKit: CarPlayBox: session start on 1314:1521"),
            line(4, "AutoKit: CarPlayBox: RX connection phase=13"),
            line(5, "AutoKit: CarPlayBox: link lost (user exit)"),
        ))!!
        assert(text.contains("Box sessions in this log: 2"))
        assert(text.contains("iPhone refusals (phase 13): 1 this session, 2 in the log"))
        assert(text.contains("First picture: none in this session"))
        assert(text.endsWith("Ended: user exit"))
        assert(text.startsWith("AUTOKIT box (last session)"))
    }

    @Test fun noBoxSessionGivesNothing() = assertNull(BoxSessionSummary.summarize(listOf(line(1, "CarLink: process started"))))
}

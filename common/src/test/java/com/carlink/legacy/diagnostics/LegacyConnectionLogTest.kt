package com.carlink.legacy.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class LegacyConnectionLogTest {
    private fun at(text: String) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).parse(text)!!.time

    @Test
    fun carPlayLinesGetTheirDateFromTheHeaderAndMoveOnPastMidnight() {
        val lines = LegacyConnectionLog.parseCarPlay(listOf("DiPlay log started 2026-12-28 23:59:50.000 pid=1",
            "23:59:58.500  session up", "00:00:03.000  AirPlay timeout, retrying"), 0)
        assertEquals(listOf(at("2026-12-28 23:59:58.500"), at("2026-12-29 00:00:03.000")), lines.map { it.timeMillis })
        assertEquals(listOf(null, 'W'), lines.map { it.level })
    }

    @Test
    fun withoutTheHeaderTheLastLineIsAsOldAsTheFile() {
        val lines = LegacyConnectionLog.parseCarPlay(listOf("23:59:58.500  a", "00:00:03.000  b"), at("2026-12-29 00:00:04.000"))
        assertEquals(listOf(at("2026-12-28 23:59:58.500"), at("2026-12-29 00:00:03.000")), lines.map { it.timeMillis })
    }

    @Test
    fun androidAutoLinesKeepTheirLevelAndLoseTheThreadNumber() {
        val line = LegacyConnectionLog.parseAndroidAuto(listOf("1798500000000 [5] [12] Read error", "garbage")).single()
        assertEquals(LogLine(1798500000000, LogSource.ANDROID_AUTO, 'W', "Read error"), line)
    }

    private fun carPlay(time: Long, text: String) = LogLine(time, LogSource.CARPLAY, null, text)

    @Test
    fun carPlayFiguresAreThoseOfThisSessionsMainPicture() {
        val now = 1_000_000L
        val log = listOf(
            carPlay(now - 1_000, "video stats stream=111 rx=9.0fps shown=9.0fps maxGap=1ms kbps=10 recoveries=0"),
            carPlay(now - 2_000, "video stats rx=29.6fps shown=29.4fps maxGap=40ms kbps=4200 recoveries=0 touch2frame avg=-1ms max=0ms n=0 touchSendMax=0ms decode p50=12ms p90=20ms late=2"),
            carPlay(now - 7_000, "video stats rx=30.0fps shown=30.0fps maxGap=40ms kbps=4000 recoveries=0 decode p50=11ms p90=20ms late=1"),
            carPlay(now - 9_000, "decoder=OMX.allwinner.video.decoder.avc mime=video/avc size=1024x600"),
            carPlay(now - 90_000, "video stats rx=5.0fps shown=5.0fps kbps=1 late=50"),
        )
        val figures = LegacyConnectionLog.figures(log, androidAuto = false, since = now - 60_000, now = now)!!
        assertEquals(LinkFigures(now - 2_000, 30, "OMX.allwinner.video.decoder.avc", "H.264", 0, 3, 12, 4200), figures)
        assertFalse(figures.stopped(now))
        assertTrue(figures.stopped(now + 20_000))
        assertNull(LegacyConnectionLog.figures(log, androidAuto = true, since = null, now = now))
    }

    @Test
    fun androidAutoFiguresComeFromTheReceiversThroughputLines() {
        fun line(t: Long, dropped: Int) = LogLine(t, LogSource.ANDROID_AUTO, 'I',
            "Throughput over 5003ms: rendered=149 (29fps), fed=150 (30fps), dropped=$dropped, skipped=0, inputWait=3ms, codec=OMX.google.hevc.decoder")
        assertEquals(LinkFigures(9_000, 30, "OMX.google.hevc.decoder", "HEVC", 5, null, null, null),
            LegacyConnectionLog.figures(listOf(line(9_000, 1), line(4_000, 4)), androidAuto = true, since = 0, now = 10_000))
    }

    @Test
    fun ownersNamesAreHiddenAndALongReportKeepsBothEnds() {
        assertEquals("[phone] connected to iPhone", LegacyConnectionLog.hide("Sara's Phone connected to iPhone", listOf("Sara's Phone", "iPhone", "")))
        val clip = LegacyConnectionLog.clip("head" + "x".repeat(400_000) + "tail")
        assertTrue(clip.startsWith("head") && clip.endsWith("tail") && clip.length < 301_000)
    }
}

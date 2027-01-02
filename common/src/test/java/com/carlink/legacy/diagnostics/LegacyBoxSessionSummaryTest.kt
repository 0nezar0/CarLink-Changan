package com.carlink.legacy.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyBoxSessionSummaryTest {
    @Test
    fun returnsEmptyWhenNoBoxSessionsPresent() {
        val lines = listOf(
            LogLine(1_000L, LogSource.CARLINK, null, "Connect: android auto start wireless=true path=WIFI_DIRECT usb=false aiBox=false"),
            LogLine(2_000L, LogSource.CARPLAY, 'I', "video stats fps=30"),
        )
        assertTrue(LegacyBoxSessionSummary.summarize(lines).isEmpty())
    }

    @Test
    fun summarizesAutoKitSessionWithVideoMeter() {
        val lines = listOf(
            LogLine(10_000L, LogSource.CARLINK, null, "AutoKit: session start on /dev/bus/usb/001/002"),
            LogLine(11_000L, LogSource.CARLINK, null, "AutoKit: TX open 1920x720 fps=30"),
            LogLine(11_500L, LogSource.CARLINK, null, "AutoKit: TX screen dpi 100"),
            LogLine(12_000L, LogSource.CARLINK, null, "AutoKit: phone type=5"),
            LogLine(13_000L, LogSource.CARLINK, null, "AutoKit: video 1920x1080 codec=AVC"),
            LogLine(18_000L, LogSource.CARLINK, null, "AutoKit: video window=5000ms received=150 shown=148 dropped=2 held=0 hidden=0"),
            LogLine(25_000L, LogSource.CARLINK, null, "AutoKit: link lost (USB detached)"),
        )
        val summary = LegacyBoxSessionSummary.summarize(lines)
        assertEquals(2, summary.size)
        assertTrue(summary[0].contains("Android Auto"))
        assertTrue(summary[0].contains("1920x1080 H.264"))
        assertTrue(summary[0].contains("dpi=100"))
        assertTrue(summary[0].contains("USB detached"))
        assertTrue(summary[1].contains("29.6 fps shown"))
        assertTrue(summary[1].contains("dropped=2"))
    }

    @Test
    fun summarizesAiBoxAndroidAutoSession() {
        val lines = listOf(
            LogLine(10_000L, LogSource.CARLINK, null, "Connect: android auto start wireless=false path=WIFI_DIRECT usb=true aiBox=true"),
            LogLine(15_000L, LogSource.ANDROID_AUTO, 'I', "Throughput over 5s: fed=150 (30fps), dropped=1, codec=OMX.h264"),
            LogLine(20_000L, LogSource.ANDROID_AUTO, 'I', "Throughput over 5s: fed=140 (28fps), dropped=0, codec=OMX.h264"),
        )
        val summary = LegacyBoxSessionSummary.summarize(lines)
        assertEquals(1, summary.size)
        assertTrue(summary[0].contains("AI Box"))
        assertTrue(summary[0].contains("OMX.h264"))
        assertTrue(summary[0].contains("29.0 fps"))
        assertTrue(summary[0].contains("dropped=1"))
    }
}

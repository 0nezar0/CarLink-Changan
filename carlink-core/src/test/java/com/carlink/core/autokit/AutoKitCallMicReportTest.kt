package com.carlink.core.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10177: on AutoKit calls the caller did not hear the driver (car log 2026-12-21).
// Diagnostic only: what the microphone sends between the box's record start and stop.
class AutoKitCallMicReportTest {
    private fun pcm(sample: Int, samples: Int = 320) = ByteArray(samples * 2).also {
        for (i in 0 until samples) { it[2 * i] = (sample and 0xFF).toByte(); it[2 * i + 1] = (sample shr 8).toByte() }
    }

    @Test fun nothingIsReportedOutsideACall() {
        val r = AutoKitCallMicReport()
        assertNull(r.frame(pcm(1000), 640, true, 10_000))
        assertNull(r.stop(10_000))
    }

    @Test fun theStartLineSaysWhetherTheMicrophoneRuns() {
        assertTrue(AutoKitCallMicReport().start(0, micOn = false).contains("microphone OFF"))
        assertTrue(AutoKitCallMicReport().start(0, micOn = true).contains("microphone on"))
    }

    @Test fun aWindowReportsFramesAndLevel() {
        val r = AutoKitCallMicReport(everyMs = 5_000)
        r.start(0, micOn = true)
        assertNull(r.frame(pcm(16384), 640, true, 20))
        assertNull(r.frame(pcm(16384), 640, false, 40))
        val line = r.frame(pcm(-16384), 640, true, 5_000)!!
        assertEquals("call microphone: 5s sent=2 skipped=1 level rms=-6dBFS peak=-6dBFS", line)
        assertEquals("call microphone: record stop after 6s, sent=2 skipped=1", r.stop(6_000))
    }

    @Test fun silenceReadsAsMinusInfinity() {
        val r = AutoKitCallMicReport(everyMs = 0)
        r.start(0, micOn = true)
        assertTrue(r.frame(pcm(0), 640, true, 1)!!.endsWith("rms=-infdBFS peak=-infdBFS"))
    }
}

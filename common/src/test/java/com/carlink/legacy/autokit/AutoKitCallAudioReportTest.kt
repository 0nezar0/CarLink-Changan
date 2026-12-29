package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10177: on AutoKit calls neither side heard the other (owner's report, car log 2026-12-21).
// Diagnostic only: both directions between the box's record start and stop.
class AutoKitCallAudioReportTest {
    private fun pcm(sample: Int, samples: Int = 320) = ByteArray(samples * 2).also {
        for (i in 0 until samples) { it[2 * i] = (sample and 0xFF).toByte(); it[2 * i + 1] = (sample shr 8).toByte() }
    }

    @Test fun nothingIsReportedOutsideACall() {
        val r = AutoKitCallAudioReport()
        assertNull(r.mic(pcm(1000), 640, true, 10_000))
        assertNull(r.heard("AUDIO 8000Hz/1", pcm(1000), 0, 640, 640, 10_000))
        assertNull(r.stop(10_000, "box command 2"))
    }

    @Test fun theStartLineSaysWhetherTheMicrophoneRuns() {
        assertTrue(AutoKitCallAudioReport().start(0, false, "box command 1")!!.contains("microphone OFF"))
        assertTrue(AutoKitCallAudioReport().start(0, true, "box command 1")!!.contains("microphone on"))
    }

    @Test fun aSecondStartDoesNotRestartTheReport() {
        val r = AutoKitCallAudioReport()
        r.start(0, true, "audio command 4")
        assertNull(r.start(100, true, "box command 1"))
    }

    @Test fun aWindowReportsBothDirections() {
        val r = AutoKitCallAudioReport(everyMs = 5_000)
        r.start(0, true, "box command 1")
        assertNull(r.mic(pcm(16384), 640, true, 20))
        assertNull(r.mic(pcm(16384), 640, false, 40))
        assertNull(r.heard("AUDIO 8000Hz/1", pcm(0, 330), 20, 640, -1, 60))
        assertNull(r.heard("AUDIO 8000Hz/1", pcm(0, 330), 20, 640, 300, 80))
        val line = r.mic(pcm(-16384), 640, true, 5_000)!!
        assertEquals("call audio: 5s mic sent=2 skipped=1 rms=-6dBFS peak=-6dBFS | box AUDIO 8000Hz/1 frames=2 " +
            "notPlayed=1 partlyPlayed=1 rms=-infdBFS peak=-infdBFS", line)
        assertEquals("call audio: stop (box command 2) after 6s, mic sent=2 skipped=1 | box AUDIO 8000Hz/1 frames=2 " +
            "notPlayed=1 partlyPlayed=1", r.stop(6_000, "box command 2"))
    }
}

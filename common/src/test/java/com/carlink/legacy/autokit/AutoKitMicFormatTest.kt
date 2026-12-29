package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

// CarLink 10178: at a call the box asked for the microphone at 8000Hz (audio command 3, decodeType 3)
// while CarLink sent 16000Hz, and the caller heard nothing (car log 2026-12-21, 10177).
class AutoKitMicFormatTest {
    private fun pcm(vararg samples: Int) = ByteArray(samples.size * 2).also {
        samples.forEachIndexed { i, s -> it[2 * i] = (s and 0xFF).toByte(); it[2 * i + 1] = (s shr 8).toByte() }
    }
    private fun samples(f: AutoKitMicFormat.Frame) = IntArray(f.length / 2) {
        ((f.pcm[2 * it + 1].toInt() shl 8) or (f.pcm[2 * it].toInt() and 0xFF)).toShort().toInt()
    }

    @Test fun startsAt16kAndPassesFramesUnchanged() {
        val m = AutoKitMicFormat()
        val input = pcm(1, 2, 3, 4)
        val f = m.convert(input, input.size)
        assertSame(input, f.pcm)
        assertEquals(CarPlayBoxMessages.DECODE_TYPE_MIC, f.decodeType)
    }

    @Test fun aCallInputConfigHalvesTheRate() {
        val m = AutoKitMicFormat()
        assertTrue(m.inputConfig(3))
        val f = m.convert(pcm(400, 400, 400, 400, -800, -800), 12)
        assertEquals(3, f.decodeType)
        assertEquals(6, f.length)
        // [1 2 1]/4 with the sample before the first pair taken as 0
        assertEquals(listOf(300, 400, -500), samples(f).toList())
    }

    @Test fun theFilterCarriesAcrossFrames() {
        val m = AutoKitMicFormat()
        m.inputConfig(3)
        m.convert(pcm(0, 800), 4)
        assertEquals(listOf(200), samples(m.convert(pcm(0, 0), 4)).toList())
    }

    @Test fun callStopGoesBackTo16k() {
        val m = AutoKitMicFormat()
        m.inputConfig(3)
        assertTrue(m.reset())
        assertFalse(m.reset())
        assertEquals(CarPlayBoxMessages.DECODE_TYPE_MIC, m.decodeType)
    }

    @Test fun unknownInputConfigsAreIgnored() {
        val m = AutoKitMicFormat()
        assertFalse(m.inputConfig(4))
        assertFalse(m.inputConfig(5))
        assertEquals(CarPlayBoxMessages.DECODE_TYPE_MIC, m.decodeType)
    }

    @Test fun theFrameHeaderCarriesTheFormat() {
        val frame = CarPlayBoxMessages.micAudio(pcm(1, 2), 4, 3)
        val payload = ByteBuffer.wrap(frame, frame.size - 16, 16).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(3, payload.getInt())
    }
}

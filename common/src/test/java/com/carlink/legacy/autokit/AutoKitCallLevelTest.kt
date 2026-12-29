package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10179: the caller was a bit quiet through the box, and the Calls level did not reach it
// (owner, in the car on 10178).
class AutoKitCallLevelTest {
    private fun pcm(vararg samples: Int) = ByteArray(samples.size * 2).also {
        samples.forEachIndexed { i, s -> it[2 * i] = (s and 0xFF).toByte(); it[2 * i + 1] = (s shr 8).toByte() }
    }
    private fun sample(b: ByteArray, i: Int) = ((b[2 * i + 1].toInt() shl 8) or (b[2 * i].toInt() and 0xFF)).toShort().toInt()

    @Test fun callSoundIsRaised() {
        val b = pcm(1000, -1000)
        assertTrue(AutoKitCallLevel(6).apply(3, b, 0, 4))
        assertEquals(1995, sample(b, 0))
        assertEquals(-1995, sample(b, 1))
    }

    @Test fun otherStreamsAreLeftAlone() {
        val b = pcm(1000)
        assertFalse(AutoKitCallLevel(6).apply(4, b, 0, 2))
        assertFalse(AutoKitCallLevel(6).apply(5, b, 0, 2))
        assertEquals(1000, sample(b, 0))
    }

    @Test fun zeroDecibelsChangesNothing() {
        val b = pcm(1000)
        assertFalse(AutoKitCallLevel(0).apply(3, b, 0, 2))
        assertEquals(1000, sample(b, 0))
    }
}

package com.carlink.legacy.autokit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10184: the microphone goes to the box only while it records, except for Android Auto.
class AutoKitMicGateTest {
    @Test fun androidAutoAlwaysSends() {
        assertTrue(AutoKitMicGate().sends(5))
    }

    @Test fun iPhoneAndNoPhoneOnlyWhileRecording() {
        val g = AutoKitMicGate()
        assertFalse(g.sends(3))
        assertFalse(g.sends(null))
        g.recordStart()
        assertTrue(g.sends(3))
        assertTrue(g.sends(null))
        g.recordStop()
        assertFalse(g.sends(3))
        g.recordStart(); g.reset()
        assertFalse(g.sends(3))
    }
}

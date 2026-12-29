package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CarLink 10203: the AutoKit box's 5 s picture count. */
class AutoKitVideoMeterTest {
    @Test fun oneLinePerWindowThenTheCountsStartAgain() {
        val m = AutoKitVideoMeter()
        assertNull(m.take(1_000)) // the first frame starts the window
        repeat(150) { m.received() }
        repeat(147) { m.shown() }
        m.dropped(); m.held(); m.hidden()
        assertNull(m.take(5_999))
        assertEquals("video window=5003ms received=150 shown=147 dropped=1 held=1 hidden=1", m.take(6_003))
        m.received()
        assertEquals("video window=5000ms received=1 shown=0 dropped=0 held=0 hidden=0", m.take(11_003))
    }

    @Test fun noLineBeforeTheWindowEnds() {
        val m = AutoKitVideoMeter(windowMs = 5_000)
        assertNull(m.take(0))
        m.received()
        assertNull(m.take(4_999))
    }
}

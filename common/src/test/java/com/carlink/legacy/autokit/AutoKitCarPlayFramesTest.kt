package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Test

// CarLink 10181: a picture request every 5 s for CarPlay only, as node-carplay does.
class AutoKitCarPlayFramesTest {
    @Test fun carPlayAsksEveryFiveSeconds() {
        val f = AutoKitCarPlayFrames()
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(3, true, 0))
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(3, true, 4_999))
        assertEquals(AutoKitCarPlayFrames.Due.FIRST, f.due(3, true, 5_000))
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(3, true, 9_000))
        assertEquals(AutoKitCarPlayFrames.Due.AGAIN, f.due(3, true, 10_000))
    }

    @Test fun androidAutoAndADisconnectedPhoneGetNone() {
        val f = AutoKitCarPlayFrames()
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(5, true, 0))
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(5, true, 60_000))
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(3, false, 60_000))
    }

    @Test fun aNewPlugStartsAgain() {
        val f = AutoKitCarPlayFrames()
        f.due(3, true, 0); f.due(3, true, 5_000)
        f.due(3, false, 6_000)
        assertEquals(AutoKitCarPlayFrames.Due.NO, f.due(3, true, 7_000))
        assertEquals(AutoKitCarPlayFrames.Due.FIRST, f.due(3, true, 12_000))
    }
}

package com.carlink.app.switcher

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelKeyTraceTest {
    @Test fun aLineSaysWhatTheCarSentAndToWhom() {
        assertEquals(
            "key KEYCODE_MEDIA_NEXT down repeat=0 scan=163 device=3 (fce-keys) source=0x101 front=com.carlink.app music=true",
            WheelKeyTrace.describe("KEYCODE_MEDIA_NEXT", down = true, repeat = 0, scanCode = 163, deviceId = 3,
                deviceName = "fce-keys", source = 0x101, front = "com.carlink.app", musicActive = true),
        )
    }

    @Test fun unknownValuesAreMarkedNotGuessed() {
        assertEquals(
            "key KEYCODE_MEDIA_PLAY up repeat=0 scan=0 device=-1 source=0x0 front=? music=?",
            WheelKeyTrace.describe("KEYCODE_MEDIA_PLAY", down = false, repeat = 0, scanCode = 0, deviceId = -1,
                deviceName = null, source = 0, front = null, musicActive = null),
        )
    }

    @Test fun onlyDownAndUpAreTraced() {
        assertTrue(WheelKeyTrace.traced(KeyEvent.ACTION_DOWN))
        assertTrue(WheelKeyTrace.traced(KeyEvent.ACTION_UP))
        @Suppress("DEPRECATION")
        assertFalse(WheelKeyTrace.traced(KeyEvent.ACTION_MULTIPLE))
    }

    @Test fun carLinksLogKeepsPressesNotRepeats() {
        assertTrue(WheelKeyTrace.kept(0))
        assertFalse(WheelKeyTrace.kept(1))
        assertFalse(WheelKeyTrace.kept(12))
    }
}

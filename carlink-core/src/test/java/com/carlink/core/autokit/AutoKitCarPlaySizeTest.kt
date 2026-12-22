package com.carlink.core.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10186: CarPlay size through the box, the screen's physical size in mm.
class AutoKitCarPlaySizeTest {
    @Test fun presetsKeepTheScreenShape() {
        assertEquals(250 to 94, AutoKitCarPlaySize.physical(AutoKitCarPlaySize.LARGE, 1920, 720))
        assertEquals(300 to 113, AutoKitCarPlaySize.physical(AutoKitCarPlaySize.MEDIUM, 1920, 720))
        assertEquals(350 to 131, AutoKitCarPlaySize.physical(AutoKitCarPlaySize.SMALL, 1920, 720))
    }

    @Test fun noWidthSendsZero() {
        assertEquals(0 to 0, AutoKitCarPlaySize.physical(0, 1920, 720))
        assertEquals(0 to 0, AutoKitCarPlaySize.physical(300, 0, 720))
    }

    @Test fun automaticIsDirectCarPlaysSize() {
        assertEquals(300, AutoKitCarPlaySize.forSession(AutoKitCarPlaySize.AUTO, directMm = 300))
        assertEquals(262, AutoKitCarPlaySize.forSession(AutoKitCarPlaySize.AUTO, directMm = 262))
        assertEquals(350, AutoKitCarPlaySize.forSession(AutoKitCarPlaySize.SMALL, directMm = 300))
        assertEquals(300, AutoKitCarPlaySize.forSession(123, directMm = 300))
    }

    @Test fun theBoxSettingsCarryTheSizeOnlyWhenGiven() {
        fun json(physical: Pair<Int, Int>?): String {
            val bytes = CarPlayBoxMessages.wirelessProfile(1920, 720, 1L, physical)
            val f = (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame
            return String(f.payload, Charsets.UTF_8)
        }
        assertFalse(json(null).contains("screenPhysical"))
        assertTrue(json(300 to 113).endsWith(""","screenPhysicalW":300,"screenPhysicalH":113}"""))
        assertTrue(json(0 to 0).contains(""""screenPhysicalW":0,"screenPhysicalH":0"""))
    }
}

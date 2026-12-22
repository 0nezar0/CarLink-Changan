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

    @Test fun automaticAndUnknownWidthsSendZero() {
        assertEquals(0 to 0, AutoKitCarPlaySize.physical(AutoKitCarPlaySize.AUTO, 1920, 720))
        assertEquals(0 to 0, AutoKitCarPlaySize.physical(123, 1920, 720))
    }

    @Test fun nothingIsSentUntilASizeIsChosenAndAutomaticOnceAfter() {
        assertNull(AutoKitCarPlaySize.toSend(AutoKitCarPlaySize.AUTO, sentBefore = false))
        assertEquals(300, AutoKitCarPlaySize.toSend(300, sentBefore = false))
        assertEquals(AutoKitCarPlaySize.AUTO, AutoKitCarPlaySize.toSend(AutoKitCarPlaySize.AUTO, sentBefore = true))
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

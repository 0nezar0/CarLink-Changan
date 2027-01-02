package com.carlink.legacy.aibox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyAiBoxIphoneProbeTest {
    @Test
    fun parsesBasicAndCarPlayConfigurations() {
        // Config 1: 1 interface (PTP 06/01/01)
        val cfg1 = byteArrayOf(
            9, 2, 18, 0, 1, 1, 0, 0x80.toByte(), 50,
            9, 4, 0, 0, 0, 0x06, 0x01, 0x01, 0,
        )
        // Config 5: 2 interfaces (AppleMux FF/F0/00 + CDC-NCM 02/0D/00)
        val cfg5 = byteArrayOf(
            9, 2, 27, 0, 2, 5, 0, 0x80.toByte(), 50,
            9, 4, 0, 0, 0, 0xFF.toByte(), 0xF0.toByte(), 0x00, 0,
            9, 4, 1, 0, 0, 0x02, 0x0D, 0x00, 0,
        )
        val parsed = LegacyAiBoxIphoneProbe.parseConfigurations(cfg1 + cfg5)
        assertEquals(2, parsed.size)
        assertEquals(1, parsed[0].id)
        assertFalse(parsed[0].hasCarPlayShape)
        assertEquals(5, parsed[1].id)
        assertTrue(parsed[1].hasAppleMux)
        assertTrue(parsed[1].hasNetwork)
        assertTrue(parsed[1].hasCarPlayShape)
    }

    @Test
    fun rejectsMalformedOrTruncatedDescriptorBlob() {
        assertTrue(LegacyAiBoxIphoneProbe.parseConfigurations(byteArrayOf(0, 2, 9)).isEmpty())
        assertTrue(LegacyAiBoxIphoneProbe.parseConfigurations(byteArrayOf(9, 2, 50, 0, 1, 1, 0, 0, 0)).isEmpty())
    }
}

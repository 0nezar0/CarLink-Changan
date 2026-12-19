package com.shilapi.xcertplay.airplay

import org.junit.Assert.*
import org.junit.Test

class AiBoxAccessUnitsTest {
    @Test fun convertsConfiguredLengthSizeAndPreservesIdr() {
        val frame = byteArrayOf(0, 2, 0x65, 0x21, 0, 2, 0x41, 0x55)
        val normalized = AiBoxAccessUnits.normalize(frame, VideoCodec.H264, 2)!!
        assertArrayEquals(byteArrayOf(0,0,0,1,0x65,0x21,0,0,0,1,0x41,0x55), normalized)
        assertTrue(AiBoxAccessUnits.randomAccess(normalized, VideoCodec.H264))
    }
    @Test fun rejectsTruncatedOrForbiddenHeaders() {
        assertNull(AiBoxAccessUnits.normalize(byteArrayOf(0,0,0,8,0x65,0x21), VideoCodec.H264, 4))
        assertNull(AiBoxAccessUnits.normalize(byteArrayOf(0,0,0,2,0xe5.toByte(),0x21), VideoCodec.H264, 4))
        assertNull(AiBoxAccessUnits.normalize(byteArrayOf(0,0,0,2,0x26,0), VideoCodec.H265, 4))
    }
    @Test fun handlesLengthThatLooksLikeAnnexB() {
        val frame = ByteArray(4+257).apply { this[2] = 1; this[3] = 1; this[4] = 0x65 }
        val normalized = AiBoxAccessUnits.normalize(frame, VideoCodec.H264, 4)!!
        assertArrayEquals(byteArrayOf(0,0,0,1), normalized.copyOfRange(0,4))
    }
    @Test fun acceptsAnnexBAndHevcKeyframe() {
        val frame = byteArrayOf(0,0,0,1,0x26,1,0x55)
        val normalized = AiBoxAccessUnits.normalize(frame, VideoCodec.H265, 4)!!
        assertArrayEquals(frame, normalized)
        assertTrue(AiBoxAccessUnits.randomAccess(normalized, VideoCodec.H265))
    }
}

package com.carlink.legacy.autokit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10186: CarPlay frames wait for a full frame after a start or a drop.
class AutoKitKeyframeGateTest {
    private fun nal(vararg headers: Int): ByteArray =
        headers.flatMap { listOf(0, 0, 0, 1, it, 0x88, 0x84) }.map { it.toByte() }.toByteArray()

    @Test fun h264FullFrameStartsAPicture() {
        val setup = nal(0x67, 0x68, 0x65)
        assertTrue(AutoKitKeyframeGate.startsPicture(setup, 0, setup.size, AutoKitVideoCodec.AVC))
        val idr = nal(0x65)
        assertTrue(AutoKitKeyframeGate.startsPicture(idr, 0, idr.size, AutoKitVideoCodec.AVC))
    }

    @Test fun h264ChangeOnlyFrameDoesNot() {
        val p = nal(0x41)
        assertFalse(AutoKitKeyframeGate.startsPicture(p, 0, p.size, AutoKitVideoCodec.AVC))
        val sei = nal(0x06, 0x01)
        assertFalse(AutoKitKeyframeGate.startsPicture(sei, 0, sei.size, AutoKitVideoCodec.AVC))
    }

    // CarLink 10190: the setup alone is passed to the decoder but does not end the wait.
    @Test fun h264SetupAloneIsSetupNotAPicture() {
        val setup = nal(0x67, 0x68)
        assertFalse(AutoKitKeyframeGate.startsPicture(setup, 0, setup.size, AutoKitVideoCodec.AVC))
        assertTrue(AutoKitKeyframeGate.carriesSetup(setup, 0, setup.size, AutoKitVideoCodec.AVC))
        val p = nal(0x41)
        assertFalse(AutoKitKeyframeGate.carriesSetup(p, 0, p.size, AutoKitVideoCodec.AVC))
    }

    @Test fun hevcIrapStartsAPictureSetupAndTrailDoNot() {
        val idr = nal(19 shl 1)
        val vps = nal(32 shl 1)
        val trail = nal(1 shl 1)
        assertTrue(AutoKitKeyframeGate.startsPicture(idr, 0, idr.size, AutoKitVideoCodec.HEVC))
        assertFalse(AutoKitKeyframeGate.startsPicture(vps, 0, vps.size, AutoKitVideoCodec.HEVC))
        assertTrue(AutoKitKeyframeGate.carriesSetup(vps, 0, vps.size, AutoKitVideoCodec.HEVC))
        assertFalse(AutoKitKeyframeGate.startsPicture(trail, 0, trail.size, AutoKitVideoCodec.HEVC))
    }

    @Test fun onlyTheGivenRangeIsRead() {
        val both = nal(0x41) + nal(0x65)
        assertFalse(AutoKitKeyframeGate.startsPicture(both, 0, 7, AutoKitVideoCodec.AVC))
    }
}

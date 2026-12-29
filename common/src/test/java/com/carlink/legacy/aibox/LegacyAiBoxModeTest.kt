package com.carlink.legacy.aibox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacyAiBoxModeTest {

    @Test
    fun candidateMatchesGoogleBoxAndAccessoryIdsOnly() {
        assertTrue(LegacyAiBoxMode.isCandidate(0x18d1, 0x4ee1))
        assertTrue(LegacyAiBoxMode.isCandidate(0x18d1, 0x2d00))
        assertTrue(LegacyAiBoxMode.isCandidate(0x18d1, 0x2d01))
        assertFalse(LegacyAiBoxMode.isCandidate(0x1314, 0x1520))
        assertFalse(LegacyAiBoxMode.isCandidate(0x05ac, 0x12a8))
    }

    @Test
    fun fingerprintHashesWithoutExposingRawSerial() {
        val d = LegacyAiBoxMode.UsbDescriptor(0x18d1, 0x4ee1, "Acme", "Box", "SN-12345")
        val fp = LegacyAiBoxMode.fingerprint(d)
        assertNotNull(fp)
        assertEquals(64, fp!!.length)
        assertFalse(fp.contains("SN-12345"))
        assertNull(LegacyAiBoxMode.fingerprint(d.copy(serial = null)))
        assertNull(LegacyAiBoxMode.fingerprint(d.copy(serial = "  ")))
    }

    @Test
    fun explicitAndRememberedResolutionRespectsEnableSwitch() {
        val ctx = RuntimeEnvironment.getApplication()
        LegacyAiBoxMode.setEnabled(ctx, true)
        val d = LegacyAiBoxMode.UsbDescriptor(0x18d1, 0x4ee1, "Acme", "Box", "SER-99")
        val fp = LegacyAiBoxMode.fingerprint(d)!!

        assertEquals(LegacyAiBoxMode.Identity.EXPLICIT, LegacyAiBoxMode.resolve(ctx, explicit = true, descriptors = emptyList()))
        assertEquals(LegacyAiBoxMode.Identity.UNKNOWN, LegacyAiBoxMode.resolve(ctx, explicit = false, descriptors = listOf(d)))

        LegacyAiBoxMode.rememberBox(ctx, fp)
        assertEquals(LegacyAiBoxMode.Identity.REMEMBERED, LegacyAiBoxMode.resolve(ctx, explicit = false, descriptors = listOf(d)))

        LegacyAiBoxMode.rememberPhone(ctx, fp)
        assertEquals(LegacyAiBoxMode.Identity.PHONE, LegacyAiBoxMode.resolve(ctx, explicit = false, descriptors = listOf(d)))

        LegacyAiBoxMode.setEnabled(ctx, false)
        assertEquals(LegacyAiBoxMode.Identity.PHONE, LegacyAiBoxMode.resolve(ctx, explicit = true, descriptors = listOf(d)))
    }

    @Test
    fun settingsPersistIndependently() {
        val ctx = RuntimeEnvironment.getApplication()
        LegacyAiBoxSettings.setFps(ctx, 60)
        assertEquals(60, LegacyAiBoxSettings.fps(ctx))
        LegacyAiBoxSettings.setFps(ctx, 999)
        assertEquals(30, LegacyAiBoxSettings.fps(ctx))

        LegacyAiBoxSettings.setCodec(ctx, LegacyAiBoxSettings.CODEC_H264)
        assertEquals(LegacyAiBoxSettings.CODEC_H264, LegacyAiBoxSettings.codec(ctx))
        LegacyAiBoxSettings.setVideoGuard(ctx, false)
        assertFalse(LegacyAiBoxSettings.videoGuard(ctx))
    }
}

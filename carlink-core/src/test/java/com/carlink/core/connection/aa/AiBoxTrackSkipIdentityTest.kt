package com.carlink.core.connection.aa

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBoxTrackSkipIdentityTest {
    @Test fun onlyAffectedChanganStereoCanEnableThePolicy() {
        assertTrue(AiBoxTrackSkipIdentity.affectedStereo(28, "sun8iw17p1", "exdroid"))
        assertFalse(AiBoxTrackSkipIdentity.affectedStereo(29, "sun8iw17p1", "exdroid"))
        assertFalse(AiBoxTrackSkipIdentity.affectedStereo(28, "other", "exdroid"))
        assertFalse(AiBoxTrackSkipIdentity.affectedStereo(28, "sun8iw17p1", "other"))
    }

    @Test fun accessoryIdsAreNecessaryButNotIdentity() {
        assertTrue(AiBoxTrackSkipIdentity.accessoryCandidate(0x18d1, 0x2d00))
        assertTrue(AiBoxTrackSkipIdentity.accessoryCandidate(0x18d1, 0x2d01))
        assertFalse(AiBoxTrackSkipIdentity.accessoryCandidate(0x18d1, 0x4ee1))
        assertFalse(AiBoxTrackSkipIdentity.accessoryCandidate(0x1314, 0x1521))
        assertFalse(AiBoxTrackSkipIdentity.matchesConfirmed("unknown", emptySet(), emptySet()))
    }

    @Test fun onlyExactUserConfirmedDescriptorAndNeverKnownPhone() {
        val hash = AiBoxTrackSkipIdentity.fingerprint("serial", "maker", "product")!!
        assertEquals("0e5ec45bb4575d2c2155a2a25c004e4a3f6148a56059e4f62f760a7e70e9ee1f", hash)
        assertEquals(hash, AiBoxTrackSkipIdentity.fingerprint(" serial ", "maker ", "product"))
        assertTrue(AiBoxTrackSkipIdentity.matchesConfirmed(hash, setOf(hash), emptySet()))
        assertFalse(AiBoxTrackSkipIdentity.matchesConfirmed(hash, setOf(hash), setOf(hash)))
        assertFalse(AiBoxTrackSkipIdentity.matchesConfirmed(
            AiBoxTrackSkipIdentity.fingerprint("other", "maker", "product"), setOf(hash), emptySet()))
        assertFalse(AiBoxTrackSkipIdentity.matchesConfirmed(
            AiBoxTrackSkipIdentity.fingerprint("serial", "different manufacturer", "product"), setOf(hash), emptySet()))
        assertFalse(AiBoxTrackSkipIdentity.matchesConfirmed(null, setOf(hash), emptySet()))
        assertNull(AiBoxTrackSkipIdentity.fingerprint("", "maker", "product"))
        assertNull(AiBoxTrackSkipIdentity.fingerprint(null, "maker", "product"))
    }
}

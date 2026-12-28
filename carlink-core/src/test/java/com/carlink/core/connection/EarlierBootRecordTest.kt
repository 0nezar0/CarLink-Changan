package com.carlink.core.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A session owner record left by an earlier boot does not refuse or block starts in the new boot. */
class EarlierBootRecordTest {
    private var now = 177_000L
    private var wall = 1_700_000_000_000L
    private var boot = "B"
    private val lines = mutableListOf<String>()
    private val store = MemoryOwnerStore()

    private fun owners(pid: Int) = SessionOwners(store, pid, { now }, { true }, {}, { wall }, { -1 }, { lines += it }, { boot })

    /** The record of the CS75 log of 2026-12-17 (build 10139): engine pid 3898 of the previous boot, link beat 177 s. */
    private fun earlierEngineLink(bootId: String = "A") = OwnerRecord(
        seq = 18, session = 18, enginePid = 3898, linkPath = "HEADUNIT_SERVER", linkBeat = 177_000L,
        phase = OwnerPhase.CONNECTED, bootId = bootId,
    )

    @Test fun earlierBootEngineLinkNeitherRefusesNorBlocksAndTheLineIsWrittenOnce() {
        store.record = earlierEngineLink()
        val aa = owners(4949)
        assertNull(aa.refusal(4949, null))
        assertFalse(aa.liveLinkOn("HEADUNIT_SERVER"))
        assertNull(aa.liveSession())
        val claim = owners(5000).claimAutomatic("ANDROID_AUTO", "WIRELESS", null)
        assertTrue(claim is SessionOwners.Claim.Started)
        // #sN keeps counting: seq stays, the next number is seq + 1.
        assertEquals(19, (claim as SessionOwners.Claim.Started).session)
        assertEquals(1, lines.count { it.startsWith("owner record from an earlier boot cleared") })
        assertEquals("owner record from an earlier boot cleared (was: connected on HEADUNIT_SERVER, engine pid=3898, owner pid=0, #s18)",
            lines.single())
        assertEquals("B", store.record.bootId)
    }

    @Test fun sameBootEngineLinkStillRefuses() {
        store.record = earlierEngineLink(bootId = "B")
        val aa = owners(4949)
        assertEquals("live link on HEADUNIT_SERVER held by engine pid=3898 #s18", aa.refusal(4949, null))
        assertTrue(aa.liveLinkOn("HEADUNIT_SERVER"))
        assertTrue(owners(5000).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Ignored)
        assertTrue(lines.isEmpty())
    }

    @Test fun earlierBootOwnerDoesNotBlockAutomaticStarts() {
        store.record = OwnerRecord(seq = 7, session = 7, token = "old", ownerPid = 3000, phase = OwnerPhase.CONNECTED,
            path = "CAR_HOTSPOT", beat = 170_000L, bootId = "A")
        assertTrue(owners(3100).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
        assertEquals(8, store.record.session)
    }

    @Test fun driverPauseIsLeftToItsOwnNewBootRule() {
        store.record = earlierEngineLink().copy(pausedAt = wall, pausedBoot = -1, pausedElapsed = 5_000L)
        owners(4949).read()
        assertEquals(wall, store.record.pausedAt)
        assertEquals(-1, store.record.pausedBoot)
    }

    @Test fun unreadableBootIdKeepsTodaysBehaviour() {
        boot = ""
        store.record = earlierEngineLink()
        assertNotNull(owners(4949).refusal(4949, null))
        assertTrue(lines.isEmpty())
    }

    @Test fun oldFileWithoutBootIdReadsAndIsTreatedAsAnEarlierBoot() {
        val old = OwnerRecord.decode("seq=18\nsession=18\nenginePid=3898\nlinkPath=HEADUNIT_SERVER\nlinkBeat=177000\nphase=CONNECTED\n")
        assertEquals("", old.bootId)
        store.record = old
        assertNull(owners(4949).refusal(4949, null))
        val r = earlierEngineLink()
        assertEquals(r, OwnerRecord.decode(r.encode()))
    }
}

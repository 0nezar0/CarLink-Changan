package com.carlink.core.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The driver's pause ends with a new car start (DriverPauseBoot), in the record every process shares. */
class DriverPauseBootTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 100_000L
    private var wall = 1_700_000_000_000L
    private var boot = 340
    private val lines = mutableListOf<String>()
    private val store = MemoryOwnerStore()

    private fun owners(pid: Int, s: OwnerStore = store) =
        SessionOwners(s, pid, { now }, { true }, {}, { wall }, { boot }, { lines += it })

    @Test fun pauseFromAnEarlierBootIsClearedOnceAndTheLineIsWrittenOnce() {
        val a = owners(100)
        val b = owners(200)
        a.setPaused(true)
        assertEquals(true, b.paused())
        boot = 341
        now = 5_000L
        assertEquals(false, b.paused())
        assertEquals(false, a.paused())
        assertEquals(listOf("driver pause cleared: new boot (paused at boot=340, now boot=341)"), lines)
        assertTrue(a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun automaticStartInANewBootIsNotBlockedByTheEarlierPause() {
        val a = owners(100)
        a.setPaused(true)
        assertEquals(SessionOwners.Claim.Paused, a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null))
        boot = 341
        assertTrue(owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
        assertEquals(1, lines.size)
    }

    @Test fun pauseStaysInTheSameBoot() {
        val a = owners(100)
        a.setPaused(true)
        now += 60_000
        assertEquals(true, owners(200).paused())
        assertEquals(SessionOwners.Claim.Paused, owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null))
        assertTrue(lines.isEmpty())
    }

    @Test fun unreadableBootCountUsesTheTimeSinceBoot() {
        boot = -1
        now = 300_000L
        val a = owners(100)
        a.setPaused(true)
        now = 400_000L
        assertEquals(true, a.paused())
        // Restarted: less time has passed since boot than when the pause was made.
        now = 20_000L
        assertEquals(false, owners(200).paused())
        assertEquals(1, lines.size)
    }

    @Test fun bootStampSurvivesTheFileAndReachesAnotherProcess() {
        val file = tmp.newFolder().resolve(SessionOwners.FILE)
        owners(100, FileOwnerStore(file)).setPaused(true)
        assertEquals(340, OwnerRecord.decode(file.readText()).pausedBoot)
        boot = 341
        assertEquals(false, owners(200, FileOwnerStore(file)).paused())
        assertEquals(1, lines.size)
    }

    @Test fun pauseWithoutAStampKeepsTodaysRules() {
        store.record = OwnerRecord(pausedAt = wall)
        boot = 341
        assertEquals(true, owners(100).paused())
        assertTrue(lines.isEmpty())
    }

    @Test fun ruleComparesBootCountsThenTheTimeSinceBoot() {
        assertTrue(DriverPauseBoot.newBoot(340, 100L, 341, 200L))
        assertFalse(DriverPauseBoot.newBoot(340, 100L, 340, 50L))
        assertTrue(DriverPauseBoot.newBoot(-1, 100L, -1, 50L))
        assertFalse(DriverPauseBoot.newBoot(-1, 100L, -1, 150L))
        assertTrue(DriverPauseBoot.newBoot(340, 100L, -1, 50L))
        assertFalse(DriverPauseBoot.newBoot(null, null, 341, 0L))
    }
}

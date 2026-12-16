package com.carlink.core.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** [SessionOwners]: two instances on one store stand for two CarLink processes. */
class SessionOwnersTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 100_000L
    private var wall = 1_700_000_000_000L
    private val alive = mutableSetOf(100, 200, 300, 900)
    private val store = MemoryOwnerStore()

    private fun owners(pid: Int, s: OwnerStore = store) = SessionOwners(s, pid, { now }, { it in alive }, {}, { wall })

    @Test fun threeConcurrentAutomaticRequestsStartOneSession() {
        listOf(store, FileOwnerStore(tmp.newFolder().resolve(SessionOwners.FILE))).forEach { s ->
            val processes = listOf(owners(100, s), owners(200, s), owners(300, s))
            val barrier = CyclicBarrier(3)
            val pool = Executors.newFixedThreadPool(3)
            val results = processes.map { o -> pool.submit<SessionOwners.Claim> { barrier.await(); o.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) } }
                .map { it.get(5, TimeUnit.SECONDS) }
            pool.shutdown()
            assertEquals(1, results.count { it is SessionOwners.Claim.Started })
            assertEquals(2, results.count { it is SessionOwners.Claim.Ignored })
        }
    }

    @Test fun ignoredRequestTakesNoNumberAndChangesNothing() {
        val a = owners(100)
        val b = owners(200)
        val started = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(started.token, OwnerPhase.CONNECTED, "CAR_HOTSPOT")
        val before = store.record
        val claim = b.claimAutomatic("ANDROID_AUTO", "WIRELESS", null)
        assertTrue(claim is SessionOwners.Claim.Ignored)
        assertEquals(before, store.record)
        assertEquals("connected on CAR_HOTSPOT", (claim as SessionOwners.Claim.Ignored).record.describe())
    }

    @Test fun sessionNumbersNeverRepeatAcrossProcesses() {
        val a = owners(100)
        val b = owners(200)
        val seen = mutableListOf<Int>()
        val s1 = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        seen += s1.session
        a.publish(s1.token, OwnerPhase.CONNECTED, "CAR_HOTSPOT")
        a.publish(s1.token, OwnerPhase.IDLE, null) // disconnected
        val s2 = b.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        seen += s2.session
        seen += a.claimUser("CARPLAY", "WIRELESS", null).session
        b.publish(s2.token, OwnerPhase.IDLE, null)
        seen += b.claimUser("ANDROID_AUTO", "USB", null).session
        assertEquals(listOf(1, 2, 3, 4), seen)
    }

    @Test fun onlyTheLastReleasedClaimFromThisProcessCanReuseItsNumber() {
        val a = owners(100)
        val b = owners(200)
        val first = a.claimUser("CARPLAY", "WIRELESS", null)
        assertTrue(a.publish(first.token, OwnerPhase.IDLE, null))
        assertEquals(100, OwnerRecord.decode(a.read().encode()).lastReleasedPid)
        val resumed = a.claimAutomatic("CARPLAY", "WIRELESS", null, first.session) as SessionOwners.Claim.Started
        assertEquals(first.session, resumed.session)
        assertTrue(first.token != resumed.token)
        assertFalse(a.publish(first.token, OwnerPhase.IDLE, null))
        assertTrue(a.publish(resumed.token, OwnerPhase.IDLE, null))
        val other = b.claimUser("CARPLAY", "WIRELESS", null, first.session)
        assertEquals(first.session + 1, other.session)
        assertTrue(b.publish(other.token, OwnerPhase.IDLE, null))
        val later = a.claimUser("CARPLAY", "WIRELESS", null, first.session)
        assertEquals(other.session + 1, later.session)
    }

    @Test fun pauseBlocksAutomaticStartsAndTheDriverClearsIt() {
        val a = owners(100)
        val b = owners(200)
        a.setPaused(true)
        assertEquals(true, b.paused())
        assertEquals(SessionOwners.Claim.Paused, b.claimAutomatic("ANDROID_AUTO", "WIRELESS", null))
        // The driver's own start goes through; the driver's Connect clears the pause.
        val driver = b.claimUser("ANDROID_AUTO", "WIRELESS", null)
        assertTrue(driver.session > 0)
        b.setPaused(false)
        assertEquals(false, a.paused())
        // While the driver's session runs, an automatic start is ignored; once it ended, it goes ahead.
        assertTrue(a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Ignored)
        b.publish(driver.token, OwnerPhase.IDLE, null)
        assertTrue(a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun pauseEndsByItselfAfterTenMinutesAndIsUnknownUntilWritten() {
        val a = owners(100)
        assertEquals(null, a.paused())
        a.setPaused(true)
        wall += SessionOwners.PAUSE_MILLIS
        assertEquals(false, a.paused())
        assertTrue(owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun deadOrStaleOwnerDoesNotBlock() {
        val a = owners(100)
        val b = owners(200)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.CONNECTED, "WIFI_DIRECT")
        alive -= 100
        assertTrue(b.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
        val t = (b.read().token)
        b.publish(t, OwnerPhase.CONNECTED, "WIFI_DIRECT")
        now += SessionOwners.STALE_MILLIS + 1
        assertTrue(owners(300).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun stoppingSessionDefersTheRequest() {
        val a = owners(100)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.STOPPING, null)
        assertTrue(owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Deferred)
        a.publish(s.token, OwnerPhase.IDLE, null)
        assertTrue(owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun ownLeftoverRecordDoesNotBlockThisProcess() {
        val a = owners(100)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.CONNECTING, "WIFI_DIRECT") // never published IDLE
        assertTrue(a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun engineLinkWithoutOwnerStillBlocksAutomaticStarts() {
        owners(900).engineLink(900, up = true)
        val claim = owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null)
        assertTrue(claim is SessionOwners.Claim.Ignored)
        owners(900).engineLink(900, up = false)
        assertTrue(owners(200).claimAutomatic("ANDROID_AUTO", "WIRELESS", null) is SessionOwners.Claim.Started)
    }

    @Test fun liveLinkOnTheHotspotIsKnown() {
        val a = owners(100)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.CONNECTED, "CAR_HOTSPOT")
        assertFalse(a.liveLinkOn("CAR_HOTSPOT"))
        owners(900).engineLink(900, up = true)
        assertTrue(a.liveLinkOn("CAR_HOTSPOT"))
        assertFalse(a.liveLinkOn("WIFI_DIRECT"))
        alive -= 900
        assertFalse(a.liveLinkOn("CAR_HOTSPOT"))
    }

    @Test fun engineRefusesForeignOwnerAllowsOwnAndDeadOrStale() {
        val a = owners(100)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.CONNECTED, "CAR_HOTSPOT")
        val engine = owners(900)
        engine.engineLink(900, up = true)
        // Another engine instance (pid 901) never takes a live link.
        assertNotNull(owners(901).refusal(901, s.token))
        // A process that is not the owner, on the engine that holds the link.
        assertTrue(engine.refusal(900, "someone-else")!!.startsWith("live link on CAR_HOTSPOT owned by pid=100 #s1"))
        // The session's own token: its retries and fallbacks.
        assertNull(engine.refusal(900, s.token))
        // Stale: no sign of life for longer than STALE_MILLIS.
        now += SessionOwners.STALE_MILLIS + 1
        assertNull(owners(901).refusal(901, "someone-else"))
        // Dead owner and engine.
        now -= SessionOwners.STALE_MILLIS + 1
        alive -= setOf(100, 900)
        assertNull(owners(901).refusal(901, "someone-else"))
    }

    @Test fun adoptionKeepsTheNumberAndTakesOwnership() {
        val a = owners(100)
        val s = a.claimAutomatic("ANDROID_AUTO", "WIRELESS", "phone") as SessionOwners.Claim.Started
        a.publish(s.token, OwnerPhase.CONNECTED, "CAR_HOTSPOT")
        owners(900).engineLink(900, up = true)
        alive -= 100
        val adopted = owners(200).adopt("ANDROID_AUTO")!!
        assertEquals(s.session, adopted.session)
        assertEquals(200, adopted.ownerPid)
        assertEquals("CAR_HOTSPOT", adopted.path)
        assertEquals("phone", adopted.phone)
        assertFalse(a.publish(s.token, OwnerPhase.IDLE, null)) // the old owner no longer owns it
        assertEquals(OwnerPhase.CONNECTED, store.record.phase)
        assertNull(owners(300, MemoryOwnerStore()).adopt("ANDROID_AUTO"))
    }

    @Test fun recordSurvivesEncodeAndUnreadableFilesAreEmpty() {
        val r = OwnerRecord(seq = 4, session = 3, token = "t", ownerPid = 100, engine = "ANDROID_AUTO", transport = "WIRELESS",
            path = "CAR_HOTSPOT", phone = "x", phase = OwnerPhase.CONNECTED, beat = 5, enginePid = 900, linkPath = "CAR_HOTSPOT",
            linkBeat = 6, pausedAt = 7, source = "app")
        assertEquals(r, OwnerRecord.decode(r.encode()))
        assertEquals(OwnerRecord(), OwnerRecord.decode("garbage\n=\nphase=NOPE"))
        val file = tmp.newFolder().resolve(SessionOwners.FILE)
        val o = owners(100, FileOwnerStore(file))
        o.setPaused(true)
        assertEquals(true, owners(200, FileOwnerStore(file)).paused())
    }

    @Test fun changesAreAnnouncedOnlyForOwnerAndPhase() {
        var told = 0
        val o = SessionOwners(store, 100, { now }, { it in alive }, { told++ })
        val s = o.claimAutomatic("ANDROID_AUTO", "WIRELESS", null) as SessionOwners.Claim.Started
        assertEquals(1, told)
        o.beat(s.token)
        o.publish(s.token, OwnerPhase.STARTING, null)
        assertEquals(1, told)
        o.publish(s.token, OwnerPhase.CONNECTED, "WIFI_DIRECT")
        assertEquals(2, told)
        val latch = CountDownLatch(1)
        latch.countDown()
        assertTrue(latch.await(1, TimeUnit.SECONDS))
    }
}

package com.carlink.core.detect

import android.app.Application
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Looper
import com.carlink.core.diagnostics.EventLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Two PhonesRepository instances share one BluetoothProfileSupport; stopping one must not wipe the other. */
@Config(sdk = [33], application = Application::class)
@RunWith(RobolectricTestRunner::class)
class BluetoothProfileSupportOwnersTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val A2DP = BluetoothProfile.A2DP
    private val ownerA = Any()
    private val ownerB = Any()

    private fun only(s: ProfileSupport) = mapOf(A2DP to ProfileVerdict(s, "test"))

    @Before fun setUp() {
        BluetoothProfileSupport.resetForTest()
    }

    @After fun tearDown() = BluetoothProfileSupport.resetForTest()

    // 1
    @Test fun twoStarts_oneStop_keepsState() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)
        BluetoothProfileSupport.onProxyConnected(A2DP, ownerA)

        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.ensure(context)
        BluetoothProfileSupport.onStopped(ownerB)

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.SUPPORTED, v.support)
        assertEquals(REASON_CONNECTED, v.reason)
        val s = BluetoothProfileSupport.summary()
        assertFalse(s, s.contains("not-evaluated"))
    }

    // 2
    @Test fun twoStarts_twoStops_clears() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onStopped(ownerA)
        assertEquals(ProfileSupport.UNSUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)

        BluetoothProfileSupport.onStopped(ownerB)
        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())
    }

    // 3
    @Test fun extraStop_doesNotGoNegative() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)
        BluetoothProfileSupport.onStopped(ownerA)
        BluetoothProfileSupport.onStopped(ownerA) // extra stop
        BluetoothProfileSupport.onStopped(ownerB) // never started

        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())

        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.SUPPORTED) }
        BluetoothProfileSupport.ensure(context)
        assertEquals(ProfileSupport.SUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)
        assertEquals("test", BluetoothProfileSupport.verdict(A2DP).reason)
    }

    // 4
    @Test fun connectedInOneInstance_survivesOtherDisconnect() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.onProxyConnected(A2DP, ownerA)
        BluetoothProfileSupport.onProxyConnected(A2DP, ownerB)

        BluetoothProfileSupport.onProxyDisconnected(A2DP, ownerB)
        assertEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)

        BluetoothProfileSupport.onProxyDisconnected(A2DP, ownerA)
        assertEquals("not-evaluated", BluetoothProfileSupport.verdict(A2DP).reason)
    }

    // 5
    @Test fun stop_removesOnlyThatOwnersConnections_withoutDisconnectCallback() {
        // PhonesRepository.stop() nulls currentListener first, so onServiceDisconnected never arrives.
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.onProxyConnected(A2DP, ownerA)
        BluetoothProfileSupport.onProxyConnected(BluetoothProfile.HEADSET, ownerB)

        BluetoothProfileSupport.onStopped(ownerB)

        assertEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)
        assertEquals("not-evaluated", BluetoothProfileSupport.verdict(BluetoothProfile.HEADSET).reason)
        assertTrue(BluetoothProfileSupport.summary(), BluetoothProfileSupport.summary().contains("connected=[$A2DP]"))
    }

    // 6
    @Test fun secondEnsure_failureKeepsFirstVerdicts() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.computeForTest = { throw IllegalStateException("boom") }
        BluetoothProfileSupport.ensure(context)

        assertEquals(ProfileSupport.UNSUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)
        assertEquals("test", BluetoothProfileSupport.verdict(A2DP).reason)
        assertFalse(BluetoothProfileSupport.summary(), BluetoothProfileSupport.summary().contains("ensure-failed"))
    }

    // 7
    @Test fun secondStart_doesNotStaleTimer() {
        BluetoothProfileSupport.onStarted(ownerA)
        val s = BluetoothProfileSupport.currentSession()
        BluetoothProfileSupport.onStarted(ownerB)
        assertFalse(BluetoothProfileSupport.timerStale(s, A2DP, ownerA))
        BluetoothProfileSupport.onStopped(ownerB)
        assertFalse(BluetoothProfileSupport.timerStale(s, A2DP, ownerA))
        BluetoothProfileSupport.onStopped(ownerA)
        assertTrue(BluetoothProfileSupport.timerStale(s, A2DP, ownerA))
    }

    // 8
    @Test fun repeatedStart_sameOwner_singleStopClears() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)
        BluetoothProfileSupport.onStopped(ownerA)
        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())
    }

    // 9
    @Test fun secondOwner_startThenEnsure_keepsVerdictDuringQuery() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.computeForTest = {
            assertEquals(ProfileSupport.UNSUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)
            only(ProfileSupport.SUPPORTED)
        }
        BluetoothProfileSupport.ensure(context)
        assertEquals(ProfileSupport.SUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)
    }

    // 10
    @Test fun stoppedOwnersTimer_isStale() {
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.onStarted(ownerB)
        val s = BluetoothProfileSupport.currentSession()

        BluetoothProfileSupport.onStopped(ownerB)

        assertTrue(BluetoothProfileSupport.timerStale(s, A2DP, ownerB))   // B's timer writes nothing
        assertFalse(BluetoothProfileSupport.timerStale(s, A2DP, ownerA))  // A's timer still live
    }

    // 11
    @Test fun ensureFailedKept_isLogged() {
        EventLog.clear()
        BluetoothProfileSupport.onStarted(ownerA)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.SUPPORTED) }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.computeForTest = { throw IllegalStateException("boom") }
        BluetoothProfileSupport.ensure(context)

        val messages = EventLog.entries.value.map { it.message }
        assertTrue(messages.any { it == "bt-profile ensure-failed-kept IllegalStateException" })
        assertFalse(messages.any { it.contains("ensure-failed ") || it.endsWith("ensure-failed") })
        // The summary must not carry the failure in any form (independent of its exact wording).
        val summary = BluetoothProfileSupport.summary()
        assertFalse(summary, summary.contains("ensure-failed"))
        assertFalse(summary, summary.contains("IllegalStateException"))
        assertEquals(ProfileSupport.SUPPORTED, BluetoothProfileSupport.verdict(A2DP).support)
    }

    // 12
    @Test fun restartedOwner_oldTimerDoesNotFire() {
        BluetoothProfileSupport.onStarted(ownerA)              // A keeps the session alive
        BluetoothProfileSupport.onStarted(ownerB)
        BluetoothProfileSupport.afterRequest(A2DP, true, ownerB) // B schedules a 5s timer
        BluetoothProfileSupport.onStopped(ownerB)              // must cancel B's timer
        BluetoothProfileSupport.onStarted(ownerB)              // same token restarts, same session

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertFalse(v.reason, v.reason == "no-callback-5s" || v.reason == "service-found-no-callback-5s")
    }
}

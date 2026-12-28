package com.carlink.core.detect

import android.bluetooth.BluetoothProfile
import android.content.Context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import android.app.Application
// import …REASON_CONNECTED لو مو top-level في نفس الباكج

// The repo's Robolectric tests pin the SDK and a plain Application (the merged manifest's app
// crashes under Robolectric, and the default SDK fails on this JDK).
@Config(sdk = [33], application = Application::class)
@RunWith(RobolectricTestRunner::class)
class BluetoothProfileSupportRaceTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val A2DP = BluetoothProfile.A2DP

    private fun only(s: ProfileSupport) = mapOf(A2DP to ProfileVerdict(s, "test"))

    @Before fun setUp() {
        BluetoothProfileSupport.resetForTest()
        BluetoothProfileSupport.onStarted() // جديد في نسخة 6: بدونها ردود البروكسي تنرمى
    }
    @After fun tearDown() = BluetoothProfileSupport.resetForTest()

    /** يشغّل ensure على ثريد ويوقفه داخل computeVerdicts لين نطلقه. */
    private fun blockedEnsure(onRelease: () -> Map<Int, ProfileVerdict>): Pair<Thread, CountDownLatch> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val previous = BluetoothProfileSupport.computeForTest
        BluetoothProfileSupport.computeForTest = { ctx ->
            if (calls.incrementAndGet() == 1) {
                entered.countDown()
                release.await(5, SECONDS)
                onRelease()
            } else {
                previous?.invoke(ctx) ?: emptyMap()
            }
        }
        val t = thread { BluetoothProfileSupport.ensure(context) }
        assertTrue("ensure ما دخل computeVerdicts", entered.await(5, SECONDS))
        return t to release
    }

    private fun Thread.finish() {
        join(5_000)
        assertFalse("الثريد ما خلص", isAlive)
    }

    @Test fun laterEnsureWins() {
        // النداء الثاني يرجّع SUPPORTED، وهي قيمة تختلف عن الافتراضية UNKNOWN
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.SUPPORTED) }
        val (t1, release) = blockedEnsure { only(ProfileSupport.UNSUPPORTED) }

        BluetoothProfileSupport.ensure(context) // الثاني يخلص قبل الأول
        release.countDown()
        t1.finish()

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.SUPPORTED, v.support)
    }

    @Test fun ensureFinishingAfterStop_writesNothing() {
        val (t, release) = blockedEnsure { only(ProfileSupport.UNSUPPORTED) }

        BluetoothProfileSupport.onStopped()
        release.countDown()
        t.finish()

        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())
        assertEquals("not-evaluated", BluetoothProfileSupport.verdict(A2DP).reason)
    }

    @Test fun ensureFailingAfterStop_recordsNoFailure() {
        val (t, release) = blockedEnsure { throw IllegalStateException("boom") }

        BluetoothProfileSupport.onStopped()
        release.countDown()
        t.finish()

        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())
    }

    @Test fun linkageError_isRecordedAsFailure() {
        BluetoothProfileSupport.computeForTest = { throw NoSuchMethodError("x") }

        BluetoothProfileSupport.ensure(context)

        assertTrue(BluetoothProfileSupport.summary()
            .startsWith("bt-profile ensure-failed NoSuchMethodError"))
        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNKNOWN, v.support)
        assertEquals("ensure-failed", v.reason)
    }

    @Test fun evaluatedButMissingProfile_isNotReported() {
        BluetoothProfileSupport.computeForTest = { emptyMap() }

        BluetoothProfileSupport.ensure(context)

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNKNOWN, v.support)
        assertEquals("not-reported", v.reason)
    }

    @Test fun proxyConnected_survivesConcurrentEnsure() {
        val (t, release) = blockedEnsure { only(ProfileSupport.UNSUPPORTED) }

        BluetoothProfileSupport.onProxyConnected(A2DP) // يوصل وسط التقييم
        release.countDown()
        t.finish()

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.SUPPORTED, v.support)
        assertEquals(REASON_CONNECTED, v.reason)
    }

    @Test fun proxyConnected_survivesLaterEnsure() {
        // البروكسي مربوط قبل، وensure جديد ما لازم يمسحه
        BluetoothProfileSupport.onProxyConnected(A2DP)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }

        BluetoothProfileSupport.ensure(context)

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.SUPPORTED, v.support)
        assertEquals(REASON_CONNECTED, v.reason)
    }

    @Test fun failureSummary_listsConnected() {
        BluetoothProfileSupport.onProxyConnected(A2DP)
        BluetoothProfileSupport.computeForTest = { throw IllegalStateException("boom") }

        BluetoothProfileSupport.ensure(context)

        val s = BluetoothProfileSupport.summary()
        assertTrue(s, s.contains("connected=[$A2DP]"))
        assertFalse(s, s.contains("all=unknown"))
    }

    @Test fun proxyDisconnected_dropsConnected() {
        BluetoothProfileSupport.onProxyConnected(A2DP)
        BluetoothProfileSupport.onProxyDisconnected(A2DP)

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNKNOWN, v.support)
        assertEquals("not-evaluated", v.reason)
    }

    // ── جديد في نسخة 6 ──

    @Test fun disconnect_fallsBackToComputed() {
        // يفشل على نسخة 5: الحكم المحسوب كان ينرمى لأن البروفايل متصل
        BluetoothProfileSupport.onProxyConnected(A2DP)
        BluetoothProfileSupport.computeForTest = { only(ProfileSupport.UNSUPPORTED) }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onProxyDisconnected(A2DP)

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNSUPPORTED, v.support)
        assertEquals("test", v.reason)
    }

    @Test fun proxyDisconnected_duringEnsure() {
        BluetoothProfileSupport.onProxyConnected(A2DP)
        val (t, release) = blockedEnsure { only(ProfileSupport.UNSUPPORTED) }

        BluetoothProfileSupport.onProxyDisconnected(A2DP) // ينقطع وسط التقييم
        release.countDown()
        t.finish()

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNSUPPORTED, v.support)
        assertEquals("test", v.reason)
    }

    @Test fun lateProxyConnected_afterStop_ignored() {
        BluetoothProfileSupport.onStopped()
        BluetoothProfileSupport.onProxyConnected(A2DP) // رد متأخر بعد stop()

        val v = BluetoothProfileSupport.verdict(A2DP)
        assertEquals(ProfileSupport.UNKNOWN, v.support)
        assertEquals("not-evaluated", v.reason)
        assertEquals("bt-profile not-evaluated", BluetoothProfileSupport.summary())
    }

    @Test fun ensureAfterStop_doesNotRestart() {
        // ensure بعد stop() ما يرفع started، فالرد المتأخر يبقى مرمي
        BluetoothProfileSupport.onStopped()
        BluetoothProfileSupport.computeForTest = { emptyMap() }
        BluetoothProfileSupport.ensure(context)

        BluetoothProfileSupport.onProxyConnected(A2DP)

        assertEquals("not-reported", BluetoothProfileSupport.verdict(A2DP).reason)
    }

    // ── جديد في نسخة 7 ──

    @Test fun ensureDuringTimer_doesNotSilenceTimer() {
        // يفشل على نسخة 6: ensure كانت تزيد generation فالمؤقت يسكت
        val s = BluetoothProfileSupport.currentSession()
        BluetoothProfileSupport.computeForTest = { emptyMap() }

        BluetoothProfileSupport.ensure(context)

        assertFalse(BluetoothProfileSupport.timerStale(s, A2DP))
    }

    @Test fun timerAfterStop_isStale() {
        val s = BluetoothProfileSupport.currentSession()
        BluetoothProfileSupport.onStopped()
        assertTrue(BluetoothProfileSupport.timerStale(s, A2DP))
    }

    @Test fun timerAfterRestart_isStale() {
        // مؤقت من الجلسة القديمة ما يطبع في الجلسة الجديدة
        val s = BluetoothProfileSupport.currentSession()
        BluetoothProfileSupport.onStopped()
        BluetoothProfileSupport.onStarted()
        assertTrue(BluetoothProfileSupport.timerStale(s, A2DP))
    }

    @Test fun timerAfterConnect_isStale() {
        val s = BluetoothProfileSupport.currentSession()
        BluetoothProfileSupport.onProxyConnected(A2DP)
        assertTrue(BluetoothProfileSupport.timerStale(s, A2DP))
    }

    @Test fun notEvaluatedSummary_listsConnected() {
        // يفشل على نسخة 6: كان يطبع not-evaluated بس
        BluetoothProfileSupport.onProxyConnected(A2DP)
        assertEquals(
            "bt-profile not-evaluated | connected=[$A2DP] others=unknown",
            BluetoothProfileSupport.summary(),
        )
    }
}

package com.carlink.legacy.diagnostics

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PhoneHistoryTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private var now = 1_000_000L

    @Before fun fresh() {
        PhoneHistory.reset()
        PhoneHistory.elapsed = { now }
        PhoneHistory.wall = { now }
    }

    @After fun clear() {
        PhoneHistory.reset()
        PhoneHistory.elapsed = { android.os.SystemClock.elapsedRealtime() }
        PhoneHistory.wall = { System.currentTimeMillis() }
    }

    private fun begin(byDriver: Boolean = true, path: String = "WIFI_DIRECT") =
        PhoneHistory.begin(c, androidAuto = false, id = "aa:bb", name = "iPhone", path = path, byDriver = byDriver)

    @Test
    fun aConnectionAndAFailureAreCountedAndSurviveARestart() {
        begin(); now += 9_000; PhoneHistory.connected()
        now += 600_000; PhoneHistory.leave()
        begin(path = PhoneHistory.USB); now += 5_000; PhoneHistory.carPlayLost("no", null)
        val before = PhoneHistory.records(c).single()
        assertEquals(PhoneRecord(false, "iPhone", 2, 1, 9_000, "WIFI_DIRECT",
            listOf(PhoneRecord.Problem(now, PhoneHistory.USB, PhoneRecord.Kind.USB))), before)
        PhoneHistory.reset()
        assertEquals(before, PhoneHistory.records(c).single())
    }

    @Test
    fun anAttemptNobodyAskedForCountsOnlyWhenItConnects() {
        begin(byDriver = false); now += 90_000; PhoneHistory.lost(PhoneRecord.Kind.NO_ANSWER); PhoneHistory.leave()
        assertEquals(0, PhoneHistory.records(c).size)
        begin(byDriver = false); now += 90_000; PhoneHistory.connected()
        val record = PhoneHistory.records(c).single()
        assertEquals(1, record.successes)
        assertEquals(null, record.usualMillis)
    }

    @Test
    fun aLinkThatComesBackSoonWasDroppedAndOneThatDoesNotWasThePhoneLeaving() {
        begin(); now += 5_000; PhoneHistory.connected()
        now += 60_000; PhoneHistory.dropped()
        val at = now
        now += 20_000; PhoneHistory.connected()
        assertEquals(listOf(PhoneRecord.Problem(at, "WIFI_DIRECT", PhoneRecord.Kind.DROPPED)), PhoneHistory.records(c).single().problems)
        now += 60_000; PhoneHistory.dropped()
        now += 3_600_000; PhoneHistory.connected()
        assertEquals(1, PhoneHistory.records(c).single().problems.size)
    }

    @Test
    fun changingOnesMindIsNoFailure() {
        begin(); now += 5_000; PhoneHistory.leave()
        assertEquals(0, PhoneHistory.records(c).size)
        begin(); now += 61_000; PhoneHistory.leave()
        assertEquals(PhoneRecord.Kind.NO_ANSWER, PhoneHistory.records(c).single().problems.single().kind)
    }
}

package com.shilapi.xcertplay.transport

import org.junit.Assert.assertEquals
import org.junit.Test

class Iap2LocationTimestampTest {
    @Test fun epochZeroIs1970Jan1MidnightUtc() {
        val ts = NmeaLocationEncoder.Timestamp(0L)
        assertEquals(1970, ts.year)
        assertEquals(1, ts.month)
        assertEquals(1, ts.day)
        assertEquals(0, ts.hour)
        assertEquals(0, ts.minute)
        assertEquals(0, ts.second)
    }

    @Test fun leapDay2024IsFormattedInUtc() {
        // 2024-02-29T23:59:58Z
        val ts = NmeaLocationEncoder.Timestamp(1709251198_000L)
        assertEquals(2024, ts.year)
        assertEquals(2, ts.month)
        assertEquals(29, ts.day)
        assertEquals(23, ts.hour)
        assertEquals(59, ts.minute)
        assertEquals(58, ts.second)
    }

    @Test fun modernDate2026Dec29IsFormattedInUtc() {
        // 2026-12-29T10:15:30Z
        val ts = NmeaLocationEncoder.Timestamp(1798539330_000L)
        assertEquals(2026, ts.year)
        assertEquals(12, ts.month)
        assertEquals(29, ts.day)
        assertEquals(10, ts.hour)
        assertEquals(15, ts.minute)
        assertEquals(30, ts.second)
    }
}

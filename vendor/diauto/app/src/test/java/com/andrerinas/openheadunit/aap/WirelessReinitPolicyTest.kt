package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessReinitPolicyTest {

    @Test
    fun `a mode armed a moment ago is not torn down again`() {
        assertTrue(WirelessReinitPolicy.armedJustNow(armedAtMs = 10_000, nowMs = 10_240))
        assertTrue(WirelessReinitPolicy.armedJustNow(armedAtMs = 10_000, nowMs = 14_999))
    }

    @Test
    fun `an older arm is re-armed as before`() {
        assertFalse(WirelessReinitPolicy.armedJustNow(armedAtMs = 10_000, nowMs = 15_000))
        assertFalse(WirelessReinitPolicy.armedJustNow(armedAtMs = 10_000, nowMs = 400_000))
    }

    @Test
    fun `never armed, or a clock that went backwards, is not just now`() {
        assertFalse(WirelessReinitPolicy.armedJustNow(armedAtMs = 0, nowMs = 100))
        assertFalse(WirelessReinitPolicy.armedJustNow(armedAtMs = 10_000, nowMs = 9_000))
    }

    @Test
    fun `a forced re-init of the same native route leaves the sweep running`() {
        assertTrue(WirelessReinitPolicy.keepProbeScan(true, 3, 3, sameTransport = true, scanInFlight = true))
    }

    @Test
    fun `any other re-init starts clean`() {
        assertFalse(WirelessReinitPolicy.keepProbeScan(false, 3, 3, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, 3, true, false))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, 3, false, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 1, 3, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, 1, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, -1, true, true))
    }
}

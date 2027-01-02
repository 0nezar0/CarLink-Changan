package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CarLink: regression coverage of the restored 5s guard and in-flight sweep preservation. */
class WirelessReinitPolicyTest {
    @Test fun onlyAFreshArmIsProtected() {
        assertTrue(WirelessReinitPolicy.armedJustNow(10_000, 10_000))
        assertTrue(WirelessReinitPolicy.armedJustNow(10_000, 14_999))
        assertFalse(WirelessReinitPolicy.armedJustNow(10_000, 15_000))
        assertFalse(WirelessReinitPolicy.armedJustNow(0, 100))
        assertFalse(WirelessReinitPolicy.armedJustNow(10_000, 9_999))
    }

    @Test fun aForcedReinitOfTheSameRouteKeepsTheInFlightSweep() {
        assertTrue(WirelessReinitPolicy.keepProbeScan(true, 1, 1, 0, 0, false, true))
        assertTrue(WirelessReinitPolicy.keepProbeScan(true, 2, 2, 1, 1, false, true))
        assertTrue(WirelessReinitPolicy.keepProbeScan(true, 3, 3, 0, 0, true, true))
    }

    @Test fun aDifferentRouteOrOrdinaryReinitDoesNotKeepTheSweep() {
        assertFalse(WirelessReinitPolicy.keepProbeScan(false, 3, 3, 0, 0, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, 3, 0, 0, true, false))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 3, 3, 0, 0, false, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 2, 2, 1, 0, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 1, 3, 0, 0, true, true))
        assertFalse(WirelessReinitPolicy.keepProbeScan(true, 0, 0, 0, 0, true, true))
    }
}

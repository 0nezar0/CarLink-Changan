package com.carlink.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CarHotspotTruthTest {
    @Test fun aLiveLinkOnTheHotspotMeansItIsOnWhateverTheReading() {
        assertEquals(true, CarHotspotTruth.decide(false, liveLinkOnHotspot = true))
        assertEquals(true, CarHotspotTruth.decide(null, liveLinkOnHotspot = true))
    }

    @Test fun withoutALiveLinkTheReadingStands() {
        assertEquals(false, CarHotspotTruth.decide(false, liveLinkOnHotspot = false))
        assertEquals(null, CarHotspotTruth.decide(null, liveLinkOnHotspot = false))
        assertEquals(true, CarHotspotTruth.decide(true, liveLinkOnHotspot = false))
    }
}

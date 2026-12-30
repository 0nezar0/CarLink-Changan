package com.carlink.legacy.autokit

import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Event
import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Phase
import com.carlink.legacy.autokit.CarPlayBoxLinkSession.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPlayBoxLinkSessionTest {
    private fun run(vararg events: Event): State {
        var state = State()
        events.forEach { state = CarPlayBoxLinkSession.reduce(state, it, 1_000).state }
        return CarPlayBoxLinkSession.reduce(state, Event.Tick, 60_000).state
    }

    @Test
    fun aScreenThatIsReadyBeforeTheBoxOpensCounts() {
        assertTrue(run(Event.SurfaceReady, Event.Started, Event.OpenEchoed).phase is Phase.Linked)
        assertTrue(run(Event.Started, Event.OpenEchoed, Event.SurfaceReady).phase is Phase.Linked)
    }

    @Test
    fun withoutAnyScreenTheSessionStillEnds() {
        assertEquals("no screen", (run(Event.Started, Event.OpenEchoed).phase as Phase.Ended).reason)
    }
}

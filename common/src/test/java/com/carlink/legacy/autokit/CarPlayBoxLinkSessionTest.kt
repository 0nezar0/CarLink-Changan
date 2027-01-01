package com.carlink.legacy.autokit

import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Action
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

    @Test
    fun decoderKeyframeRequestSharesThrottleWithSurfaceReady() {
        var state = CarPlayBoxLinkSession.reduce(State(), Event.Started, 1_000).state
        val surface = CarPlayBoxLinkSession.reduce(state, Event.SurfaceReady, 1_200)
        assertEquals(listOf(Action.SendKeyframeRequest), surface.actions)
        state = surface.state

        val immediate = CarPlayBoxLinkSession.reduce(state, Event.DecoderAskedKeyframe, 1_500)
        assertTrue(immediate.actions.isEmpty())

        val later = CarPlayBoxLinkSession.reduce(immediate.state, Event.DecoderAskedKeyframe, 2_200)
        assertEquals(listOf(Action.SendKeyframeRequest), later.actions)
    }
}

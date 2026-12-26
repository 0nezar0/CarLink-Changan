package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBoxProtocolMediaFocusTest {
    @Test fun onlyConfirmedMediaGrantCounts() {
        val state = AiBoxProtocolMediaFocus()
        val denied = state.begin(true)
        assertFalse(state.held())
        state.result(denied, false)
        assertFalse(state.held())
        val granted = state.begin(true)
        state.result(granted, true)
        assertTrue(state.held())
        state.changed(granted, false)
        assertFalse(state.held())
        state.changed(granted, true)
        assertTrue(state.held())
        state.result(state.begin(false), true)
        assertFalse(state.held())
    }

    @Test fun staleCallbacksAndResetCannotRestoreGrant() {
        val state = AiBoxProtocolMediaFocus()
        val old = state.begin(true)
        state.result(old, true)
        state.reset()
        state.changed(old, true)
        state.result(old, true)
        assertFalse(state.held())
        val current = state.begin(true)
        state.changed(current, false)
        state.result(current, true)
        assertFalse(state.held())
    }
}

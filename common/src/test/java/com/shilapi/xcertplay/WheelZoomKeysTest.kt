package com.shilapi.xcertplay

import com.shilapi.xcertplay.WheelZoomKeys.Action
import com.shilapi.xcertplay.WheelZoomSettings.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WheelZoomKeysTest {
    private fun WheelZoomKeys.press(role: Role?, first: (() -> Action?)? = null): Pair<Action, Action> =
        onKey(role, down = true, firstPress = true, onFirstPress = first) to
            onKey(role, down = false, firstPress = true, onFirstPress = first)

    @Test
    fun otherKeysAlwaysPass() {
        val keys = WheelZoomKeys()
        assertEquals(Action.PASS to Action.PASS, keys.press(null))
        assertEquals(Action.PASS to Action.PASS, keys.press(Role.SIRI))
    }

    @Test
    fun aPassedDownKeepsItsReleaseAfterTheCallEnds() {
        val keys = WheelZoomKeys()
        assertEquals(Action.PASS, keys.onKey(Role.SIRI, true, true, onFirstPress = { null }))
        var actions = 0
        val consume = { actions++; Action.CONSUME }
        assertEquals(Action.PASS, keys.onKey(Role.SIRI, false, true, onFirstPress = consume))
        assertEquals(0, actions)
        assertEquals(Action.CONSUME to Action.CONSUME, keys.press(Role.SIRI, consume))
        assertEquals(1, actions)
    }

    @Test
    fun physicalPressStillOwnsReleaseIfTheBindingOrFeatureChanges() {
        val keys = WheelZoomKeys()
        val physical = "device-7-siri"
        assertEquals(Action.CONSUME, keys.onKey(Role.SIRI, true, true, physical) { Action.CONSUME })
        assertEquals(Action.CONSUME, keys.onKey(null, true, false, physical))
        assertEquals(Action.CONSUME, keys.onKey(null, false, true, physical))
        assertEquals(Action.PASS, keys.onKey(null, false, true, physical))
    }

    @Test
    fun learningDoesNotCaptureARepeatOrReleaseWhoseDownWasAlreadyPassed() {
        val keys = WheelZoomKeys()
        val physical = "unassigned-wheel-key"
        assertEquals(Action.PASS, keys.onKey(null, true, true, physical))
        var captures = 0
        val capture = { captures++; Action.CONSUME }
        assertEquals(Action.PASS, keys.onKey(null, true, false, physical, capture))
        assertEquals(Action.PASS, keys.onKey(null, false, true, physical, capture))
        assertEquals(0, captures)
        assertEquals(Action.CONSUME, keys.onKey(null, true, true, physical, capture))
        assertEquals(1, captures)
        assertEquals(Action.CONSUME, keys.onKey(null, false, true, physical))
    }

    @Test
    fun orphanRepeatsAndReleasesKeepTheCarsAction() {
        val keys = WheelZoomKeys()
        assertEquals(Action.PASS, keys.onKey(Role.SIRI, true, false, onFirstPress = { Action.CONSUME }))
        assertEquals(Action.PASS, keys.onKey(Role.SIRI, false, true, onFirstPress = { Action.CONSUME }))
    }

    @Test
    fun keysSurviveTheirStoredForm() {
        val key = WheelKey(305, 300, "simulate-keys")
        assertEquals(key, WheelKey.decode(key.encode()))
        // Only the first two separators split; a device name may contain one.
        assertEquals(WheelKey(291, 114, "a|b"), WheelKey.decode("291|114|a|b"))
        assertNull(WheelKey.decode(null))
        assertNull(WheelKey.decode("292|115"))
        assertNull(WheelKey.decode("x|115|simulate-keys"))
    }
}

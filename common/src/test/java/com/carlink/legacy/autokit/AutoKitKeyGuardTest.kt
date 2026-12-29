package com.carlink.legacy.autokit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10174: one wheel press reached the box twice, 1-10 ms apart (car log 2026-12-21).
class AutoKitKeyGuardTest {
    @Test fun theSamePressByASecondPathIsNotSentAgain() {
        val g = AutoKitKeyGuard()
        assertTrue(g.allow(AutoKitKeys.CMD_NEXT, 1_000))
        assertFalse(g.allow(AutoKitKeys.CMD_NEXT, 1_010))
    }

    @Test fun aSecondPressLaterIsSent() {
        val g = AutoKitKeyGuard()
        assertTrue(g.allow(AutoKitKeys.CMD_NEXT, 1_000))
        assertFalse(g.allow(AutoKitKeys.CMD_NEXT, 1_002))
        assertTrue(g.allow(AutoKitKeys.CMD_NEXT, 1_000 + AutoKitKeyGuard.SAME_PRESS_MS))
    }

    @Test fun anotherKeyIsAlwaysSent() {
        val g = AutoKitKeyGuard()
        assertTrue(g.allow(AutoKitKeys.CMD_NEXT, 1_000))
        assertTrue(g.allow(AutoKitKeys.CMD_PREV, 1_001))
        assertTrue(g.allow(AutoKitKeys.CMD_NEXT, 1_002))
    }

    @Test fun selectDownAndUpBothGo() {
        val g = AutoKitKeyGuard()
        assertTrue(g.allow(AutoKitKeys.CMD_SELECT_DOWN, 1_000))
        assertTrue(g.allow(AutoKitKeys.CMD_SELECT_UP, 1_050))
    }
}

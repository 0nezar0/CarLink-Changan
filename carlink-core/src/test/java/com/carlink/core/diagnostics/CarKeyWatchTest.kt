package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class CarKeyWatchTest {
    @Test fun aCoagentWheelKeyShowsItsNameAndState() {
        assertEquals("key com.coagent.intent.action.KEY_CHANGED Key_code=NEXT Key_state=DOWN",
            CarKeyWatch.describe("com.coagent.intent.action.KEY_CHANGED", mapOf("Key_state" to "DOWN", "Key_code" to "NEXT")))
    }

    @Test fun numbersAndFlagsAreShown() {
        assertEquals("key android.intent.action.C3_HARDKEY android.intent.extra.c3_hardkey_action=1 android.intent.extra.c3_hardkey_keycode=87 long=true",
            CarKeyWatch.describe("android.intent.action.C3_HARDKEY",
                mapOf("android.intent.extra.c3_hardkey_keycode" to 87, "android.intent.extra.c3_hardkey_action" to 1, "long" to true)))
    }

    @Test fun freeTextAndObjectsAreHidden() {
        assertEquals("<text>", CarKeyWatch.value("Now playing: Some Song"))
        assertEquals("<text>", CarKeyWatch.value("x".repeat(25)))
        assertEquals("<IntArray>", CarKeyWatch.value(intArrayOf(1)))
        assertEquals("null", CarKeyWatch.value(null))
    }

    @Test fun manyExtrasAreCapped() {
        val extras = (1..10).associate { "k$it" to it }
        assertEquals("key a k1=1 k10=10 k2=2 k3=3 k4=4 k5=5 k6=6 k7=7 +2 more", CarKeyWatch.describe("a", extras))
    }

    @Test fun watchesTheActions75PlayLearnsFrom() {
        assertEquals(true, "com.coagent.intent.action.KEY_CHANGED" in CarKeyWatch.ACTIONS)
        assertEquals(8, CarKeyWatch.ACTIONS.size)
    }
}

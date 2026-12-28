package com.shilapi.xcertplay.orchestration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One wheel press that reaches CarPlay twice must send one media button; deliberate presses all go. */
class MediaButtonGateTest {
    private var now = 10_000L
    private val gate = MediaButtonGate(clock = { now })
    private val next = 4
    private val previous = 5

    @Test fun theSameButtonFiveMillisLaterIsNotSentAgain() {
        assertNull(gate.repeatedAfterMillis(next))
        now += 5
        assertEquals(5L, gate.repeatedAfterMillis(next))
    }

    @Test fun theSameButtonTwoHundredMillisLaterIsNotSentAgain() {
        assertNull(gate.repeatedAfterMillis(next))
        now += 200
        assertEquals(200L, gate.repeatedAfterMillis(next))
    }

    @Test fun theSameButtonFiveHundredMillisLaterIsSent() {
        assertNull(gate.repeatedAfterMillis(next))
        now += 500
        assertNull(gate.repeatedAfterMillis(next))
    }

    @Test fun nextThenPreviousFiveMillisLaterAreBothSent() {
        assertNull(gate.repeatedAfterMillis(next))
        now += 5
        assertNull(gate.repeatedAfterMillis(previous))
    }

    @Test fun aRepeatDoesNotExtendTheWindow() {
        assertNull(gate.repeatedAfterMillis(next))
        now += 300
        assertEquals(300L, gate.repeatedAfterMillis(next))
        now += 150 // 450 ms after the press that was sent.
        assertNull(gate.repeatedAfterMillis(next))
    }
}

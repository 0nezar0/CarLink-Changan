package com.carlink.core.autokit

import com.carlink.core.autokit.AutoKitRecovery.Behind
import org.junit.Assert.assertEquals
import org.junit.Test

/** CarLink 10200: a box screen behind another one with no session (car log 2026-12-25 09:13:15 to 09:15:34). */
class AutoKitBehindTest {
    private fun behind(now: Long, absentSince: Long, attached: Boolean, auto: Boolean = true) =
        AutoKitRecovery.behind(now, absentSince, attached, auto)

    @Test fun aBoxThatNeverLeftChangesNothing() {
        assertEquals(Behind.WAIT, behind(900_000, 0, attached = true))
    }

    @Test fun theBoxComingBackShowsItsScreen() {
        // Away at 09:13:15, back at 09:14:42.
        assertEquals(Behind.WAIT, behind(80_000, 1_000, attached = false))
        assertEquals(Behind.SHOW, behind(88_000, 1_000, attached = true))
    }

    @Test fun aBoxThatStaysAwayGivesTheProjectionUp() {
        assertEquals(Behind.WAIT, behind(1_000 + AutoKitRecovery.BEHIND_WAIT_MS - 1, 1_000, attached = false))
        assertEquals(Behind.CLOSE, behind(1_000 + AutoKitRecovery.BEHIND_WAIT_MS, 1_000, attached = false))
    }

    @Test fun withAutomaticUsbOffTheScreenIsNotShownOverTheDriver() {
        assertEquals(Behind.CLOSE, behind(5_000, 1_000, attached = true, auto = false))
    }
}

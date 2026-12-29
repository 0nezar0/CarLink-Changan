package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// CarLink 10186: from the third refusal (phase 13) Home tells the driver to pair the iPhone again.
class AutoKitRefusalsTest {
    @Test fun thirdRefusalShowsTheHintAndAPictureClearsIt() {
        AutoKitRefusals.phase(8)
        assertNull(AutoKitRefusals.phase(13))
        assertNull(AutoKitRefusals.phase(13))
        assertEquals(true, AutoKitRefusals.phase(13))
        assertNull(AutoKitRefusals.phase(13))
        assertNull(AutoKitRefusals.phase(7))
        assertEquals(false, AutoKitRefusals.phase(8))
        assertNull(AutoKitRefusals.phase(8))
    }
}

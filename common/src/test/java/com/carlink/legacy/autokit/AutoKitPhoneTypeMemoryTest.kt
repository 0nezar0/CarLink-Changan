package com.carlink.legacy.autokit

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10173: reopened while the box holds its phone, the box sends the picture without a phone type.
// CarLink 10174: remembered with no time limit, until the phone or the box leaves.
class AutoKitPhoneTypeMemoryTest {
    @After fun reset() = AutoKitRecovery.forgetPhoneTypeForTest()

    @Test fun reopenedWithoutATypeFillsAsBefore() {
        AutoKitRecovery.phoneTypeSeen(5)
        val type = AutoKitRecovery.phoneTypeOrRemembered(null)
        assertEquals(5, type)
        assertTrue(AutoKitRecovery.cropsAndroidAutoBars(1920, 720, 1920, 1080, type))
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1920, 720, 1920, 1080, type))
    }

    @Test fun aReportedTypeWins() {
        AutoKitRecovery.phoneTypeSeen(5)
        assertEquals(3, AutoKitRecovery.phoneTypeOrRemembered(3))
    }

    @Test fun anUnknownTypeDoesNotForgetTheLastOne() {
        AutoKitRecovery.phoneTypeSeen(5)
        AutoKitRecovery.phoneTypeSeen(null)
        assertEquals(5, AutoKitRecovery.phoneTypeOrRemembered(null))
    }

    @Test fun forgottenWhenThePhoneOrTheBoxLeft() {
        AutoKitRecovery.phoneTypeSeen(5)
        AutoKitRecovery.phoneLeft()
        assertNull(AutoKitRecovery.phoneTypeOrRemembered(null))
        assertEquals(1280 to 720, AutoKitRecovery.layout(1920, 720, 1920, 1080, null)) // fit, as before
    }

    @Test fun nothingSeenKeepsAspectFit() {
        assertNull(AutoKitRecovery.phoneTypeOrRemembered(null))
    }
}

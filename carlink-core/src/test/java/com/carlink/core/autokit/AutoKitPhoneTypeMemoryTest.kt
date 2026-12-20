package com.carlink.core.autokit

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10173: reopened while the box holds its phone, the box sends the picture without a phone type.
class AutoKitPhoneTypeMemoryTest {
    @After fun reset() = AutoKitRecovery.forgetPhoneTypeForTest()

    @Test fun reopenedWithoutATypeFillsAsBefore() {
        AutoKitRecovery.phoneTypeSeen(5, 1_000)
        val type = AutoKitRecovery.phoneTypeOrRemembered(null, 60_000)
        assertEquals(5, type)
        assertTrue(AutoKitRecovery.cropsAndroidAutoBars(1920, 720, 1920, 1080, type))
        assertEquals(1920 to 1080, AutoKitRecovery.layout(1920, 720, 1920, 1080, type))
    }

    @Test fun aReportedTypeWins() {
        AutoKitRecovery.phoneTypeSeen(5, 0)
        assertEquals(3, AutoKitRecovery.phoneTypeOrRemembered(3, 1_000))
    }

    @Test fun forgottenWhenThePhoneLeftOrTooLate() {
        AutoKitRecovery.phoneTypeSeen(5, 0)
        assertNull(AutoKitRecovery.phoneTypeOrRemembered(null, AutoKitRecovery.REMEMBER_MS + 1))
        AutoKitRecovery.phoneTypeSeen(5, 0)
        AutoKitRecovery.phoneLeft()
        assertNull(AutoKitRecovery.phoneTypeOrRemembered(null, 1_000))
        assertEquals(1280 to 720, AutoKitRecovery.layout(1920, 720, 1920, 1080, null)) // fit, as before
    }

    @Test fun nothingSeenKeepsAspectFit() {
        assertNull(AutoKitRecovery.phoneTypeOrRemembered(null, 5_000))
    }
}

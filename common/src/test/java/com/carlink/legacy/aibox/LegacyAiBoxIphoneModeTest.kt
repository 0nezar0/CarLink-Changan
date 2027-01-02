package com.carlink.legacy.aibox

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacyAiBoxIphoneModeTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun matchesWiredCarPlayRefusalMessagesOnly() {
        assertTrue(LegacyAiBoxIphoneMode.isRefusalMessage("iPhone did not expose a complete CarPlay USB configuration"))
        assertTrue(LegacyAiBoxIphoneMode.isRefusalMessage("iPhone USB re-enumeration timed out after 30 seconds"))
        assertTrue(LegacyAiBoxIphoneMode.isRefusalMessage("Apple 0x51 vendor request returned STALL"))
        assertFalse(LegacyAiBoxIphoneMode.isRefusalMessage("iPhone USB permission was denied"))
        assertFalse(LegacyAiBoxIphoneMode.isRefusalMessage("Audio focus lost"))
        assertFalse(LegacyAiBoxIphoneMode.isRefusalMessage(null))
    }

    @Test
    fun wirelessOrDisabledNeverFlagsBoxRefusal() {
        LegacyAiBoxMode.setEnabled(ctx, false)
        assertFalse(LegacyAiBoxIphoneMode.isLikelyBoxRefusal(ctx, wireless = false, failureMessage = "0x51 STALL"))
        LegacyAiBoxMode.setEnabled(ctx, true)
        assertFalse(LegacyAiBoxIphoneMode.isLikelyBoxRefusal(ctx, wireless = true, failureMessage = "0x51 STALL"))
    }
}

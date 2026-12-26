package com.carlink.core.connection.aa

import com.andrerinas.openheadunit.HostIntegration
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class AaBoxDpiTrialTest {
    @Test fun onlyExplicitUsbStartGetsTheFixedDpi() {
        assertEquals(160, AaProtocol.densityOverrideForStart(AaProtocol.COMMAND_START_USB, true))
        assertNull(AaProtocol.densityOverrideForStart(AaProtocol.COMMAND_START_USB, false))
        assertNull(AaProtocol.densityOverrideForStart(AaProtocol.COMMAND_START_WIRELESS, true))
        assertNull(AaProtocol.densityOverrideForStart(AaProtocol.COMMAND_START_SELF, true))
    }

    @Test fun displayGetterUsesOverrideWithoutChangingItsNormalResult() {
        val old = HostIntegration.sessionDensityDpiOverride
        try {
            HostIntegration.sessionDensityDpiOverride = null
            val normal = HeadUnitScreenConfig.getDensityDpi()
            HostIntegration.sessionDensityDpiOverride = 160
            assertEquals(160, HeadUnitScreenConfig.getDensityDpi())
            HostIntegration.sessionDensityDpiOverride = null
            assertEquals(normal, HeadUnitScreenConfig.getDensityDpi())
        } finally {
            HostIntegration.sessionDensityDpiOverride = old
        }
    }
}

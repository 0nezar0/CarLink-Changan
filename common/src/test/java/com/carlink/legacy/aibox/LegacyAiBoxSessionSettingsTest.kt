package com.carlink.legacy.aibox

import android.content.Context
import com.andrerinas.openheadunit.utils.AutomaticDensity
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.LegacyWirelessPath
import com.carlink.legacy.ui.LegacySettingsPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacyAiBoxSessionSettingsTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @After
    fun resetDensityOverride() {
        AutomaticDensity.overridePercent = 0
        AutomaticDensity.sizeFactor = 1f
    }

    @Test
    fun aiBoxCustomSizePercentAppliesAndResetsOnDirectSession() {
        LegacySettingsPrefs.setProjectionSize(ctx, LegacySettingsPrefs.SIZE_MEDIUM)
        LegacySettingsPrefs.setAiBoxAaSize(ctx, LegacySettingsPrefs.AI_BOX_SIZE_CUSTOM)
        LegacySettingsPrefs.setAiBoxAaCustomPercent(ctx, 180)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = true)
        assertEquals(0, Settings(ctx).dpiPixelDensity)
        assertEquals(180, AutomaticDensity.overridePercent)
        assertEquals(180 / 135f, AutomaticDensity.sizeFactor, 0.001f)

        AutomaticDensity.loadSavedSize(ctx)
        assertEquals(180 / 135f, AutomaticDensity.sizeFactor, 0.001f)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = false)
        assertEquals(0, AutomaticDensity.overridePercent)
        assertEquals(135 / 135f, AutomaticDensity.sizeFactor, 0.001f)
    }

    @Test
    fun aiBoxMicSettingsOverrideAndRestoreDirectSettings() {
        val s = Settings(ctx)
        s.micInputSource = 2
        s.micEchoCanceler = true
        s.micNoiseSuppressor = false
        s.micAutoGainControl = true

        LegacySettingsPrefs.setAiBoxAaMicSource(ctx, 3)
        LegacySettingsPrefs.setAiBoxAaMicAec(ctx, false)
        LegacySettingsPrefs.setAiBoxAaMicNs(ctx, true)
        LegacySettingsPrefs.setAiBoxAaMicAgc(ctx, false)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = true)
        assertEquals(3, s.micInputSource)
        assertFalse(s.micEchoCanceler)
        assertTrue(s.micNoiseSuppressor)
        assertFalse(s.micAutoGainControl)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = false)
        assertEquals(2, s.micInputSource)
        assertTrue(s.micEchoCanceler)
        assertFalse(s.micNoiseSuppressor)
        assertTrue(s.micAutoGainControl)
    }
}

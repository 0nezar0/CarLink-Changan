package com.carlink.core.autokit

import android.app.Application
import com.carlink.core.settings.AudioLevels
import com.shilapi.xcertplay.airplay.AiBoxSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class AiBoxSettingsIsolationTest {
    @Test fun preferencesAreSeparateFromAutoKit() {
        val context = RuntimeEnvironment.getApplication()
        AutoKitCarPlaySize.setWidthMm(context, 300)
        AutoKitBoxAudio.setCallLevelDb(context, -3)
        AutoKitBoxAudio.setMicGainDb(context, 9)
        assertEquals(AiBoxSettings.AUTO, AiBoxSettings.widthMm(context))
        assertEquals(0, AiBoxSettings.callLevelDb(context))
        assertEquals(0, AiBoxSettings.micGainDb(context))

        AiBoxSettings.setWidthMm(context, 350)
        AiBoxSettings.setCallLevelDb(context, 6)
        AiBoxSettings.setMicGainDb(context, -6)
        assertEquals(350, AiBoxSettings.widthMm(context))
        assertEquals(6, AiBoxSettings.callLevelDb(context))
        assertEquals(-6, AiBoxSettings.micGainDb(context))
        assertEquals(300, AutoKitCarPlaySize.widthMm(context))
        assertEquals(-3, AutoKitBoxAudio.callLevelDb(context))
        assertEquals(9, AutoKitBoxAudio.micGainDb(context))
        assertEquals(AudioLevels.PLAYBACK_DB, AiBoxSettings.CALL_CHOICES)
        assertEquals(AudioLevels.MIC_DB, AiBoxSettings.MIC_CHOICES)
    }
}

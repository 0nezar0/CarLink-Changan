package com.carlink.core.autokit

import android.app.Application
import com.carlink.core.connection.CarPlaySettingsPolicy
import com.carlink.core.settings.AudioLevels
import com.carlink.core.settings.InterfaceSize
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
    private val context = RuntimeEnvironment.getApplication()

    @Test fun nothingChosenFollowsDirectWhateverAutoKitHas() {
        AutoKitCarPlaySize.setWidthMm(context, 300)
        AutoKitBoxAudio.setCallLevelDb(context, -3)
        AutoKitBoxAudio.setMicGainDb(context, 9)
        assertEquals(AiBoxSettings.SAME_AS_DIRECT, AiBoxSettings.widthMm(context))
        assertNull(AiBoxSettings.callLevelDb(context))
        assertNull(AiBoxSettings.micGainDb(context))
        assertNull(AiBoxSettings.nightModeKey(context))
    }

    @Test fun chosenValuesAreKeptAndCanGoBackToDirect() {
        AiBoxSettings.setCallLevelDb(context, 0)
        AiBoxSettings.setMicGainDb(context, -6)
        AiBoxSettings.setNightModeKey(context, "night")
        assertEquals(0, AiBoxSettings.callLevelDb(context))
        assertEquals(-6, AiBoxSettings.micGainDb(context))
        assertEquals("night", AiBoxSettings.nightModeKey(context))
        assertEquals(0, AutoKitBoxAudio.callLevelDb(context))
        AiBoxSettings.setCallLevelDb(context, null)
        assertNull(AiBoxSettings.callLevelDb(context))
    }

    @Test fun theSizesAndLevelsAreDirects() {
        assertEquals(listOf(AiBoxSettings.SAME_AS_DIRECT) + InterfaceSize.entries.mapNotNull(CarPlaySettingsPolicy::widthMm).sortedDescending(),
            AiBoxSettings.SIZE_CHOICES)
        assertEquals(AudioLevels.PLAYBACK_DB, AiBoxSettings.CALL_CHOICES)
        assertEquals(AudioLevels.MIC_DB, AiBoxSettings.MIC_CHOICES)
        val seen = List(5) { AiBoxSettings.cycleWidth(context); AiBoxSettings.widthMm(context) }
        assertEquals(AiBoxSettings.SIZE_CHOICES.drop(1) + AiBoxSettings.SAME_AS_DIRECT, seen)
    }
}

package com.carlink.core.settings

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.carlink.core.connection.aa.AaSessionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class AiBoxAndroidAutoSettingsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun clear() {
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("carlink_unified", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun defaultsAreCustom75PercentAndDirectsDefaults() {
        val v = AiBoxAndroidAutoSettings.load(context)
        assertEquals(AiBoxAndroidAutoSettings.Size.CUSTOM, v.size)
        assertEquals(75, v.percent)
        assertEquals(AiBoxAndroidAutoSettings.SAME_AS_DIRECT, v.resolutionId)
        assertEquals(0, v.mediaLevelDb)
        assertEquals(0, v.navigationLevelDb)
        assertEquals(0, v.micGainDb)
        assertEquals(0, v.micSource)
        assertFalse(v.micEchoCanceler)
        assertFalse(v.micNoiseSuppressor)
        assertFalse(v.micAutoGain)
    }

    @Test fun presetsUseDirectsPercentsAndCustomIsClampedToTheRange() {
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.SMALL)
        assertEquals(100, AiBoxAndroidAutoSettings.load(context).percent)
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.MEDIUM)
        assertEquals(135, AiBoxAndroidAutoSettings.load(context).percent)
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.CUSTOM, 60)
        assertEquals(60, AiBoxAndroidAutoSettings.load(context).percent)
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.CUSTOM, 20)
        assertEquals(AaSessionSettings.CUSTOM_PERCENT_RANGE.first, AiBoxAndroidAutoSettings.load(context).percent)
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.CUSTOM, 400)
        assertEquals(AaSessionSettings.CUSTOM_PERCENT_RANGE.last, AiBoxAndroidAutoSettings.load(context).percent)
    }

    @Test fun thePanelsSizeTileGoesThroughTheBoxsSizesAndLeavesDirectAlone() {
        val before = UnifiedSettingsStore(context).load()
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.CUSTOM, 60)
        val seen = List(5) { AiBoxAndroidAutoSettings.cycleSize(context); AiBoxAndroidAutoSettings.load(context).size }
        assertEquals(AiBoxAndroidAutoSettings.Size.entries.toList(), seen)
        assertEquals(60, AiBoxAndroidAutoSettings.load(context).percent)
        assertEquals(before, UnifiedSettingsStore(context).load())
    }

    @Test fun dayAndNightFollowDirectUntilChosenForTheBox() {
        val direct = mapOf<String, Any>(AaSessionSettings.NIGHT_MODE_KEY to 2)
        fun sent() = AiBoxAndroidAutoSettings.overlay(direct, AiBoxAndroidAutoSettings.load(context), stereoLights = true)[AaSessionSettings.NIGHT_MODE_KEY]
        assertEquals(2, sent())
        AiBoxAndroidAutoSettings.setDayNight(context, DayNight.DAY)
        assertEquals(1, sent())
        AiBoxAndroidAutoSettings.setDayNight(context, DayNight.AUTOMATIC)
        assertEquals(6, sent())
        assertEquals(DayNight.AUTOMATIC, UnifiedSettingsStore(context).load().dayNight)
    }

    @Test fun boxSettingsDoNotChangeDirectsSettings() {
        val store = UnifiedSettingsStore(context)
        store.save(store.load().copy(interfaceSize = InterfaceSize.LARGE, mediaLevelDb = -3, micGainDb = 6))
        AiBoxAndroidAutoSettings.saveSize(context, AiBoxAndroidAutoSettings.Size.CUSTOM, 60)
        AiBoxAndroidAutoSettings.saveMediaLevel(context, -9)
        AiBoxAndroidAutoSettings.saveMicGain(context, 12)
        val direct = store.load()
        assertEquals(InterfaceSize.LARGE, direct.interfaceSize)
        assertEquals(-3, direct.mediaLevelDb)
        assertEquals(6, direct.micGainDb)

        store.save(direct.copy(interfaceSize = InterfaceSize.SMALL, mediaLevelDb = 3))
        val box = AiBoxAndroidAutoSettings.load(context)
        assertEquals(60, box.percent)
        assertEquals(-9, box.mediaLevelDb)
        assertEquals(12, box.micGainDb)
    }

    @Test fun overlayReplacesSizeResolutionSoundAndMicrophoneForTheBox() {
        val direct = mapOf<String, Any>(
            AaSessionSettings.SIZE_PERCENT_KEY to 135, "dpi-pixel-density" to 200, "resolutionId" to 2,
            "media-volume-offset" to 0, AaSessionSettings.MIC_GAIN_KEY to 0,
        )
        val box = AiBoxAndroidAutoSettings.Values(
            size = AiBoxAndroidAutoSettings.Size.CUSTOM, customPercent = 75, resolutionId = 1,
            mediaLevelDb = -6, navigationLevelDb = 9, micGainDb = 6, micSource = 2,
            micEchoCanceler = true, micNoiseSuppressor = true, micAutoGain = true,
        )
        val out = AiBoxAndroidAutoSettings.overlay(direct, box)
        assertEquals(75, out[AaSessionSettings.SIZE_PERCENT_KEY])
        assertEquals(0, out["dpi-pixel-density"])
        assertEquals(1, out["resolutionId"])
        assertEquals(AudioLevels.aaOffsetPercent(-6), out["media-volume-offset"])
        assertEquals(9, out[AaSessionSettings.NAVIGATION_BOOST_KEY])
        assertEquals(6, out[AaSessionSettings.MIC_GAIN_KEY])
        assertEquals(2, out["mic-input-source"])
        assertEquals(true, out["mic-echo-canceler"])
        assertEquals(true, out["mic-noise-suppressor"])
        assertEquals(true, out["mic-auto-gain-control"])
        assertEquals("box", out[AiBoxAndroidAutoSettings.SETTINGS_SET_KEY])
        assertEquals("CUSTOM 75%", out[AiBoxAndroidAutoSettings.BOX_SIZE_LABEL_KEY])
    }

    @Test fun sameAsDirectKeepsTheSessionsResolution() {
        val out = AiBoxAndroidAutoSettings.overlay(mapOf("resolutionId" to 2), AiBoxAndroidAutoSettings.Values())
        assertEquals(2, out["resolutionId"])
        assertTrue(out[AaSessionSettings.SIZE_PERCENT_KEY] == 75)
    }
}

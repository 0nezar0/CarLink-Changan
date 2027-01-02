package com.carlink.core.settings

import android.app.Application
import android.content.Context
import com.andrerinas.openheadunit.utils.Settings
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AiBoxAndroidAutoSettingsTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val legacy get() = app.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE)
    private val direct get() = app.getSharedPreferences(Settings.PREFS_NAME, Context.MODE_PRIVATE)
    @Before fun clear() {
        listOf("aibox-aa-audio", "aibox-aa-audio.bak", "aibox-aa-audio.new").forEach {
            app.filesDir.resolve(it).delete()
        }
        legacy.edit().clear().commit()
        direct.edit().clear().commit()
    }

    @Test fun explicitValuesAndResetNeverWriteDirectPreferences() {
        direct.edit().putInt("mic-input-source", 2).putInt("night-mode", 1).commit()
        assertEquals(AiBoxAndroidAutoSettings.Values(), AiBoxAndroidAutoSettings.load(app))
        assertTrue(AiBoxAndroidAutoSettings.saveMediaLevel(app, -9))
        assertTrue(AiBoxAndroidAutoSettings.saveNavigationLevel(app, 12))
        assertTrue(AiBoxAndroidAutoSettings.saveMicGain(app, 6))
        assertTrue(AiBoxAndroidAutoSettings.saveMicSource(app, 4))
        assertTrue(AiBoxAndroidAutoSettings.saveMicEchoCanceler(app, false))
        assertTrue(AiBoxAndroidAutoSettings.saveMicNoiseSuppressor(app, true))
        assertTrue(AiBoxAndroidAutoSettings.saveMicAutoGain(app, true))
        assertTrue(AiBoxAndroidAutoSettings.saveNightMode(app, DayNight.NIGHT))
        assertEquals(AiBoxAndroidAutoSettings.Values(-9, 12, 6, 4, false, true, true, DayNight.NIGHT), AiBoxAndroidAutoSettings.load(app))
        assertFalse(AiBoxAndroidAutoSettings.saveMediaLevel(app, 13))
        assertFalse(AiBoxAndroidAutoSettings.saveMicSource(app, 5))
        assertTrue(AiBoxAndroidAutoSettings.saveMediaLevel(app, null))
        assertNull(AiBoxAndroidAutoSettings.load(app).mediaLevelDb)
        assertEquals(mapOf("mic-input-source" to 2, "night-mode" to 1), direct.all)
    }

    @Test fun restoresOnlyPreviouslyChosenSafeFieldsAndNeverResurrectsReset() {
        legacy.edit().putInt("media_level_db", 3).putString("day_night", "DAY")
            .putInt("dpi-pixel-density", 120).putInt("resolution_id", 4).commit()
        val values = AiBoxAndroidAutoSettings.load(app)
        assertEquals(AiBoxAndroidAutoSettings.Values(mediaLevelDb = 3, nightMode = DayNight.DAY), values)
        assertTrue(AiBoxAndroidAutoSettings.saveMediaLevel(app, null))
        assertNull(AiBoxAndroidAutoSettings.load(app).mediaLevelDb)
        assertEquals(DayNight.DAY, AiBoxAndroidAutoSettings.load(app).nightMode)
    }

    @Test fun runtimeGainMappingDoesNotDoubleApplyBoostOrModifyVideo() {
        val box = AiBoxAndroidAutoSettings.sessionValues(
            AiBoxAndroidAutoSettings.Values(mediaLevelDb = -6, navigationLevelDb = 12,
                micGainDb = -6, micSource = 4, nightMode = DayNight.AUTOMATIC), stereoLights = true)
        assertEquals(AudioLevels.aaOffsetPercent(-6), box.mediaOffset)
        assertEquals(0, box.mediaBoostDb)
        assertEquals(0, box.navigationOffset)
        assertEquals(12, box.navigationBoostDb)
        assertEquals(-6, box.micGainDb)
        assertEquals(4, box.micSource)
        assertEquals(6, box.nightMode)
        assertNull(box.micNoiseSuppressor)
        assertNull(AiBoxAndroidAutoSettings.sessionValues(AiBoxAndroidAutoSettings.Values(), true).nightMode)
    }
}

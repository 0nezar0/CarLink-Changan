package com.carlink.legacy.ui

import android.content.Context
import com.andrerinas.openheadunit.utils.AutomaticDensity
import com.shilapi.xcertplay.AirPlayPersistence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProjectionSizeSettingsTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private fun own() = ctx.getSharedPreferences("carlink_legacy_settings", Context.MODE_PRIVATE)
    private fun engine() = ctx.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE)

    @After fun reset() { AutomaticDensity.sizeFactor = 1f }

    @Test fun freshInstallUsesMediumForBothProjections() {
        LegacySettingsPrefs.seedEngine(ctx)
        assertEquals(LegacySettingsPrefs.SIZE_MEDIUM, LegacySettingsPrefs.interfaceSize(ctx))
        assertEquals(180, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_MEDIUM, LegacySettingsPrefs.androidAutoSize(ctx))
        assertEquals(135, LegacySettingsPrefs.androidAutoPercent(ctx))
    }

    @Test fun migrationKeepsEachEnginesPreviouslySavedSize() {
        own().edit().putBoolean("engine_seeded", true).putString("aa_size", "extra_large").commit()
        engine().edit().putInt("display_width_physical_mm", 220).commit()
        LegacySettingsPrefs.seedEngine(ctx)
        assertEquals(220, engine().getInt("display_width_physical_mm", 0))
        assertEquals("extra_large", own().getString("aa_size", null))
        assertEquals(LegacySettingsPrefs.SIZE_SMALL, LegacySettingsPrefs.interfaceSize(ctx))
        assertEquals(200, LegacySettingsPrefs.androidAutoPercent(ctx))

        LegacySettingsPrefs.setProjectionSize(ctx, LegacySettingsPrefs.SIZE_LARGE)
        LegacySettingsPrefs.seedEngine(ctx)
        assertEquals(150, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals("large", own().getString("aa_size", null))
    }

    @Test fun migrationKeepsCustomSizesAndCarriesOverTheOldestChoice() {
        LegacySettingsPrefs.setInterfacePercent(ctx, 150)
        LegacySettingsPrefs.setAndroidAutoPercent(ctx, 180)
        val width = AirPlayPersistence.loadWidthPhysicalMm(ctx)
        LegacySettingsPrefs.migrateProjectionSizes(ctx)
        assertEquals(width, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_CUSTOM, LegacySettingsPrefs.interfaceSize(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_CUSTOM, LegacySettingsPrefs.androidAutoSize(ctx))
        assertEquals(150, LegacySettingsPrefs.interfacePercent(ctx))
        assertEquals(180, LegacySettingsPrefs.androidAutoPercent(ctx))

        own().edit().clear().putString("ui_size", "large").commit()
        engine().edit().clear().commit()
        LegacySettingsPrefs.migrateProjectionSizes(ctx)
        assertEquals(150, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals("medium", own().getString("aa_size", null))
    }

    @Test fun unifiedChoiceReachesBothEnginesWithModernCarLinksValues() {
        LegacySettingsPrefs.seedEngine(ctx)
        val expected = listOf(
            Triple(LegacySettingsPrefs.SIZE_SMALL, 220, 100),
            Triple(LegacySettingsPrefs.SIZE_MEDIUM, 180, 135),
            Triple(LegacySettingsPrefs.SIZE_LARGE, 150, 165),
            Triple(LegacySettingsPrefs.SIZE_EXTRA_LARGE, 120, 200),
        )
        for ((size, width, percent) in expected) {
            LegacySettingsPrefs.setProjectionSize(ctx, size)
            assertEquals(width, AirPlayPersistence.loadWidthPhysicalMm(ctx))
            // A new process, or a phone plugged in without starting from Home.
            AutomaticDensity.sizeFactor = 1f
            AutomaticDensity.loadSavedSize(ctx)
            assertEquals(percent / 135f, AutomaticDensity.sizeFactor, 0.0001f)
            assertEquals(Math.round(160 * percent / 100f).toFloat(),
                AutomaticDensity.of(160, 1920, 1080).toFloat(), 1f)
        }
        LegacySettingsPrefs.setAndroidAutoPercent(ctx, 180)
        AutomaticDensity.loadSavedSize(ctx)
        assertEquals(180 / 135f, AutomaticDensity.sizeFactor, 0.0001f)
    }
}

package com.carlink.legacy.ui

import android.content.Context
import com.carlink.legacy.connection.AudioLevels
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayNightMode
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Every CarLink setting must land where the engine reads it; the first build only stored them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacySettingsPrefsTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private fun own() = ctx.getSharedPreferences("carlink_legacy_settings", Context.MODE_PRIVATE)

    @Test
    fun freshInstallGetsModernDefaults() {
        LegacySettingsPrefs.seedEngine(ctx)
        assertTrue(LegacySettingsPrefs.autoConnectBluetooth(ctx))
        assertTrue(LegacySettingsPrefs.autoConnectUsb(ctx))
        assertFalse(LegacySettingsPrefs.startOnBoot(ctx))
        assertEquals(LegacySettingsPrefs.METHOD_AUTOMATIC, LegacySettingsPrefs.connectionMethod(ctx))
        assertEquals(LegacySettingsPrefs.PICTURE_AUTO, LegacySettingsPrefs.picture(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_MEDIUM, LegacySettingsPrefs.interfaceSize(ctx))
        assertEquals(180, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals(LegacySettingsPrefs.DAY_NIGHT_AUTO, LegacySettingsPrefs.dayNight(ctx))
        assertEquals(LegacySettingsPrefs.DELAY_NORMAL, LegacySettingsPrefs.audioDelay(ctx))
        assertEquals(0, LegacySettingsPrefs.mediaLevelDb(ctx))
        assertTrue(LegacySettingsPrefs.sendCarLocation(ctx))
        assertTrue(LegacySettingsPrefs.androidAutoBack(ctx))
        assertEquals("CarLink", AirPlayPersistence.loadOemLabel(ctx))
        assertTrue(AirPlayPersistence.loadOnboardingCompleted(ctx))
    }

    @Test
    fun settingsReachTheEngine() {
        LegacySettingsPrefs.setStartOnBoot(ctx, true)
        assertTrue(AirPlayPersistence.loadAutoStartOnBoot(ctx))
        LegacySettingsPrefs.setPicture(ctx, LegacySettingsPrefs.PICTURE_BEST)
        assertEquals(60, AirPlayPersistence.loadFps(ctx))
        LegacySettingsPrefs.setPicture(ctx, LegacySettingsPrefs.PICTURE_LIGHT)
        assertEquals(75, AirPlayPersistence.loadDisplayScalePercent(ctx))
        assertEquals(30, AirPlayPersistence.loadFps(ctx))
        LegacySettingsPrefs.setInterfaceSize(ctx, LegacySettingsPrefs.SIZE_LARGE)
        assertEquals(150, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        LegacySettingsPrefs.setDayNight(ctx, LegacySettingsPrefs.DAY_NIGHT_SCHEDULE)
        assertEquals(CarPlayNightMode.SCHEDULE, AirPlayPersistence.loadCarPlayNightMode(ctx))
        LegacySettingsPrefs.setNavigationLevelDb(ctx, -6)
        assertEquals(50, AirPlayPersistence.loadNavigationVolumePercent(ctx))
        assertEquals(50, AirPlayPersistence.loadSiriVolumePercent(ctx))
        LegacySettingsPrefs.setCallAudioAsMedia(ctx, true)
        assertTrue(AirPlayPersistence.loadTelephonyDownlinkViaMusic(ctx))
        LegacySettingsPrefs.setSoundThroughCarBluetooth(ctx, true)
        assertTrue(AirPlayPersistence.loadCarBluetoothAudio(ctx))
        LegacySettingsPrefs.setRightHandDrive(ctx, true)
        assertTrue(AirPlayPersistence.loadRightHandDrive(ctx))
    }

    @Test
    fun everySizeReachesTheEngineAsItsOwnWidth() {
        val sizes = listOf(LegacySettingsPrefs.SIZE_SMALL to 220, LegacySettingsPrefs.SIZE_MEDIUM to 180,
            LegacySettingsPrefs.SIZE_LARGE to 150, LegacySettingsPrefs.SIZE_EXTRA_LARGE to 120)
        for ((size, width) in sizes) {
            LegacySettingsPrefs.setInterfaceSize(ctx, size)
            assertEquals(width, AirPlayPersistence.loadWidthPhysicalMm(ctx))
            assertEquals(size, LegacySettingsPrefs.interfaceSize(ctx))
        }
    }

    @Test
    fun everyLevelReadsBackAsChosen() {
        for (db in AudioLevels.PLAYBACK_DB) {
            LegacySettingsPrefs.setMediaLevelDb(ctx, db)
            assertEquals(db, LegacySettingsPrefs.mediaLevelDb(ctx))
        }
    }

    @Test
    fun seedingKeepsWhatTheDriverChoseInTheEngineAndRunsOnce() {
        AirPlayPersistence.saveWidthPhysicalMm(ctx, 250)
        AirPlayPersistence.saveWirelessHotspotMode(ctx, WirelessHotspotMode.MANUAL)
        own().edit().putBoolean("start_boot", true).apply()
        LegacySettingsPrefs.seedEngine(ctx)
        assertEquals(250, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals(LegacySettingsPrefs.METHOD_CAR_HOTSPOT, LegacySettingsPrefs.connectionMethod(ctx))
        assertTrue("a choice the first build only stored", AirPlayPersistence.loadAutoStartOnBoot(ctx))
        LegacySettingsPrefs.setStartOnBoot(ctx, false)
        LegacySettingsPrefs.seedEngine(ctx)
        assertFalse(LegacySettingsPrefs.startOnBoot(ctx))
    }

    @Test
    fun backupAndRestoreRoundTripsSettings() {
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_BYD)
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_ON)
        LegacySettingsPrefs.setScreenType(ctx, LegacySettingsPrefs.SCREEN_CAR)
        LegacySettingsPrefs.setInterfaceScale(ctx, 115)
        LegacySettingsPrefs.setHideAppStatusBar(ctx, true)
        val json = LegacySettingsPrefs.exportBackupJson(ctx)

        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_OFF)
        LegacySettingsPrefs.setScreenType(ctx, LegacySettingsPrefs.SCREEN_HANDHELD)
        LegacySettingsPrefs.setInterfaceScale(ctx, 85)
        LegacySettingsPrefs.setHideAppStatusBar(ctx, false)

        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, json))
        assertEquals(LegacySettingsPrefs.BRAND_BYD, LegacySettingsPrefs.carBrand(ctx))
        assertEquals(LegacySettingsPrefs.LITE_ON, LegacySettingsPrefs.liteMode(ctx))
        assertEquals(LegacySettingsPrefs.SCREEN_CAR, LegacySettingsPrefs.screenType(ctx))
        assertEquals(115, LegacySettingsPrefs.interfaceScale(ctx))
        assertTrue(LegacySettingsPrefs.hideAppStatusBar(ctx))
        assertFalse(LegacySettingsPrefs.importBackupJson(ctx, "{not-valid"))
    }
}

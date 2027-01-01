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
    fun wheelPlayPauseFollowsCarBrandUntilDriverChooses() {
        LegacySettingsPrefs.seedEngine(ctx)
        assertTrue(LegacySettingsPrefs.wheelCarKeepsPlayPause(ctx))
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        assertFalse(LegacySettingsPrefs.wheelCarKeepsPlayPause(ctx))
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_CHANGAN)
        assertTrue(LegacySettingsPrefs.wheelCarKeepsPlayPause(ctx))
        assertFalse(own().contains("wheel_car_keeps_play_pause"))
    }

    @Test
    fun driverChoiceForWheelPlayPauseWinsOverCarBrand() {
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_CHANGAN)
        LegacySettingsPrefs.setWheelCarKeepsPlayPause(ctx, false)
        for (brand in listOf(LegacySettingsPrefs.BRAND_CHANGAN, LegacySettingsPrefs.BRAND_OTHER)) {
            LegacySettingsPrefs.setCarBrand(ctx, brand)
            assertFalse(LegacySettingsPrefs.wheelCarKeepsPlayPause(ctx))
        }
        LegacySettingsPrefs.setWheelCarKeepsPlayPause(ctx, true)
        for (brand in listOf(LegacySettingsPrefs.BRAND_OTHER, LegacySettingsPrefs.BRAND_CHANGAN)) {
            LegacySettingsPrefs.setCarBrand(ctx, brand)
            assertTrue(LegacySettingsPrefs.wheelCarKeepsPlayPause(ctx))
        }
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
    fun musicOptionsStartAsInModernCarLinkAndAreKeptInABackup() {
        assertFalse(LegacySettingsPrefs.resumeMusic(ctx))
        assertFalse(LegacySettingsPrefs.resumeAfterAssistant(ctx))
        assertTrue(LegacySettingsPrefs.duckMusicForDirections(ctx))
        LegacySettingsPrefs.setResumeMusic(ctx, true)
        LegacySettingsPrefs.setResumeAfterAssistant(ctx, true)
        LegacySettingsPrefs.setDuckMusicForDirections(ctx, false)
        assertEquals(100, AirPlayPersistence.loadDuckVolumePercent(ctx))
        val backup = LegacySettingsPrefs.exportBackupJson(ctx)
        LegacySettingsPrefs.setResumeMusic(ctx, false)
        LegacySettingsPrefs.setResumeAfterAssistant(ctx, false)
        LegacySettingsPrefs.setDuckMusicForDirections(ctx, true)
        assertEquals(20, AirPlayPersistence.loadDuckVolumePercent(ctx))
        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, backup))
        assertTrue(LegacySettingsPrefs.resumeMusic(ctx))
        assertTrue(LegacySettingsPrefs.resumeAfterAssistant(ctx))
        assertFalse(LegacySettingsPrefs.duckMusicForDirections(ctx))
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
    fun aCustomSizeReachesBothEnginesAndTheBackup() {
        LegacySettingsPrefs.setInterfacePercent(ctx, 110)
        assertEquals(200, AirPlayPersistence.loadWidthPhysicalMm(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_CUSTOM, LegacySettingsPrefs.interfaceSize(ctx))
        LegacySettingsPrefs.setAndroidAutoPercent(ctx, 150)
        assertEquals(LegacySettingsPrefs.SIZE_CUSTOM, LegacySettingsPrefs.androidAutoSize(ctx))
        val backup = LegacySettingsPrefs.exportBackupJson(ctx)
        LegacySettingsPrefs.setInterfaceSize(ctx, LegacySettingsPrefs.SIZE_LARGE)
        LegacySettingsPrefs.setAndroidAutoSize(ctx, LegacySettingsPrefs.SIZE_SMALL)
        assertEquals(147, LegacySettingsPrefs.interfacePercent(ctx))
        assertEquals(100, LegacySettingsPrefs.androidAutoPercent(ctx))
        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, backup))
        assertEquals(110, LegacySettingsPrefs.interfacePercent(ctx))
        assertEquals(150, LegacySettingsPrefs.androidAutoPercent(ctx))
        LegacySettingsPrefs.setInterfacePercent(ctx, 999)
        assertEquals(100, AirPlayPersistence.loadWidthPhysicalMm(ctx))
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
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_ON)
        LegacySettingsPrefs.setInterfaceScale(ctx, 115)
        LegacySettingsPrefs.setHideAppStatusBar(ctx, true)
        val json = LegacySettingsPrefs.exportBackupJson(ctx)

        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_OFF)
        LegacySettingsPrefs.setInterfaceScale(ctx, 90)
        LegacySettingsPrefs.setHideAppStatusBar(ctx, false)

        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, json))
        assertEquals(LegacySettingsPrefs.BRAND_OTHER, LegacySettingsPrefs.carBrand(ctx))
        assertEquals(LegacySettingsPrefs.LITE_ON, LegacySettingsPrefs.liteMode(ctx))
        assertEquals(115, LegacySettingsPrefs.interfaceScale(ctx))
        assertTrue(LegacySettingsPrefs.hideAppStatusBar(ctx))
        assertFalse(LegacySettingsPrefs.importBackupJson(ctx, "{not-valid"))
    }

    @Test
    fun anAlteredBackupChangesNothing() {
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        assertFalse(LegacySettingsPrefs.importBackupJson(ctx, """{"schema":1,"car_brand":"changan","media_db":999}"""))
        assertEquals(LegacySettingsPrefs.BRAND_OTHER, LegacySettingsPrefs.carBrand(ctx))
        assertTrue("a key this version no longer has is skipped",
            LegacySettingsPrefs.importBackupJson(ctx, """{"schema":1,"car_brand":"changan","screen_type":"car"}"""))
        assertEquals(LegacySettingsPrefs.BRAND_CHANGAN, LegacySettingsPrefs.carBrand(ctx))
        LegacySettingsPrefs.setCarBrand(ctx, LegacySettingsPrefs.BRAND_OTHER)
        assertTrue("a backup of 19008 or earlier",
            LegacySettingsPrefs.importBackupJson(ctx, """{"schema":1,"car_brand":"changan_cs75"}"""))
        assertEquals(LegacySettingsPrefs.BRAND_CHANGAN, LegacySettingsPrefs.carBrand(ctx))
    }

    @Test
    fun aSavedBydBrandFallsBackToChangan() {
        own().edit().putString("car_brand", "byd").commit()
        assertEquals(LegacySettingsPrefs.BRAND_CHANGAN, LegacySettingsPrefs.carBrand(ctx))
        assertTrue("a backup that names BYD still restores",
            LegacySettingsPrefs.importBackupJson(ctx, """{"schema":1,"car_brand":"byd","lite_mode":"on"}"""))
        assertEquals(LegacySettingsPrefs.BRAND_CHANGAN, LegacySettingsPrefs.carBrand(ctx))
        assertEquals(LegacySettingsPrefs.LITE_ON, LegacySettingsPrefs.liteMode(ctx))
    }

    @Test
    fun carLinkFillsALargeScreenAsModernCarLinkDoes() {
        fun rowTitlePx(shortSide: Float) = 15 * CarLinkScale.factor(100, shortSide)
        for (short in listOf(480f, 600f, 720f)) assertEquals("$short", 28 * short / 810, rowTitlePx(short), 0.1f)
        assertEquals("a phone stays as it is", 1f, CarLinkScale.fit(412f), 0f)
        assertEquals("a sharp screen of the same pixels", 1.106f, CarLinkScale.fit(480f), 0.001f)
        assertEquals("a large tablet", 1.7f, CarLinkScale.fit(1600f), 0f)
    }

    @Test
    fun carLinkSizeNeverLeavesASmallScreenWithoutRoom() {
        assertEquals(1.3f, CarLinkScale.factor(130, 430f), 0.001f)
        assertEquals("800x480 keeps 320 dp", 1.438f, CarLinkScale.factor(130, 480f), 0.001f)
        assertEquals(1.125f, CarLinkScale.factor(130, 360f), 0.001f)
        assertEquals(1f, CarLinkScale.factor(130, 300f), 0.001f)
        assertEquals(0.85f, CarLinkScale.factor(85, 300f), 0.001f)
        LegacySettingsPrefs.setInterfaceScale(ctx, 90)
        val density = ctx.resources.displayMetrics.density
        assertEquals(density * 0.90f, CarLinkScale.wrap(ctx).resources.displayMetrics.density, 0.01f)
        assertEquals(density * 0.90f, CarLinkScale.themed(ctx).resources.displayMetrics.density, 0.01f)
        assertEquals("the projection keeps its own", density, ctx.resources.displayMetrics.density, 0f)
    }

    @Test
    fun oldSmallCarLinkSizeReadsAsTheMainEditionsSmall() {
        // Saved by Lite before Small became 90 %, as in the main edition.
        own().edit().putInt("interface_scale", 85).apply()
        assertEquals(90, LegacySettingsPrefs.interfaceScale(ctx))
        assertEquals(listOf(90, 100, 115, 130), LegacySettingsPrefs.INTERFACE_SCALES)

        LegacySettingsPrefs.setInterfaceScale(ctx, 115)
        val old = org.json.JSONObject(LegacySettingsPrefs.exportBackupJson(ctx)).put("interface_scale", 85).toString()
        assertEquals(85, org.json.JSONObject(old).getInt("interface_scale"))
        assertTrue("an old backup with 85 % still restores", LegacySettingsPrefs.importBackupJson(ctx, old))
        assertEquals(90, LegacySettingsPrefs.interfaceScale(ctx))
    }

    @Test
    fun visualEffectsOfferAutomaticLikeTheMainEdition() {
        assertEquals(LegacySettingsPrefs.RENDERING_AUTO, LegacySettingsPrefs.renderingChoice(ctx))
        val before = LegacySettingsPrefs.liteRendering(ctx)

        LegacySettingsPrefs.setRenderingChoice(ctx, LegacySettingsPrefs.RENDERING_AUTO)
        assertEquals("Automatic draws what the old default drew", before, LegacySettingsPrefs.liteRendering(ctx))

        LegacySettingsPrefs.setRenderingChoice(ctx, LegacySettingsPrefs.RENDERING_FULL)
        assertEquals(LegacySettingsPrefs.RENDERING_FULL, LegacySettingsPrefs.renderingChoice(ctx))
        assertFalse(LegacySettingsPrefs.liteRendering(ctx))

        LegacySettingsPrefs.setRenderingChoice(ctx, LegacySettingsPrefs.RENDERING_LITE)
        assertEquals(LegacySettingsPrefs.RENDERING_LITE, LegacySettingsPrefs.renderingChoice(ctx))
        assertTrue(LegacySettingsPrefs.liteRendering(ctx))

        // A choice saved by an earlier Lite stays as it was saved.
        own().edit().putBoolean("lite_rendering", false).apply()
        assertEquals(LegacySettingsPrefs.RENDERING_FULL, LegacySettingsPrefs.renderingChoice(ctx))
    }

    @Test
    fun automaticVisualEffectsSurviveABackupAndOldBackupsStayExplicit() {
        LegacySettingsPrefs.setRenderingChoice(ctx, LegacySettingsPrefs.RENDERING_AUTO)
        val backup = LegacySettingsPrefs.exportBackupJson(ctx)
        LegacySettingsPrefs.setRenderingChoice(ctx, LegacySettingsPrefs.RENDERING_LITE)
        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, backup))
        assertEquals(LegacySettingsPrefs.RENDERING_AUTO, LegacySettingsPrefs.renderingChoice(ctx))

        // A backup written before Automatic existed has only the boolean: it restores as Full or Lite.
        val old = org.json.JSONObject(backup).apply { remove("rendering_choice"); put("lite_rendering", false) }.toString()
        assertTrue(LegacySettingsPrefs.importBackupJson(ctx, old))
        assertEquals(LegacySettingsPrefs.RENDERING_FULL, LegacySettingsPrefs.renderingChoice(ctx))
    }
}

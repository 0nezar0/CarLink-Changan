package com.carlink.legacy.connection

import android.Manifest
import android.content.Context
import android.view.KeyEvent
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.connection.LegacySessionSettings.WirelessInputs
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.media.CarLinkMicrophone
import com.shilapi.xcertplay.network.ExistingWifiManager
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacySessionSettingsTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun automaticFollowsModernOrderAndAChoiceIsKept() {
        fun auto(hotspot: Boolean, wifi: Boolean, direct: Boolean = true) = LegacySessionSettings.choosePath(
            WirelessInputs(LegacySettingsPrefs.METHOD_AUTOMATIC, hotspot, wifi, direct))
        assertEquals(LegacyWirelessPath.SAME_WIFI, auto(hotspot = true, wifi = true))
        assertEquals(LegacyWirelessPath.CAR_HOTSPOT, auto(hotspot = true, wifi = false))
        assertEquals(LegacyWirelessPath.WIFI_DIRECT, auto(hotspot = false, wifi = false))
        assertEquals("no Wi-Fi Direct: ask for the hotspot", LegacyWirelessPath.CAR_HOTSPOT,
            auto(hotspot = false, wifi = false, direct = false))
        assertEquals(LegacyWirelessPath.WIFI_DIRECT, LegacySessionSettings.choosePath(
            WirelessInputs(LegacySettingsPrefs.METHOD_WIFI_DIRECT, hotspotReady = true, onSavedWifi = true, wifiDirect = true)))
    }

    @Test
    fun carPlayStartWritesTheChosenTransport() {
        LegacySettingsPrefs.setAudioDelay(ctx, LegacySettingsPrefs.DELAY_LOW)
        LegacySessionSettings.applyCarPlay(ctx, wireless = false, path = null)
        assertFalse("the cable button used to start the last way", AirPlayPersistence.loadWirelessEnabled(ctx))
        assertEquals(100, AirPlayPersistence.loadMediaBufferMillis(ctx))
        LegacySessionSettings.applyCarPlay(ctx, wireless = true, path = LegacyWirelessPath.WIFI_DIRECT)
        assertTrue(AirPlayPersistence.loadWirelessEnabled(ctx))
        assertEquals(WirelessHotspotMode.WIFI_P2P, AirPlayPersistence.loadWirelessHotspotMode(ctx))
        assertEquals(300, AirPlayPersistence.loadMediaBufferMillis(ctx))
    }

    @Test
    fun theWiredNetworkGoesFirstOnlyOverSameWifi() {
        fun wired(path: LegacyWirelessPath?): Boolean {
            LegacySessionSettings.applyCarPlay(ctx, wireless = path != null, path = path)
            return ExistingWifiManager.preferWired
        }
        assertFalse(wired(LegacyWirelessPath.SAME_WIFI))
        LegacySettingsPrefs.setSameWifiWired(ctx, true)
        assertTrue(wired(LegacyWirelessPath.SAME_WIFI))
        assertFalse(wired(LegacyWirelessPath.WIFI_DIRECT))
        assertFalse(wired(null))
    }

    @Test
    fun locationIsOnlyOnWithThePermission() {
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        LegacySessionSettings.applyCarPlay(ctx, wireless = false, path = null)
        assertFalse(AirPlayPersistence.loadLocationReportingEnabled(ctx))
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        LegacySessionSettings.applyCarPlay(ctx, wireless = false, path = null)
        assertTrue(AirPlayPersistence.loadLocationReportingEnabled(ctx))
    }

    @Test
    fun androidAutoGetsCarLinksSettingsAndNoSessionInheritsAnother() {
        AirPlayPersistence.saveManualHotspotSsid(ctx, "Car")
        AirPlayPersistence.saveManualHotspotPassphrase(ctx, "12345678")
        LegacySettingsPrefs.setRightHandDrive(ctx, true)
        LegacySettingsPrefs.setDayNight(ctx, LegacySettingsPrefs.DAY_NIGHT_NIGHT)
        LegacyAiBoxSettings.setFps(ctx, 60)
        LegacyAiBoxSettings.setCodec(ctx, LegacyAiBoxSettings.CODEC_H264)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = true, path = LegacyWirelessPath.CAR_HOTSPOT, aiBox = false)
        var s = Settings(ctx)
        assertEquals(1, s.nativeApTransport)
        assertTrue("the phone's head unit server is looked for too", s.carlinkHeadUnitServerProbe)
        assertEquals("Car", s.hotspotSsid)
        assertEquals(30, s.fpsLimit)
        assertEquals("Auto", s.videoCodec)
        assertTrue(s.rightHandDrive)
        assertEquals(Settings.NightMode.NIGHT, s.nightMode)
        assertEquals(KeyEvent.KEYCODE_BACK, s.keyCodes[KeyEvent.KEYCODE_BACK])

        LegacySettingsPrefs.setAndroidAutoBack(ctx, false)
        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = true)
        s = Settings(ctx)
        assertEquals(0, s.nativeApTransport)
        assertFalse("not beside a cable", s.carlinkHeadUnitServerProbe)
        assertEquals("", s.hotspotSsid)
        assertEquals(60, s.fpsLimit)
        assertEquals("H.264", s.videoCodec)
        assertNull(s.keyCodes[KeyEvent.KEYCODE_BACK])
    }

    @Test
    fun anAiBoxUsesItsOwnSettingsAndADirectPhoneKeepsIts() {
        LegacySettingsPrefs.setMediaLevelDb(ctx, 0)
        LegacySettingsPrefs.setNavigationLevelDb(ctx, 0)
        LegacySettingsPrefs.setMicGainDb(ctx, 0)
        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = true)
        assertEquals("as direct until chosen", 0, Settings(ctx).mediaVolumeOffset)

        LegacySettingsPrefs.setAiBoxAaSize(ctx, 200)
        LegacySettingsPrefs.setAiBoxAaResolution(ctx, 2)
        val quieter = AudioLevels.PLAYBACK_DB.first { it < 0 }
        LegacySettingsPrefs.setAiBoxAaMediaDb(ctx, quieter)
        LegacySettingsPrefs.setAiBoxAaNavDb(ctx, quieter)
        LegacySettingsPrefs.setAiBoxAaMicDb(ctx, 6)
        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = true)
        var s = Settings(ctx)
        assertEquals(200, s.dpiPixelDensity)
        assertEquals(2, s.resolutionId)
        assertEquals(AudioLevels.aaOffsetPercent(quieter), s.mediaVolumeOffset)
        assertEquals(AudioLevels.aaOffsetPercent(quieter), s.navigationVolumeOffset)
        assertNotNull(CarLinkMicrophone.pcm)

        LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = false)
        s = Settings(ctx)
        assertEquals(0, s.dpiPixelDensity)
        assertEquals(0, s.resolutionId)
        assertEquals(0, s.mediaVolumeOffset)
        assertNull(CarLinkMicrophone.pcm)
    }

    @Test
    fun liteModeDrawsStraightToTheScreenAndOnlyShapesTheAutomaticPicture() {
        LegacySettingsPrefs.setPicture(ctx, LegacySettingsPrefs.PICTURE_AUTO)
        fun view(): Settings.ViewMode {
            LegacySessionSettings.applyAndroidAuto(ctx, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = false)
            return Settings(ctx).viewMode
        }
        assertEquals("off by default", Settings.ViewMode.TEXTURE, view())
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_ON)
        assertEquals(Settings.ViewMode.SURFACE, view())
        assertTrue(AirPlayPersistence.loadDirectSurfaceView(ctx))
        assertTrue(LegacySettingsPrefs.liteRendering(ctx))
        LegacySettingsPrefs.setPicture(ctx, LegacySettingsPrefs.PICTURE_BEST)
        assertEquals(Settings.ViewMode.TEXTURE, view())
        assertFalse(AirPlayPersistence.loadDirectSurfaceView(ctx))
        LegacySettingsPrefs.setPicture(ctx, LegacySettingsPrefs.PICTURE_AUTO)

        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_AUTO)
        assertFalse(LiteMode.inEffect(ctx))
        LiteMode.engage(ctx, "CarPlay")
        assertTrue("from the next connection", LiteMode.inEffect(ctx))
        LegacySettingsPrefs.setLiteMode(ctx, LegacySettingsPrefs.LITE_AUTO)
        assertFalse("choosing again starts afresh", LiteMode.inEffect(ctx))
        assertFalse(LiteMode.carPlayStall(0))
        assertFalse("too far apart", LiteMode.carPlayStall(200_000))
        assertTrue(LiteMode.carPlayStall(230_000))
    }

    @Test
    fun microphoneLevelScalesAndNormalLeavesTheEngineAlone() {
        LegacySettingsPrefs.setMicGainDb(ctx, 0)
        LegacySessionSettings.applyMicrophone(ctx)
        assertNull(CarLinkMicrophone.pcm)
        LegacySettingsPrefs.setMicGainDb(ctx, 6)
        LegacySessionSettings.applyMicrophone(ctx)
        val pcm = byteArrayOf(0xE8.toByte(), 0x03) // 1000
        assertNotNull(CarLinkMicrophone.pcm)
        CarLinkMicrophone.pcm!!.invoke(pcm, 0, 2)
        assertEquals(1995, (pcm[1].toInt() shl 8) or (pcm[0].toInt() and 0xff))
        LegacySettingsPrefs.setMicGainDb(ctx, 0)
        LegacySessionSettings.applyMicrophone(ctx)
    }
}

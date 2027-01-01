package com.carlink.legacy.ui

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.andrerinas.openheadunit.utils.Settings
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayDock
import com.carlink.legacy.connection.LegacyUsbCharging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The main edition's Advanced and Lab engine settings added to Lite's Settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LegacyEngineSettingsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun all(tab: LegacyEngineSettings.Tab, carPlay: Boolean) = LegacyEngineSettings.rows(tab, carPlay, lab = true)

    @Test fun labRowsShowOnlyOnceLabIsUnlocked() {
        val locked = LegacyEngineSettings.rows(LegacyEngineSettings.Tab.SOUND, carPlay = false, lab = false)
        assertFalse(locked.contains(LegacyEngineSettings.aaAac))
        assertTrue(all(LegacyEngineSettings.Tab.SOUND, false).contains(LegacyEngineSettings.aaAac))
        // Advanced rows of Android Auto sound: sink, separate, static focus, playback focus, buffer, queue, mic source, aec, ns, agc.
        assertEquals(10, locked.size)
        assertEquals(11, all(LegacyEngineSettings.Tab.SOUND, false).size)
    }

    @Test fun carPlayRowsWriteTheEnginesOwnPreferences() {
        LegacyEngineSettings.cpScale.write(context, 75)
        assertEquals(75, AirPlayPersistence.loadDisplayScalePercent(context))
        LegacyEngineSettings.cpDock.write(context, CarPlayDock.BOTTOM.ordinal)
        assertEquals(CarPlayDock.BOTTOM, CarPlayDock.load(context))
        LegacyEngineSettings.cpHideTop.write(context, 0)
        assertFalse(AirPlayPersistence.loadHideTopBar(context))
        LegacyEngineSettings.cpHideBottom.write(context, 0)
        assertFalse(AirPlayPersistence.loadHideBottomBar(context))
        LegacyEngineSettings.cpDirectOutput.write(context, 1)
        assertTrue(AirPlayPersistence.loadDirectSurfaceView(context))
        LegacyEngineSettings.cpMediaStream.write(context, 3)
        assertEquals(3, AirPlayPersistence.loadMediaAudioChannel(context))
        LegacyEngineSettings.cpNavStream.write(context, 5)
        assertEquals(5, AirPlayPersistence.loadNavigationAudioChannel(context))
        LegacyEngineSettings.cpFocus.write(context, 1)
        assertTrue(AirPlayPersistence.loadAudioFocusEnabled(context))
        LegacyEngineSettings.cpYield.write(context, 0)
        assertFalse(AirPlayPersistence.loadAudioFocusAutoYield(context))
        LegacyEngineSettings.cpFingers.write(context, 4)
        assertEquals(4, AirPlayPersistence.loadSettingsGestureFingers(context))
        LegacyEngineSettings.cpDebug.write(context, 1)
        assertTrue(AirPlayPersistence.loadDebugLogsEnabled(context))
    }

    @Test fun androidAutoRowsWriteTheReceiversOwnPreferences() {
        val s = Settings(context)
        LegacyEngineSettings.aaScreenMode.write(context, 0)
        assertEquals(Settings.FullscreenMode.NONE, s.fullscreenMode)
        LegacyEngineSettings.aaStretch.write(context, 1)
        assertTrue(s.stretchToFill)
        LegacyEngineSettings.aaSwDecode.write(context, 1)
        assertTrue(s.forceSoftwareDecoding)
        LegacyEngineSettings.aaSwDecoder.write(context, 0)
        assertEquals(Settings.SoftwareVideoDecoder.DEVICE_MEDIACODEC, s.softwareVideoDecoder)
        LegacyEngineSettings.aaSink.write(context, 0)
        assertFalse(s.enableAudioSink)
        LegacyEngineSettings.aaSeparate.write(context, 1)
        assertTrue(s.separateAudioStreams)
        LegacyEngineSettings.aaStaticFocus.write(context, 1)
        assertTrue(s.staticAudioFocus)
        LegacyEngineSettings.aaPlaybackFocus.write(context, 2)
        assertEquals(2, s.playbackFocusMode.value)
        LegacyEngineSettings.aaAudioBuffer.write(context, 2)
        assertEquals(2, s.audioLatencyMultiplier)
        LegacyEngineSettings.aaAudioQueue.write(context, 0)
        assertEquals(0, s.audioQueueCapacity)
        LegacyEngineSettings.aaMicSource.write(context, 3)
        assertEquals(3, s.micInputSource)
        LegacyEngineSettings.aaMicAec.write(context, 1)
        LegacyEngineSettings.aaMicNs.write(context, 1)
        LegacyEngineSettings.aaMicAgc.write(context, 1)
        assertTrue(s.micEchoCanceler && s.micNoiseSuppressor && s.micAutoGainControl)
        LegacyEngineSettings.aaAac.write(context, 1)
        assertTrue(s.useAacAudio)
        LegacyEngineSettings.aaRotary.write(context, 1)
        assertTrue(s.enableRotary)
        LegacyEngineSettings.aaMediaKeys.write(context, 2)
        assertEquals(2, s.mediaKeyRouting.value)
        LegacyEngineSettings.aaVersionExchange.write(context, 1)
        assertTrue(s.nativeWifiVersionExchange)
        LegacyEngineSettings.aaFpsCounter.write(context, 1)
        assertTrue(s.showFpsCounter)
    }

    @Test fun usbChargingOffersTheMainEditionsCurrentsAndDefaultsToNormal() {
        assertEquals(2400, LegacyUsbCharging.milliAmps(context))
        LegacyEngineSettings.cpUsbCharging.write(context, 1)
        assertEquals(1500, LegacyUsbCharging.milliAmps(context))
        assertEquals(1, LegacyEngineSettings.cpUsbCharging.read(context))
        LegacyUsbCharging.setChoice(context, LegacyUsbCharging.LOW)
        assertEquals(500, LegacyUsbCharging.milliAmps(context))
        LegacyUsbCharging.setChoice(context, "bogus")
        assertEquals(500, LegacyUsbCharging.milliAmps(context))
    }

    @Test fun everyRowLabelExists() {
        for (tab in LegacyEngineSettings.Tab.entries) for (cp in listOf(true, false)) for (row in all(tab, cp)) {
            assertTrue(context.getString(row.title).isNotBlank())
            assertTrue(context.getString(row.detail).isNotBlank())
            row.options?.forEach { assertTrue(context.getString(it.label).isNotBlank()) }
        }
    }
}

package com.andrerinas.openheadunit.utils

import android.app.Application
import android.content.Context
import com.andrerinas.openheadunit.HostIntegration
import com.andrerinas.openheadunit.aap.protocol.proto.Control
import com.andrerinas.openheadunit.decoder.VideoDecoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

private typealias AboveScreenResolution = Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType

/** CarLink: a 1440p stream on the CS75 Plus's 1920x720 panel, for the AI Box only ([HostIntegration.aboveScreenResolution]). */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE, qualifiers = "w1920dp-h720dp-land-mdpi")
class HeadUnitScreenConfigAboveScreenTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun newlyStartedApp() {
        context.getSharedPreferences(Settings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        HeadUnitScreenConfig.resetForTest()
        hardwareHevc(true)
    }

    @After fun restore() {
        HostIntegration.aboveScreenResolution = null
        hardwareHevc(null)
        HeadUnitScreenConfig.resetForTest()
    }

    private fun hardwareHevc(supported: Boolean?) {
        VideoDecoder::class.java.getDeclaredField("cachedHwHevcSupported").apply { isAccessible = true }.set(null, supported)
    }

    private fun announce(resolution: Settings.Resolution = Settings.Resolution._2560x1440): Settings {
        val settings = Settings(context).apply {
            resolutionId = resolution.id
            fullscreenMode = Settings.FullscreenMode.IMMERSIVE
        }
        HeadUnitScreenConfig.init(context, context.resources.displayMetrics, settings)
        HeadUnitScreenConfig.beginSession()
        return settings
    }

    private fun assertAsBefore() {
        assertEquals(AboveScreenResolution._1920x1080, HeadUnitScreenConfig.negotiatedResolutionType)
        assertEquals(0, HeadUnitScreenConfig.getWidthMargin())
        assertEquals(360, HeadUnitScreenConfig.getHeightMargin())
        assertEquals(1f, HeadUnitScreenConfig.getScaleX(), 0.001f)
        assertEquals(1.5f, HeadUnitScreenConfig.getScaleY(), 0.001f)
    }

    @Test fun theBoxGetsTheWholeWidthOfA1440pStream() {
        HostIntegration.aboveScreenResolution = { true }
        announce()

        assertEquals(AboveScreenResolution._2560x1440, HeadUnitScreenConfig.negotiatedResolutionType)
        assertEquals(0, HeadUnitScreenConfig.getWidthMargin())
        assertEquals(480, HeadUnitScreenConfig.getHeightMargin()) // 2560x960, the panel's shape
        assertEquals(1f, HeadUnitScreenConfig.getScaleX(), 0.001f)
        assertEquals(1.5f, HeadUnitScreenConfig.getScaleY(), 0.001f)
    }

    @Test fun withoutTheHostThePanelCapStays() {
        announce()
        assertAsBefore()
    }

    @Test fun withoutAHardwareHevcDecoderThePanelCapStays() {
        hardwareHevc(false)
        HostIntegration.aboveScreenResolution = { true }
        announce()
        assertAsBefore()
    }

    @Test fun theBoxesOther1080pChoiceIsUnchanged() {
        HostIntegration.aboveScreenResolution = { true }
        announce(Settings.Resolution._1920x1080)
        assertAsBefore()
    }

    @Test fun aRunningSessionKeepsItsShapeAndTheNextOneIsCappedAgain() {
        HostIntegration.aboveScreenResolution = { true }
        val settings = announce()

        HostIntegration.aboveScreenResolution = { false } // the box's settings were replaced by direct's
        HeadUnitScreenConfig.init(context, context.resources.displayMetrics, settings)
        assertEquals(AboveScreenResolution._2560x1440, HeadUnitScreenConfig.negotiatedResolutionType)
        assertEquals(480, HeadUnitScreenConfig.getHeightMargin())

        HeadUnitScreenConfig.unlockResolution()
        assertAsBefore()
    }
}

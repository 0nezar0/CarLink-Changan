package com.andrerinas.openheadunit.decoder

import android.app.Application
import com.andrerinas.openheadunit.HostIntegration
import com.andrerinas.openheadunit.utils.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The live Connection status must be written by the real decoder entry point, not only a helper. */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [32], manifest = Config.NONE)
class VideoDecoderConnectionStatusTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun incomingVideoPublishesLiveConnectionStatusWithoutASurface() {
        val settings = Settings(RuntimeEnvironment.getApplication())
        var nowNanos = 1_000_000_000L
        val decoder = VideoDecoder(settings, snapshotClockNanos = { nowNanos })
        // No platform codec capabilities are needed to test the snapshot publication path.
        VideoDecoder::class.java.getDeclaredField("codecTypePinned").apply { isAccessible = true }
            .setBoolean(decoder, true)
        val snapshot = java.io.File(files.root, "media.properties")
        val previous = HostIntegration.mediaSnapshotFile
        HostIntegration.mediaSnapshotFile = snapshot
        try {
            val frame = byteArrayOf(0, 0, 0, 1, 9, 0x10)
            decoder.decode(frame, 0, frame.size, false, "h264")
            assertTrue(snapshot.isFile)
            assertTrue("received=1" in snapshot.readLines())
            assertTrue("bytes=6" in snapshot.readLines())
            assertTrue("rendered=0" in snapshot.readLines())
            decoder.decode(frame, 0, frame.size, false, "h264")
            assertTrue("received=1" in snapshot.readLines()) // the 200 ms disk-write throttle still applies
            nowNanos += 250_000_000L
            decoder.decode(frame, 0, frame.size, false, "h264")
            val properties = java.util.Properties().apply { snapshot.inputStream().use { load(it) } }
            assertEquals("3", properties.getProperty("received"))
            assertEquals("18", properties.getProperty("bytes"))
            // The bundled decoder has no separate output loop; its real render callback must
            // update the snapshot even if no later input arrives.
            nowNanos += 250_000_000L
            VideoDecoder::class.java.getDeclaredMethod("onSoftwareFramesRendered", Int::class.javaPrimitiveType!!)
                .apply { isAccessible = true }.invoke(decoder, 2)
            assertTrue("rendered=2" in snapshot.readLines())
            // Surface churn must not clear the incoming totals.
            decoder.stop(DecoderStopPolicy.REASON_SURFACE_DESTROYED)
            nowNanos += 250_000_000L
            decoder.decode(frame, 0, frame.size, false, "h264")
            assertTrue("received=4" in snapshot.readLines())
            // A real disconnect must not carry the previous phone's counters into the next session.
            decoder.stop("test")
            VideoDecoder::class.java.getDeclaredField("codecTypePinned").apply { isAccessible = true }
                .setBoolean(decoder, true)
            nowNanos += 250_000_000L
            decoder.decode(frame, 0, frame.size, false, "h264")
            assertTrue("received=1" in snapshot.readLines())
            assertTrue("bytes=6" in snapshot.readLines())
        } finally {
            HostIntegration.mediaSnapshotFile = previous
            decoder.stop("test")
        }
    }
}

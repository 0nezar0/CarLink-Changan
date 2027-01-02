package com.shilapi.xcertplay.media

import com.shilapi.xcertplay.airplay.AudioCodecKind
import com.shilapi.xcertplay.airplay.AudioFormat
import com.shilapi.xcertplay.airplay.AudioStreamId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class AiBoxMediaBufferIsolationTest {
    private fun renderer(sink: AndroidMediaSink, channel: Int, audioType: String = "media"): Any {
        val create = AndroidMediaSink::class.java.getDeclaredMethod(
            "audioRenderer", AudioStreamId::class.java, AudioFormat::class.java
        ).apply { isAccessible = true }
        return create.invoke(sink, AudioStreamId(channel, audioType),
            AudioFormat(AudioCodecKind.LPCM, 48_000, 1, channel, audioType))
    }

    private fun buffer(renderer: Any): Int =
        renderer.javaClass.getDeclaredField("mediaBufferMillis").apply { isAccessible = true }.getInt(renderer)

    @Test fun preStreamOverrideIsSinkLocalAndNeverChangesExistingRenderer() {
        val identified = AndroidMediaSink(mediaBufferMillis = 300)
        val direct = AndroidMediaSink(mediaBufferMillis = 300)
        try {
            identified.configureAiBoxMediaBufferBeforeStreams(500)
            val old = renderer(identified, 96)
            assertEquals(500, buffer(old))
            assertEquals(300, buffer(renderer(direct, 96)))
            assertEquals(300, buffer(renderer(identified, 98, "telephony")))
            assertEquals(300, buffer(renderer(identified, 99, "navigation")))
            identified.configureAiBoxMediaBufferBeforeStreams(null)
            assertEquals(500, buffer(old))
            assertEquals(300, buffer(renderer(identified, 97)))
        } finally {
            identified.close()
            direct.close()
        }
    }

    @Test fun nullBeforeStreamsClearsOverrideAndPreservesDirectBaseline() {
        val sink = AndroidMediaSink(mediaBufferMillis = 100)
        try {
            sink.configureAiBoxMediaBufferBeforeStreams(500)
            sink.configureAiBoxMediaBufferBeforeStreams(null)
            assertEquals(100, buffer(renderer(sink, 96)))
        } finally { sink.close() }
    }
}

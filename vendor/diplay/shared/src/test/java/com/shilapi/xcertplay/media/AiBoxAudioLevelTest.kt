package com.shilapi.xcertplay.media

import org.junit.Assert.assertEquals
import org.junit.Test

class AiBoxAudioLevelTest {
    @Test fun explicitBoxAudioDoesNotStackWithDirectGainAndZeroIsNeutral() {
        val oldPlayback = HostAudio.playbackPcm
        val oldMicrophone = HostAudio.microphonePcm
        val events = mutableListOf<String>()
        val pcm = ByteArray(8)
        val box: (ByteArray, Int, Int) -> Unit = { _, _, _ -> events += "box" }
        try {
            HostAudio.playbackPcm = { channel, _, _, _ -> events += channel }
            HostAudio.microphonePcm = { _, _, _ -> events += "mic" }
            HostAudio.applySessionPlayback("PHONE", null, null, pcm, 0, 8)
            HostAudio.applySessionPlayback("PHONE", 0, null, pcm, 0, 8)
            HostAudio.applySessionPlayback("PHONE", 3, box, pcm, 0, 8)
            HostAudio.applySessionPlayback("MEDIA", 3, box, pcm, 0, 8)
            HostAudio.applySessionMicrophone(null, null, pcm, 0, 8)
            HostAudio.applySessionMicrophone(0, null, pcm, 0, 8)
            HostAudio.applySessionMicrophone(6, box, pcm, 0, 8)
            assertEquals(listOf("PHONE", "box", "MEDIA", "mic", "box"), events)
        } finally {
            HostAudio.playbackPcm = oldPlayback
            HostAudio.microphonePcm = oldMicrophone
        }
    }
}

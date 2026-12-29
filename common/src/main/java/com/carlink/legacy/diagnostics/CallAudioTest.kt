package com.carlink.legacy.diagnostics

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import com.carlink.legacy.connection.AudioLevels
import kotlin.math.abs

/**
 * Diagnostics › Test call audio, as in modern CarLink: records five seconds from the microphone calls
 * use, applies the driver's microphone level and plays them back the way calls play. Works from Android 4.4.
 */
object CallAudioTest {
    const val SECONDS = 5
    private const val RATE = 16_000
    /** About -50 dBFS: below this the microphone heard nothing useful. */
    private const val SILENT_PEAK = 100
    private const val CLIPPED_PEAK = 32_600

    enum class Phase { RECORDING, PLAYING }
    enum class Outcome { DONE, CLIPPED, SILENT, FAILED }
    class Result(val outcome: Outcome, val peakPercent: Int = 0)

    /** Blocks for about ten seconds. The caller checks the microphone permission; [stop] ends it early. */
    @SuppressLint("MissingPermission")
    fun run(micGainDb: Int, callsAsMedia: Boolean, stop: () -> Boolean, onPhase: (Phase) -> Unit): Result {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return Result(Outcome.FAILED)
        val pcm = ByteArray(RATE * 2 * SECONDS)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
        }.getOrNull() ?: return Result(Outcome.FAILED)
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return Result(Outcome.FAILED)
            onPhase(Phase.RECORDING)
            recorder.startRecording()
            var filled = 0
            while (filled < pcm.size && !stop()) {
                val read = recorder.read(pcm, filled, minOf(pcm.size - filled, 3200))
                if (read <= 0) return Result(Outcome.FAILED)
                filled += read
            }
        } catch (_: IllegalStateException) {
            return Result(Outcome.FAILED)
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        AudioLevels.scalePcm16(pcm, 0, pcm.size, AudioLevels.linear(micGainDb))
        val peak = peak(pcm)
        if (peak < SILENT_PEAK) return Result(Outcome.SILENT)
        if (stop()) return Result(Outcome.DONE)
        val track = runCatching { track(callsAsMedia, pcm.size) }.getOrNull() ?: return Result(Outcome.FAILED)
        try {
            track.write(pcm, 0, pcm.size)
            onPhase(Phase.PLAYING)
            track.play()
            var waited = 0
            while (waited < SECONDS * 1000 + 300 && !stop()) { Thread.sleep(100); waited += 100 }
        } catch (_: IllegalStateException) {
            return Result(Outcome.FAILED)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
        return Result(if (peak >= CLIPPED_PEAK) Outcome.CLIPPED else Outcome.DONE, peak * 100 / Short.MAX_VALUE)
    }

    private fun track(callsAsMedia: Boolean, bytes: Int): AudioTrack =
        if (Build.VERSION.SDK_INT >= 21) AudioTrack(
            AudioAttributes.Builder().setUsage(if (callsAsMedia) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
            bytes, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
        else @Suppress("DEPRECATION") AudioTrack(if (callsAsMedia) AudioManager.STREAM_MUSIC else AudioManager.STREAM_VOICE_CALL,
            RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, bytes, AudioTrack.MODE_STATIC)

    /** The largest absolute sample of 16-bit little-endian [pcm]. */
    fun peak(pcm: ByteArray): Int {
        var peak = 0
        for (i in 0 until pcm.size - 1 step 2) peak = maxOf(peak, abs((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)))
        return peak
    }
}

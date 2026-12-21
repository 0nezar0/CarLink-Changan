package com.carlink.core.autokit

import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * CarLink 10177, diagnostic only: on calls through AutoKit neither side heard the other (owner's
 * report; car log 2026-12-21: box command 503, then 1 "start recording", call audio 8000Hz/1, then 2).
 * From the box's record start (or call start) to its stop this reports both directions every
 * [everyMs]: the microphone CarLink sends (frames sent and skipped, level) and the sound the box
 * sends (frames, whether they reached the speaker, level). Nothing sent or played changes.
 */
class AutoKitCallAudioReport(private val everyMs: Long = REPORT_MS) {

    private class Pcm {
        var frames = 0; var missed = 0; var short = 0
        var sumSquares = 0.0; var samples = 0L; var peak = 0
        fun add(pcm: ByteArray, off: Int, len: Int) {
            var i = off
            val end = off + len
            while (i + 1 < end) {
                val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toInt()
                sumSquares += s.toDouble() * s
                val a = if (s < 0) -s else s
                if (a > peak) peak = a
                samples++
                i += 2
            }
        }
        fun level() = "rms=" + db(if (samples > 0) sqrt(sumSquares / samples) else 0.0) + "dBFS peak=" + db(peak.toDouble()) + "dBFS"
        fun clear() { frames = 0; missed = 0; short = 0; sumSquares = 0.0; samples = 0; peak = 0 }
    }

    @Volatile private var active = false
    /** Whether a call report is running (so the caller can skip building its label). */
    val running: Boolean get() = active
    private var startedAt = 0L
    private var windowAt = 0L
    private val mic = Pcm()
    private val heard = Pcm()
    private var heardLabel = "none"
    private var micSent = 0; private var micSkipped = 0
    private var heardFrames = 0; private var heardNotPlayed = 0; private var heardShort = 0

    /** A record start or call start from the box ([cause]); null when a report is already running. */
    @Synchronized fun start(now: Long, micOn: Boolean, cause: String): String? {
        if (active) return null
        reset(); active = true; startedAt = now; windowAt = now
        return "call audio: start ($cause), microphone " + (if (micOn) "on" else "OFF") +
            ", sending 16000Hz/1 decodeType=" + CarPlayBoxMessages.DECODE_TYPE_MIC
    }

    /** One microphone frame of 16-bit little-endian PCM, [wasSent] when the whole frame was written. */
    @Synchronized fun mic(pcm: ByteArray, length: Int, wasSent: Boolean, now: Long): String? {
        if (!active) return null
        if (wasSent) { mic.frames++; micSent++ } else { mic.missed++; micSkipped++ }
        mic.add(pcm, 0, length)
        return due(now)
    }

    /**
     * One frame of sound from the box on [label] (channel and format); [written] is what the
     * speaker took: negative when nothing was played, less than [len] when part was dropped.
     */
    @Synchronized fun heard(label: String, pcm: ByteArray, off: Int, len: Int, written: Int, now: Long): String? {
        if (!active) return null
        heardLabel = label
        heard.frames++; heardFrames++
        if (written < 0) { heard.missed++; heardNotPlayed++ } else if (written < len) { heard.short++; heardShort++ }
        heard.add(pcm, off, len)
        return due(now)
    }

    /** A record stop or call stop from the box ([cause]); null when no report is running. */
    @Synchronized fun stop(now: Long, cause: String): String? {
        if (!active) return null
        val line = "call audio: stop ($cause) after " + ((now - startedAt) / 1000) + "s, mic sent=" + micSent +
            " skipped=" + micSkipped + " | box " + heardLabel + " frames=" + heardFrames + " notPlayed=" + heardNotPlayed +
            " partlyPlayed=" + heardShort
        reset()
        return line
    }

    @Synchronized fun reset() {
        active = false; mic.clear(); heard.clear(); heardLabel = "none"
        micSent = 0; micSkipped = 0; heardFrames = 0; heardNotPlayed = 0; heardShort = 0
    }

    private fun due(now: Long): String? {
        if (now - windowAt < everyMs) return null
        val line = "call audio: " + ((now - startedAt) / 1000) + "s mic sent=" + mic.frames + " skipped=" + mic.missed +
            " " + mic.level() + " | box " + heardLabel + " frames=" + heard.frames + " notPlayed=" + heard.missed +
            " partlyPlayed=" + heard.short + " " + heard.level()
        windowAt = now; mic.clear(); heard.clear()
        return line
    }

    companion object {
        const val REPORT_MS = 5_000L
        const val BOX_CMD_RECORD_START = 1
        const val BOX_CMD_RECORD_STOP = 2
        /** Audio commands inside a box audio frame (as open CPC200 implementations name them). */
        const val AUDIO_CMD_CALL_START = 4
        const val AUDIO_CMD_CALL_STOP = 5

        /** dB relative to 16-bit full scale, whole numbers, "-inf" for silence (locale-free). */
        fun db(value: Double): String =
            if (value < 1.0) "-inf" else (20 * log10(value / 32768.0)).roundToInt().toString()
    }
}

package com.carlink.core.autokit

import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * CarLink 10177, diagnostic only: on calls through AutoKit the caller did not hear the driver
 * (car log 2026-12-21: box command 503, then 1 "start recording", call audio 8000Hz/1, then 2).
 * Between the box's record start and stop this reports what CarLink sends as the microphone:
 * frames sent, frames skipped and the level, every [everyMs]. Nothing sent to the box changes.
 */
class AutoKitCallMicReport(private val everyMs: Long = REPORT_MS) {
    private var active = false
    private var startedAt = 0L
    private var windowAt = 0L
    private var sent = 0
    private var skipped = 0
    private var totalSent = 0
    private var totalSkipped = 0
    private var sumSquares = 0.0
    private var samples = 0L
    private var peak = 0

    /** The box asked to start recording; [micOn] is whether CarLink's microphone is running. */
    @Synchronized fun start(now: Long, micOn: Boolean): String {
        reset(); active = true; startedAt = now; windowAt = now
        return "call microphone: record start, microphone " + (if (micOn) "on" else "OFF") +
            ", sending 16000Hz/1 decodeType=" + CarPlayBoxMessages.DECODE_TYPE_MIC
    }

    /** One microphone frame of 16-bit little-endian PCM; a line to log once [everyMs] has passed. */
    @Synchronized fun frame(pcm: ByteArray, length: Int, wasSent: Boolean, now: Long): String? {
        if (!active) return null
        if (wasSent) { sent++; totalSent++ } else { skipped++; totalSkipped++ }
        var i = 0
        while (i + 1 < length) {
            val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toInt()
            sumSquares += s.toDouble() * s
            val a = if (s < 0) -s else s
            if (a > peak) peak = a
            samples++
            i += 2
        }
        if (now - windowAt < everyMs) return null
        val line = "call microphone: " + ((now - startedAt) / 1000) + "s sent=" + sent + " skipped=" + skipped +
            " level rms=" + db(if (samples > 0) sqrt(sumSquares / samples) else 0.0) + "dBFS peak=" + db(peak.toDouble()) + "dBFS"
        windowAt = now; sent = 0; skipped = 0; sumSquares = 0.0; samples = 0; peak = 0
        return line
    }

    /** The box asked to stop recording; null when no start was seen. */
    @Synchronized fun stop(now: Long): String? {
        if (!active) return null
        val line = "call microphone: record stop after " + ((now - startedAt) / 1000) + "s, sent=" + totalSent +
            " skipped=" + totalSkipped
        reset()
        return line
    }

    @Synchronized fun reset() {
        active = false; sent = 0; skipped = 0; totalSent = 0; totalSkipped = 0
        sumSquares = 0.0; samples = 0; peak = 0
    }

    companion object {
        const val REPORT_MS = 5_000L
        const val BOX_CMD_RECORD_START = 1
        const val BOX_CMD_RECORD_STOP = 2

        /** dB relative to 16-bit full scale, whole numbers, "-inf" for silence (locale-free). */
        fun db(value: Double): String =
            if (value < 1.0) "-inf" else (20 * log10(value / 32768.0)).roundToInt().toString()
    }
}

package com.carlink.legacy.connection

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

/** The level choices and PCM math of modern CarLink (`com.carlink.core.settings.AudioLevels`). */
object AudioLevels {
    /**
     * Media, navigation and call levels. This engine's stream volume stops at 150 %, so +6 dB (200 %)
     * is left out rather than offered and silently cut.
     */
    val PLAYBACK_DB = listOf(-12, -9, -6, -3, 0, 3)
    val MIC_DB = listOf(-6, 0, 3, 6, 9, 12)

    fun linear(db: Int): Float = 10.0.pow(db / 20.0).toFloat()

    /** The engine's stream volume (percent, in its steps of 5) for [db]. */
    fun volumePercent(db: Int): Int = ((linear(db) * 20f).roundToInt() * 5).coerceIn(0, 150)

    /** The choice nearest to a stored stream volume. */
    fun dbForVolumePercent(percent: Int): Int = PLAYBACK_DB.minByOrNull { abs(volumePercent(it) - percent) } ?: 0

    /** The Android Auto receiver's volume offset (gain = 1 + offset / 100) for [db]. */
    fun aaOffsetPercent(db: Int): Int = ((linear(db) - 1f) * 100f).roundToInt().coerceIn(-100, 100)

    /** A scaler for [db], or null at 0 dB so the engine's path stays exactly as it was. */
    fun pcmGain(db: Int): ((ByteArray, Int, Int) -> Unit)? {
        if (db == 0) return null
        val gain = linear(db)
        return { data, offset, length -> scalePcm16(data, offset, length, gain) }
    }

    /** Scales 16-bit little-endian PCM in place; a boost bends the loudest peaks instead of cutting them. */
    fun scalePcm16(data: ByteArray, offset: Int, length: Int, gain: Float) {
        if (gain == 1f) return
        val end = offset + (length and 1.inv())
        var i = offset
        while (i < end) {
            val sample = (data[i + 1].toInt() shl 8) or (data[i].toInt() and 0xff)
            val boosted = sample * gain
            val scaled = (if (gain > 1f) softClip(boosted) else boosted).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            data[i] = scaled.toByte()
            data[i + 1] = (scaled shr 8).toByte()
            i += 2
        }
    }

    private fun softClip(x: Float): Float {
        val a = abs(x)
        if (a <= KNEE) return x
        val y = KNEE + ROOM * tanh((a - KNEE) / ROOM)
        return if (x < 0f) -y else y
    }

    private const val KNEE = 24_576f
    private const val ROOM = 32_767f - KNEE
}

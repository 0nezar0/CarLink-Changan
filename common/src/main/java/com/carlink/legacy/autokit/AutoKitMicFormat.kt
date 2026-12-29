package com.carlink.legacy.autokit

/**
 * CarLink 10178: the microphone format the box asks for. Car log 2026-12-21 (10177): at a call
 * the box sent audio command 3 (input config) with decodeType 3, 8000Hz mono, while CarLink kept
 * sending 16000Hz (decodeType 5); the microphone's level showed speech reaching the box, and the
 * caller heard nothing. The recorder keeps running at 16000Hz; at decodeType 3 every two samples
 * become one, through a [1 2 1]/4 filter. The call's stop (audio command 5) and a new session go
 * back to 16000Hz, the format the assistant is heard in.
 */
class AutoKitMicFormat {

    class Frame(val pcm: ByteArray, val length: Int, val decodeType: Int)

    @Volatile var decodeType = CarPlayBoxMessages.DECODE_TYPE_MIC
        private set
    private var previous = 0

    /** Follows an input config from the box; true when the format changed. Other types are ignored. */
    @Synchronized fun inputConfig(type: Int): Boolean {
        if (type != DECODE_TYPE_CALL && type != CarPlayBoxMessages.DECODE_TYPE_MIC) return false
        if (type == decodeType) return false
        decodeType = type; previous = 0
        return true
    }

    /** Back to 16000Hz; true when it was not already. */
    @Synchronized fun reset(): Boolean = inputConfig(CarPlayBoxMessages.DECODE_TYPE_MIC)

    /** [length] bytes of 16-bit little-endian PCM at 16000Hz, in the format the box asked for. */
    @Synchronized fun convert(pcm: ByteArray, length: Int): Frame {
        if (decodeType != DECODE_TYPE_CALL) return Frame(pcm, length, decodeType)
        val pairs = length / 4
        val out = ByteArray(pairs * 2)
        for (k in 0 until pairs) {
            val s0 = sample(pcm, 4 * k)
            val s1 = sample(pcm, 4 * k + 2)
            val y = (previous + 2 * s0 + s1) / 4
            previous = s1
            out[2 * k] = (y and 0xFF).toByte()
            out[2 * k + 1] = (y shr 8).toByte()
        }
        return Frame(out, out.size, decodeType)
    }

    private fun sample(pcm: ByteArray, i: Int): Int =
        ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toInt()

    companion object {
        /** 8000Hz mono, the format the box asks for at a call. */
        const val DECODE_TYPE_CALL = 3
        /** Audio command 3 inside a box audio frame: the microphone format the box wants. */
        const val AUDIO_CMD_INPUT_CONFIG = 3

        fun rate(decodeType: Int): Int = if (decodeType == DECODE_TYPE_CALL) 8000 else 16000
    }
}

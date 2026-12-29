package com.carlink.legacy.autokit

import com.carlink.legacy.autokit.LegacyAudioLevels as AudioLevels

/**
 * CarLink 10179: the Calls level from CarLink's settings ([AudioLevels.PLAYBACK_DB]) on the caller's
 * voice from the box. Owner, in the car on 10178: calls through the box work both ways, but the
 * caller is a bit quiet; the setting reached CarPlay and Android Auto but not the box. Only the call
 * stream (decodeType 3, 8000Hz mono) is scaled; music, directions and the assistant are not.
 */
class AutoKitCallLevel(val db: Int) {
    private val gain = AudioLevels.linear(db)

    /** Scales [len] bytes of [pcm] from [off] in place when they are call sound; true when it did. */
    fun apply(decodeType: Int, pcm: ByteArray, off: Int, len: Int): Boolean {
        if (db == 0 || decodeType != AutoKitMicFormat.DECODE_TYPE_CALL) return false
        AudioLevels.scalePcm16(pcm, off, len, gain)
        return true
    }
}

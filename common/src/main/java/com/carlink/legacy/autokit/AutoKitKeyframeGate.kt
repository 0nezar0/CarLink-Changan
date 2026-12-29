package com.carlink.legacy.autokit

/**
 * CarLink 10186: whether a video buffer can start a picture. A decoder that starts on, or goes on
 * after a dropped frame with, frames that only describe changes draws green and broken blocks until the
 * next full frame (owner: "the picture is sometimes green and broken"; car log 2026-12-22 23:31:52
 * `keyframe requested (input busy, dropped 1)` right as the iPhone's picture started).
 * For CarPlay, frames are held until a buffer that carries a full frame (H.264 IDR 5; H.265 IRAP
 * 16-21); a keyframe comes within 5 s.
 * CarLink 10190: the stream's setup alone (H.264 SPS 7, PPS 8; H.265 VPS/SPS/PPS 32-34) no longer
 * ends the wait: change-only frames after it draw broken blocks that stay until the screen redraws
 * (owner: broken picture a little after the start, gone when the screen is moved by hand). A setup
 * buffer still reaches the decoder ([carriesSetup]), which needs it before the full frame.
 */
object AutoKitKeyframeGate {
    fun startsPicture(buf: ByteArray, off: Int, len: Int, codec: AutoKitVideoCodec): Boolean =
        any(buf, off, len) { h -> if (codec == AutoKitVideoCodec.HEVC) ((h shr 1) and 0x3F) in 16..21 else (h and 0x1F) == 5 }

    /** Whether the buffer carries the stream's setup (parameter sets), which the decoder needs first. */
    fun carriesSetup(buf: ByteArray, off: Int, len: Int, codec: AutoKitVideoCodec): Boolean =
        any(buf, off, len) { h -> if (codec == AutoKitVideoCodec.HEVC) ((h shr 1) and 0x3F) in 32..34 else (h and 0x1F).let { it == 7 || it == 8 } }

    private inline fun any(buf: ByteArray, off: Int, len: Int, match: (Int) -> Boolean): Boolean {
        val end = (off + len).coerceAtMost(buf.size)
        var i = off
        while (i + 3 < end) {
            if (buf[i].toInt() == 0 && buf[i + 1].toInt() == 0 && buf[i + 2].toInt() == 1) {
                val header = buf[i + 3].toInt() and 0xFF
                if (match(header)) return true
                i += 3
            } else i++
        }
        return false
    }
}

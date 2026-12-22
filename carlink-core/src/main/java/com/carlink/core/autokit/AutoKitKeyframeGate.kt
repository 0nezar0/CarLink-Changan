package com.carlink.core.autokit

/**
 * CarLink 10186: whether a video buffer can start a picture. A decoder that starts on, or goes on
 * after a dropped frame with, frames that only describe changes draws green and broken blocks until the
 * next full frame (owner: "the picture is sometimes green and broken"; car log 2026-12-22 23:31:52
 * `keyframe requested (input busy, dropped 1)` right as the iPhone's picture started).
 * For CarPlay, frames are held until a buffer that carries a full frame or the stream's setup
 * (H.264: IDR 5, SPS 7, PPS 8; H.265: IRAP 16-21, VPS/SPS/PPS 32-34); a keyframe comes within 5 s.
 */
object AutoKitKeyframeGate {
    fun startsPicture(buf: ByteArray, off: Int, len: Int, codec: AutoKitVideoCodec): Boolean {
        val end = (off + len).coerceAtMost(buf.size)
        var i = off
        while (i + 3 < end) {
            if (buf[i].toInt() == 0 && buf[i + 1].toInt() == 0 && buf[i + 2].toInt() == 1) {
                val header = buf[i + 3].toInt() and 0xFF
                if (codec == AutoKitVideoCodec.HEVC) {
                    val type = (header shr 1) and 0x3F
                    if (type in 16..21 || type in 32..34) return true
                } else {
                    val type = header and 0x1F
                    if (type == 5 || type == 7 || type == 8) return true
                }
                i += 3
            } else i++
        }
        return false
    }
}

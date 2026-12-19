package com.shilapi.xcertplay.airplay

import com.shilapi.xcertplay.media.MediaCodecSupport

/** Parse the NAL length size from the config record. Treat lengths as unsigned and reject partial units. */
internal object AiBoxAccessUnits {
    fun lengthSize(codec: VideoCodec, config: ByteArray): Int {
        val index = if (codec == VideoCodec.H264) 4 else 21
        return if (config.size > index && config[0].toInt() == 1) (config[index].toInt() and 3) + 1 else 4
    }

    fun normalize(bytes: ByteArray, codec: VideoCodec, lengthSize: Int): ByteArray? {
        if (bytes.isEmpty() || lengthSize !in 1..4) return null
        // Try configured length prefixes first: a 4-byte length can itself begin 00 00 01.
        var offset = 0
        var count = 0
        while (offset < bytes.size) {
            if (bytes.size - offset < lengthSize) break
            var len = 0L
            repeat(lengthSize) { len = (len shl 8) or (bytes[offset++].toLong() and 255L) }
            if (len <= 0L || len > bytes.size - offset || !headerValid(bytes, offset, len.toInt(), codec)) break
            offset += len.toInt()
            count++
            if (offset == bytes.size) {
                if (lengthSize == 4) {
                    var p = 0
                    while (p < bytes.size) {
                        val n = (0..3).fold(0) { acc, i -> (acc shl 8) or (bytes[p+i].toInt() and 255) }
                        bytes[p] = 0; bytes[p+1] = 0; bytes[p+2] = 0; bytes[p+3] = 1
                        p += 4 + n
                    }
                    return bytes
                }
                val extra = count.toLong() * (4 - lengthSize)
                if (bytes.size.toLong() + extra > 8L * 1024 * 1024) return null
                val out = ByteArray(bytes.size + extra.toInt())
                var src = 0
                var dst = 0
                repeat(count) {
                    var n = 0
                    repeat(lengthSize) { n = (n shl 8) or (bytes[src++].toInt() and 255) }
                    out[dst+3] = 1
                    bytes.copyInto(out, dst+4, src, src+n)
                    src += n; dst += 4+n
                }
                return out
            }
        }
        // Firmware can already send Annex B. Accept only a complete sequence with valid NAL headers.
        fun prefix(pos: Int): Int {
            if (pos+3 > bytes.size || bytes[pos].toInt() != 0 || bytes[pos+1].toInt() != 0) return 0
            return if (bytes[pos+2].toInt() == 1) 3
                else if (pos+4 <= bytes.size && bytes[pos+2].toInt() == 0 && bytes[pos+3].toInt() == 1) 4 else 0
        }
        val firstPrefix = prefix(0)
        if (firstPrefix == 0) return null
        var start = 0
        while (start < bytes.size) {
            val marker = prefix(start)
            if (marker == 0) return null
            val nal = start + marker
            var end = nal
            while (end < bytes.size && prefix(end) == 0) end++
            if (!headerValid(bytes, nal, end-nal, codec)) return null
            start = end
        }
        // The existing decoder expects a 4-byte initial Annex B marker.
        return if (firstPrefix == 3) byteArrayOf(0) + bytes else bytes
    }

    private fun headerValid(bytes: ByteArray, start: Int, len: Int, codec: VideoCodec): Boolean {
        if (len < (if (codec == VideoCodec.H264) 1 else 2)) return false
        val head = bytes[start].toInt() and 255
        if (head and 128 != 0) return false
        return if (codec == VideoCodec.H264) (head and 31) in 1..23
            else bytes[start+1].toInt() and 7 != 0
    }

    fun randomAccess(bytes: ByteArray, codec: VideoCodec): Boolean = MediaCodecSupport.isRandomAccess(bytes, codec)
}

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

/**
 * CarLink: AI Box main-screen counters, one line per window instead of one per frame. They tell
 * apart a box that sends keyframes rarely or skips frames during a swipe (sender-time gaps) from
 * framing errors on this side (rejected) before any video fix is chosen. Diagnostic only.
 */
internal class AiBoxVideoMeter(private val windowNs: Long = 30_000_000_000L) {
    private var windowStartNs = 0L
    private var frames = 0
    private var keyframes = 0
    private var lastKeyframeNs = 0L
    private var maxKeyframeGapNs = 0L
    private var lastSenderNs = 0L
    private var maxSenderGapNs = 0L
    private var rejected = 0
    private var resyncs = 0
    private var resyncAtNs = 0L

    fun rejected(nowNs: Long, resync: Boolean) {
        rejected++
        if (resync) { resyncs++; resyncAtNs = nowNs }
    }

    /** Milliseconds from the last resync to this restore, or -1 without one. */
    fun restored(nowNs: Long): Long = if (resyncAtNs == 0L) -1L else (nowNs - resyncAtNs) / 1_000_000L

    fun frame(nowNs: Long, senderNs: Long, keyframe: Boolean): String? {
        if (windowStartNs == 0L) windowStartNs = nowNs
        frames++
        if (senderNs > 0L && lastSenderNs > 0L && senderNs > lastSenderNs) {
            maxSenderGapNs = maxOf(maxSenderGapNs, senderNs - lastSenderNs)
        }
        if (senderNs > 0L) lastSenderNs = senderNs
        if (keyframe) {
            keyframes++
            if (lastKeyframeNs != 0L) maxKeyframeGapNs = maxOf(maxKeyframeGapNs, nowNs - lastKeyframeNs)
            lastKeyframeNs = nowNs
        }
        if (nowNs - windowStartNs < windowNs) return null
        val line = "AIBox video window=${(nowNs - windowStartNs) / 1_000_000L}ms frames=$frames keyframes=$keyframes " +
            "maxKeyframeGapMs=${maxKeyframeGapNs / 1_000_000L} " +
            "sinceKeyframeMs=${if (lastKeyframeNs == 0L) -1 else (nowNs - lastKeyframeNs) / 1_000_000L} " +
            "maxSenderGapMs=${maxSenderGapNs / 1_000_000L} rejected=$rejected resyncs=$resyncs"
        windowStartNs = nowNs
        frames = 0; keyframes = 0; maxKeyframeGapNs = 0L; maxSenderGapNs = 0L; rejected = 0; resyncs = 0
        return line
    }
}

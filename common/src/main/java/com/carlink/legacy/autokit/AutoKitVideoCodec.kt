package com.carlink.legacy.autokit

/** Detect the actual Annex-B stream; do not guess an undocumented box codec command. */
enum class AutoKitVideoCodec(val mime: String) {
    AVC("video/avc"), HEVC("video/hevc");
    companion object {
        fun detect(data: ByteArray, offset: Int, length: Int): AutoKitVideoCodec? {
            val end = minOf(data.size, offset + length, offset + 4096)
            var i = offset
            while (i + 4 < end) {
                if (data[i] == 0.toByte() && data[i+1] == 0.toByte()) {
                    val n = when {
                        data[i+2] == 1.toByte() -> i+3
                        data[i+2] == 0.toByte() && data[i+3] == 1.toByte() -> i+4
                        else -> -1
                    }
                    if (n >= 0 && n+1 < end) {
                        val a = data[n].toInt() and 255
                        val b = data[n+1].toInt() and 255
                        // HEVC VPS is a distinct NAL header, layer 0 and nonzero temporal id.
                        if (a == 0x40 && b in 1..7) return HEVC
                        if (a and 0x1f == 7 && a and 0x80 == 0) return AVC
                    }
                }
                i++
            }
            return null
        }
    }
}

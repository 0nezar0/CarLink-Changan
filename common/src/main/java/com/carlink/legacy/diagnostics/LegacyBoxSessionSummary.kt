package com.carlink.legacy.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact summaries of AutoKit and AI Box sessions for the exported diagnostic report,
 * parsed from Lite's merged [LogLine] entries.
 */
object LegacyBoxSessionSummary {
    private val TIME = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val PHONE_TYPE = Regex("""phone type=(\d+)""")
    private val VIDEO_STREAM = Regex("""video (\d+x\d+) codec=(\S+)""")
    private val TX_OPEN = Regex("""TX open (\d+x\d+) fps=(\d+)""")
    private val TX_DPI = Regex("""TX screen dpi (\d+)""")
    private val LINK_LOST = Regex("""link lost \(([^)]+)\)""")
    private val METER = Regex("""video window=(\d+)ms received=(\d+) shown=(\d+) dropped=(\d+) held=(\d+) hidden=(\d+)""")
    private val AA_THROUGHPUT = Regex("""Throughput over .*fed=(\d+) \((\d+)fps\).*dropped=(\d+)""")
    private val AA_CODEC = Regex("""codec=([^\s,]+)""")

    /** Given [lines] oldest-first, returns summary lines for any AutoKit or AI Box sessions. */
    fun summarize(lines: List<LogLine>): List<String> {
        val out = ArrayList<String>()
        out += summarizeAutoKit(lines)
        out += summarizeAiBox(lines)
        return out
    }

    private fun summarizeAutoKit(lines: List<LogLine>): List<String> {
        val ak = lines.filter { it.source == LogSource.CARLINK && it.text.startsWith("AutoKit: ") }
        if (ak.isEmpty()) return emptyList()
        val starts = ak.indices.filter { ak[it].text.startsWith("AutoKit: session start on ") }
        if (starts.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (idx in starts.indices) {
            val from = starts[idx]
            val to = if (idx + 1 < starts.size) starts[idx + 1] else ak.size
            val slice = ak.subList(from, to)
            val startAt = slice.first().timeMillis
            val endAt = slice.last().timeMillis
            val durS = ((endAt - startAt).coerceAtLeast(0L)) / 1000L
            val phone = slice.mapNotNull { PHONE_TYPE.find(it.text)?.groupValues?.get(1)?.toIntOrNull() }.lastOrNull()
            val phoneLabel = when (phone) {
                3 -> "CarPlay (iPhone)"
                5 -> "Android Auto"
                null -> "no phone yet"
                else -> "phone type $phone"
            }
            val openMatch = slice.firstNotNullOfOrNull { TX_OPEN.find(it.text) }
            val videoMatch = slice.lastOrNull { VIDEO_STREAM.containsMatchIn(it.text) }?.let { VIDEO_STREAM.find(it.text) }
            val dpi = slice.firstNotNullOfOrNull { TX_DPI.find(it.text)?.groupValues?.get(1) }
            val endReason = slice.lastOrNull { LINK_LOST.containsMatchIn(it.text) }?.let { LINK_LOST.find(it.text)?.groupValues?.get(1) }
                ?: if (slice.any { "phone unplugged" in it.text }) "phone unplugged" else null

            val head = buildString {
                append("AutoKit [").append(formatTime(startAt)).append(", ").append(durS).append("s]: ")
                append(phoneLabel)
                if (videoMatch != null) {
                    append(", video ").append(videoMatch.groupValues[1]).append(' ').append(codecName(videoMatch.groupValues[2]))
                } else if (openMatch != null) {
                    append(", open ").append(openMatch.groupValues[1]).append(" @").append(openMatch.groupValues[2]).append("fps")
                }
                if (dpi != null) append(", dpi=").append(dpi)
                if (endReason != null) append(", ended: ").append(endReason)
            }
            out += head

            val meter = summarizeMeter(slice)
            if (meter != null) out += meter
        }
        return out
    }

    private fun summarizeMeter(slice: List<LogLine>): String? {
        var ms = 0L; var rx = 0L; var shown = 0L; var drop = 0L; var held = 0L; var hidden = 0L
        for (line in slice) {
            val m = METER.find(line.text) ?: continue
            ms += m.groupValues[1].toLong()
            rx += m.groupValues[2].toLong()
            shown += m.groupValues[3].toLong()
            drop += m.groupValues[4].toLong()
            held += m.groupValues[5].toLong()
            hidden += m.groupValues[6].toLong()
        }
        if (ms <= 0L) return null
        return String.format(
            Locale.US,
            "  Picture: %.1f fps shown, %.1f received, dropped=%d held=%d hidden=%d (%ds)",
            shown * 1000.0 / ms, rx * 1000.0 / ms, drop, held, hidden, ms / 1000L,
        )
    }

    private fun summarizeAiBox(lines: List<LogLine>): List<String> {
        val starts = lines.indices.filter {
            val l = lines[it]
            l.source == LogSource.CARLINK && l.text.startsWith("Connect: android auto start ") && "aiBox=true" in l.text
        }
        if (starts.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (idx in starts.indices) {
            val from = starts[idx]
            val nextStart = lines.indices.firstOrNull {
                it > from && lines[it].source == LogSource.CARLINK && lines[it].text.startsWith("Connect: android auto start ")
            } ?: lines.size
            val slice = lines.subList(from, nextStart)
            val startAt = slice.first().timeMillis
            val aaLines = slice.filter { it.source == LogSource.ANDROID_AUTO }
            val throughput = aaLines.mapNotNull { AA_THROUGHPUT.find(it.text) }
            val codec = aaLines.lastOrNull { AA_CODEC.containsMatchIn(it.text) }
                ?.let { AA_CODEC.find(it.text)?.groupValues?.get(1) }
                ?.takeIf { it != "null" }
            val adbNoPerm = slice.any { it.source == LogSource.CARLINK && "no USB permission" in it.text }
            val line = buildString {
                append("AI Box [").append(formatTime(startAt)).append("]: Android Auto")
                if (codec != null) append(", codec=").append(codec)
                if (throughput.isNotEmpty()) {
                    val avgFps = throughput.mapNotNull { it.groupValues[2].toIntOrNull() }.average()
                    val dropped = throughput.sumOf { it.groupValues[3].toIntOrNull() ?: 0 }
                    append(String.format(Locale.US, ", avg %.1f fps, dropped=%d (%d samples)", avgFps, dropped, throughput.size))
                }
                if (adbNoPerm) append(", USB permission missing")
            }
            out += line
        }
        return out
    }

    private fun formatTime(ms: Long): String = synchronized(TIME) { TIME.format(Date(ms)) }

    private fun codecName(raw: String): String = when (raw.uppercase(Locale.US)) {
        "AVC" -> "H.264"
        "HEVC" -> "H.265"
        else -> raw
    }
}

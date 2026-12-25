package com.carlink.app.diagnostics

/**
 * CarLink 10186: the exported log's summary of the AutoKit box sessions (car logs 2026-12-22 said
 * "No session recorded" while a box session ran). From the box lines CarLink already writes.
 *
 * CarLink 10196 (owner's request, car log 2026-12-24): like the direct engines, one entry per phone
 * type, the newest Android Auto and the newest CarPlay session through the box, each with its
 * connection, video, decoder, first picture and end. The session's phone type comes from the box's
 * "phone type=" line or the picture line's "phoneType=" (a reconnect to a known phone writes only the
 * latter). Nothing is guessed: a missing line is "unknown".
 */
internal object BoxSessionSummary {
    private const val START = "AutoKit: CarPlayBox: session start on "
    private val BOX_ID = Regex("^AutoKit: CarPlayBox: session start on (\\S+)")
    private val PHONE = Regex("^AutoKit: (?:CarPlayBox: phone type=|.*\\bphoneType=)(\\d+)")
    private val VERSION = Regex("^AutoKit: CarPlayBox: box version (\\S+)")
    private val VIDEO = Regex("^AutoKit: CarPlayBox: video (\\d+x\\d+) codec=(\\S+)")
    private val DECODER = Regex("^AutoKit: decoder name=(\\S+)")
    private val LOST = Regex("^AutoKit: CarPlayBox: link lost \\((.*)\\)")
    private const val FIRST = "AutoKit: first video frame rendered"
    private const val REFUSED = "AutoKit: CarPlayBox: RX connection phase=13"
    private val DROPPED = Regex("^AutoKit: CarPlayBox: keyframe requested \\(input busy, dropped")
    private val HELD = Regex("^AutoKit: CarPlayBox: keyframe requested \\(waiting for a full frame")
    // CarLink 10203: AutoKitVideoMeter's 5 s picture count.
    private val METER = Regex("^AutoKit: video window=(\\d+)ms received=(\\d+) shown=(\\d+) dropped=(\\d+) held=(\\d+) hidden=(\\d+)")

    private const val ANDROID_AUTO = 5
    private const val CARPLAY = 3

    private class Session(val lines: List<LogLine>) {
        val phone: Int? = lines.firstNotNullOfOrNull { PHONE.find(it.text)?.groupValues?.get(1)?.toIntOrNull() }
        val lost: String? = lines.firstNotNullOfOrNull { LOST.find(it.text)?.groupValues?.get(1) }
    }

    /** [oldestFirst] all lines; null when the log has no box session. */
    fun summarize(oldestFirst: List<LogLine>): String? {
        val box = oldestFirst.filter { it.source == LogSource.CARLINK && it.text.startsWith("AutoKit: ") }
        val starts = box.indices.filter { box[it].text.startsWith(START) }
        if (starts.isEmpty()) return null
        val sessions = starts.mapIndexed { i, s -> Session(box.subList(s, starts.getOrElse(i + 1) { box.size })) }
        val newest = sessions.last()
        val version = box.lastOrNull { VERSION.containsMatchIn(it.text) }?.let { VERSION.find(it.text)!!.groupValues[1] }
        val boxId = BOX_ID.find(newest.lines.first().text)?.groupValues?.get(1)
        val aa = sessions.count { it.phone == ANDROID_AUTO }
        val cp = sessions.count { it.phone == CARPLAY }
        return buildString {
            appendLine("AUTOKIT box" + (boxId?.let { " $it" } ?: ""))
            appendLine("  Box version: " + (version ?: "unknown (no box version line)"))
            appendLine("  Box sessions in this log: ${sessions.size} (Android Auto $aa, CarPlay $cp, no phone ${sessions.size - aa - cp})")
            appendLine("  Newest session: " + phoneName(newest.phone) + if (newest.lost == null) ", still running at export" else ", ended (${newest.lost})")
            for (type in listOf(ANDROID_AUTO, CARPLAY)) {
                val s = sessions.lastOrNull { it.phone == type } ?: continue
                append(describe(s, type, s === newest, box))
            }
        }.trimEnd()
    }

    private fun describe(s: Session, type: Int, isNewest: Boolean, box: List<LogLine>): String = buildString {
        val w = s.lines
        val startAt = w.first().timeMillis
        val video = w.firstNotNullOfOrNull { VIDEO.find(it.text) }
        val decoder = w.firstNotNullOfOrNull { DECODER.find(it.text)?.groupValues?.get(1) }
        val first = w.firstOrNull { it.text == FIRST }
        val engine = if (type == CARPLAY) "CARPLAY" else "ANDROID_AUTO"
        appendLine("$engine through the box" + if (isNewest && s.lost == null) " (current session)" else " (last session)")
        appendLine("  Connection type: the box on USB; the phone wireless to the box")
        appendLine("  Video codec: " + (video?.let { "${codecName(it.groupValues[2])} ${it.groupValues[1]}" } ?: "unknown (no video line)"))
        appendLine("  Decoder: " + (decoder ?: "unknown (no decoder name line for this session in the log)"))
        appendLine("  First picture: " + (first?.let { "%.1f s after the session start".format(java.util.Locale.ROOT, (it.timeMillis - startAt) / 1000.0) }
            ?: "none in this session"))
        if (type == CARPLAY) appendLine("  iPhone refusals (phase 13): ${w.count { it.text == REFUSED }} this session, ${box.count { it.text == REFUSED }} in the log")
        appendLine("  Full frame asked (at most once a second): after a dropped frame ${w.count { DROPPED.containsMatchIn(it.text) }}, while the picture waited ${w.count { HELD.containsMatchIn(it.text) }}")
        meter(w)?.let { appendLine(it) }
        appendLine("  Ended: " + (s.lost ?: "still running at export"))
    }

    /** CarLink 10203: pictures a second through the box, from this session's meter lines; null without one. */
    private fun meter(w: List<LogLine>): String? {
        val windows = w.mapNotNull { METER.find(it.text)?.groupValues?.drop(1)?.map(String::toLong) }
        val millis = windows.sumOf { it[0] }
        if (millis <= 0) return null
        fun perSecond(i: Int) = windows.sumOf { it[i] } * 1000.0 / millis
        return "  Picture from the box: %.1f frames a second shown on average, %.1f received, %d dropped, %d held, %d while hidden, over %d s"
            .format(java.util.Locale.ROOT, perSecond(2), perSecond(1), windows.sumOf { it[3] }, windows.sumOf { it[4] }, windows.sumOf { it[5] }, millis / 1000)
    }

    private fun phoneName(type: Int?) = when (type) {
        CARPLAY -> "CarPlay (iPhone)"; ANDROID_AUTO -> "Android Auto"; null -> "no phone yet"; else -> "phone type $type"
    }

    private fun codecName(codec: String) = when (codec.uppercase()) { "AVC" -> "H.264"; "HEVC" -> "H.265"; else -> codec }
}

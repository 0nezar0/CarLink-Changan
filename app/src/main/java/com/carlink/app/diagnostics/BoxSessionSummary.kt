package com.carlink.app.diagnostics

/**
 * CarLink 10186: the exported log's summary of the newest AutoKit box session (car logs 2026-12-22 said
 * "No session recorded" while a box session ran). From the box lines CarLink already writes: the phone
 * type, the box version, the video, how long the picture took, the iPhone's refusals (phase 13), frames
 * dropped or held, and how the session ended. Nothing is guessed: a missing line is "unknown".
 */
internal object BoxSessionSummary {
    private const val START = "AutoKit: CarPlayBox: session start on "
    private val PHONE = Regex("^AutoKit: CarPlayBox: phone type=(\\d+)")
    private val VERSION = Regex("^AutoKit: CarPlayBox: box version (\\S+)")
    private val VIDEO = Regex("^AutoKit: CarPlayBox: video (\\d+x\\d+) codec=(\\S+)")
    private val LOST = Regex("^AutoKit: CarPlayBox: link lost \\((.*)\\)")
    private const val FIRST = "AutoKit: first video frame rendered"
    private const val REFUSED = "AutoKit: CarPlayBox: RX connection phase=13"
    private val DROPPED = Regex("^AutoKit: CarPlayBox: keyframe requested \\(input busy, dropped")
    private val HELD = Regex("^AutoKit: CarPlayBox: keyframe requested \\(waiting for a full frame")

    /** [oldestFirst] all lines; null when the log has no box session. */
    fun summarize(oldestFirst: List<LogLine>): String? {
        val box = oldestFirst.filter { it.source == LogSource.CARLINK && it.text.startsWith("AutoKit: ") }
        val starts = box.indices.filter { box[it].text.startsWith(START) }
        if (starts.isEmpty()) return null
        val window = box.subList(starts.last(), box.size)
        val startAt = window.first().timeMillis
        val phone = window.firstNotNullOfOrNull { PHONE.find(it.text)?.groupValues?.get(1)?.toIntOrNull() }
        val version = box.lastOrNull { VERSION.containsMatchIn(it.text) }?.let { VERSION.find(it.text)!!.groupValues[1] }
        val video = window.firstNotNullOfOrNull { VIDEO.find(it.text) }
        val first = window.firstOrNull { it.text == FIRST }
        val lost = window.firstNotNullOfOrNull { LOST.find(it.text)?.groupValues?.get(1) }
        return buildString {
            appendLine("AUTOKIT box" + if (lost != null) " (last session)" else " (current session)")
            appendLine("  Box sessions in this log: ${starts.size}")
            appendLine("  Phone: " + when (phone) { 3 -> "CarPlay (iPhone)"; 5 -> "Android Auto"; null -> "unknown (no phone type line)"; else -> "type $phone" })
            appendLine("  Box version: " + (version ?: "unknown (no box version line)"))
            appendLine("  Video codec: " + (video?.let { "${codecName(it.groupValues[2])} ${it.groupValues[1]}" } ?: "unknown (no video line)"))
            appendLine("  First picture: " + (first?.let { "%.1f s after the session start".format(java.util.Locale.ROOT, (it.timeMillis - startAt) / 1000.0) }
                ?: "none in this session"))
            appendLine("  iPhone refusals (phase 13): ${window.count { it.text == REFUSED }} this session, ${box.count { it.text == REFUSED }} in the log")
            appendLine("  Full frame asked (at most once a second): after a dropped frame ${window.count { DROPPED.containsMatchIn(it.text) }}, while the picture waited ${window.count { HELD.containsMatchIn(it.text) }}")
            append("  Ended: " + (lost ?: "still running at export"))
        }
    }

    private fun codecName(codec: String) = when (codec.uppercase()) { "AVC" -> "H.264"; "HEVC" -> "H.265"; else -> codec }
}

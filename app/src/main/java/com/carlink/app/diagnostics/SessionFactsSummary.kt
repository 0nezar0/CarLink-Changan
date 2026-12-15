package com.carlink.app.diagnostics

import com.carlink.core.core.Engine

/**
 * The exported Diagnostics log's summary of the newest session of each engine: connection type
 * (the wireless path or USB), the video standard (codec) and the decoder.
 *
 * These used to be readable only from scattered log lines, and the engine lines fall out of the
 * rotating engine logs, so a report often had none. The values come from lines the engines and
 * CarLink already write:
 * - connection: CarLink's "<ENGINE> connected on <PATH>" (else "starting on", "blocked on",
 *   "on <PATH> failed") line of that session; an Android Auto session that went through the phone's
 *   head unit server says so.
 * - standard and decoder: CarPlay's "Video: decoder=<name> mime=video/<codec> size=<w>x<h>";
 *   Android Auto's "Configuring decoder: <name> for <w>x<h>" and the "mime=" of its
 *   "Decoder capability" line.
 *   When the session has no decoder line, the decoder of the "Automatic picture: … decoder <name>"
 *   line written at its start is used, marked as that choice.
 * A session that has ended is marked "(last session)". Nothing is guessed: a value no line gives is
 * "unknown" with the reason.
 */
internal object SessionFactsSummary {
    const val HEADING = "==== Last session facts ===="

    private val START = Regex("^CarLink: start (CARPLAY|ANDROID_AUTO) (USB|WIRELESS)\\b.*#s(\\d+)\\b")
    private val PATH_LINE = Regex("^CarLink: (CARPLAY|ANDROID_AUTO) (connected|starting|blocked) on ([A-Z_]+)")
    private val FAILED_PATH = Regex("^CarLink: (CARPLAY|ANDROID_AUTO) on ([A-Z_]+) failed")
    private val END = Regex("^CarLink: (CARPLAY|ANDROID_AUTO) (stopped\\b|attempt \\d+ closed)")
    private val CP_DECODER = Regex("^Video: decoder=(\\S+)(?: mime=video/(\\S+))?(?: size=(\\d+x\\d+))?")
    private val AA_CONFIGURED = Regex("Configuring decoder: (\\S+) for (\\d+x\\d+)")
    private val AA_MIME = Regex("Decoder capability: .*mime=video/(\\S+)")
    private val AUTO_PICTURE_DECODER = Regex("^CarLink: Automatic picture: .*decoder (\\S+)")
    private val HEAD_UNIT_SERVER = Regex("head unit server")

    private class Facts(
        val engine: Engine,
        val session: Int?,
        val ended: Boolean,
        val connection: String?,
        val connectionNote: String?,
        val standard: String?,
        val resolution: String?,
        val decoder: String?,
        val decoderFromAutomaticPicture: Boolean,
    )

    /** [lines] newest first, as [ConnectionLog.read] returns them. */
    fun summarize(lines: List<LogLine>): String {
        val oldestFirst = lines.sortedBy { it.timeMillis }
        val facts = Engine.entries.mapNotNull { facts(oldestFirst, it) }
        return buildString {
            appendLine(HEADING)
            if (facts.isEmpty()) appendLine("No session recorded in this log.")
            for (f in facts) {
                val mark = if (f.ended) " (last session)" else " (current session)"
                appendLine("${f.engine}${f.session?.let { " #s$it" } ?: ""}$mark")
                appendLine("  Connection type: " + (f.connection?.let { c -> c + (f.connectionNote?.let { " ($it)" } ?: "") }
                    ?: "unknown (no path line for this session in the log)"))
                appendLine("  Standard: " + (f.standard?.let { it + (f.resolution?.let { r -> " $r" } ?: "") }
                    ?: f.resolution?.let { "unknown codec, $it" }
                    ?: "unknown (no decoder or codec line for this session in the log)"))
                appendLine("  Decoder: " + (f.decoder?.let {
                    it + if (f.decoderFromAutomaticPicture) " (Automatic picture choice; no decoder line from the engine)" else ""
                } ?: "unknown (no decoder line for this session in the log)"))
            }
        }.trimEnd()
    }

    private fun facts(lines: List<LogLine>, engine: Engine): Facts? {
        val startIndex = lines.indexOfLast {
            it.source == LogSource.CARLINK && START.find(it.text)?.groupValues?.get(1) == engine.name
        }
        if (startIndex < 0) return null
        val start = START.find(lines[startIndex].text)!!
        val transport = start.groupValues[2]
        val session = start.groupValues[3].toIntOrNull()
        val nextStart = (startIndex + 1 until lines.size).firstOrNull {
            lines[it].source == LogSource.CARLINK && START.find(lines[it].text)?.groupValues?.get(1) == engine.name
        } ?: lines.size
        val window = lines.subList(startIndex, nextStart)
        val ended = nextStart < lines.size || window.any {
            it.source == LogSource.CARLINK && END.find(it.text)?.groupValues?.get(1) == engine.name
        }

        // Connection: the connected path wins, then starting, then blocked or failed.
        var connection: String? = if (transport == "USB") "USB" else null
        var rank = if (transport == "USB") 4 else 0
        var viaHeadUnitServer = false
        for (line in window) {
            if (line.source != LogSource.CARLINK) continue
            if (HEAD_UNIT_SERVER.containsMatchIn(line.text) && line.text.contains(engine.name)) viaHeadUnitServer = true
            PATH_LINE.find(line.text)?.takeIf { it.groupValues[1] == engine.name }?.let {
                val r = when (it.groupValues[2]) { "connected" -> 3; "starting" -> 2; else -> 1 }
                if (r >= rank) { rank = r; connection = it.groupValues[3] }
            }
            FAILED_PATH.find(line.text)?.takeIf { it.groupValues[1] == engine.name }?.let {
                if (rank <= 1) { rank = 1; connection = it.groupValues[2] }
            }
        }

        val engineSource = if (engine == Engine.CARPLAY) LogSource.CARPLAY else LogSource.ANDROID_AUTO
        var decoder: String? = null
        var standard: String? = null
        var resolution: String? = null
        for (line in window) {
            if (line.source != engineSource) continue
            if (engine == Engine.CARPLAY) {
                CP_DECODER.find(line.text)?.let {
                    decoder = it.groupValues[1]
                    it.groupValues[2].takeIf(String::isNotEmpty)?.let { m -> standard = codecName(m) }
                    it.groupValues[3].takeIf(String::isNotEmpty)?.let { s -> resolution = s }
                }
            } else {
                AA_CONFIGURED.find(line.text)?.let { decoder = it.groupValues[1]; resolution = it.groupValues[2] }
                AA_MIME.find(line.text)?.let { standard = codecName(it.groupValues[1]) }
            }
        }
        if (standard == null && decoder != null) standard = codecFromDecoderName(decoder!!)
        var fromAuto = false
        if (decoder == null) {
            // The Automatic picture line is written around the start.
            val auto = lines.subList(maxOf(0, startIndex - 3), nextStart).lastOrNull {
                it.source == LogSource.CARLINK && AUTO_PICTURE_DECODER.containsMatchIn(it.text)
            }
            auto?.let { decoder = AUTO_PICTURE_DECODER.find(it.text)!!.groupValues[1].trimEnd(';', ','); fromAuto = true }
        }
        val note = when {
            viaHeadUnitServer && connection != "HEADUNIT_SERVER" -> "went through the phone's head unit server"
            rank == 2 -> "started, not connected"
            rank == 1 -> "did not connect"
            else -> null
        }
        return Facts(engine, session, ended, connection, note, standard, resolution, decoder, fromAuto)
    }

    private fun codecName(mime: String): String = when (mime.lowercase()) {
        "avc", "h264" -> "H.264"
        "hevc", "h265" -> "HEVC"
        else -> mime
    }

    private fun codecFromDecoderName(name: String): String? {
        val n = name.lowercase()
        return when {
            "hevc" in n || "h265" in n -> "HEVC"
            "avc" in n || "h264" in n -> "H.264"
            else -> null
        }
    }
}

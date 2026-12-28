package com.carlink.app.diagnostics

import com.carlink.core.core.Engine

/**
 * The exported Diagnostics log's summary of the newest session of each engine: connection type
 * (the wireless path or USB), the IP standard (IPv4 or IPv6), the video codec and the decoder.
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
 * - IP standard: CarPlay's "airplay TCP accepted family=…" or its "WIRELESS_TIMING tcp-accepted
 *   family=… published=…" line is the control connection the iPhone actually opened; without one,
 *   the family CarPlay published ("wireless hotspot backend=… family=…", the endpoint or listener
 *   line) is shown, marked "published". A listener serving both families, a family remembered from
 *   the first TCP, and a flip stored for the next attempt are added when their lines are there.
 *   Android Auto's accepted client ("WirelessServer: Accepted client connection from /<address>")
 *   gives the family by the address when the address is readable. A found head unit server
 *   ("Found Headunit Server on <ip>:5277") is always IPv4: NetworkDiscovery probes IPv4 addresses
 *   only, so the line counts even though DiAuto masks the address ("[ip]") when it writes it.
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
        val transport: String,
        val ip: IpFacts,
        val videoStage: String?,
    )

    /** [lines] newest first, as [ConnectionLog.read] returns them. */
    fun summarize(lines: List<LogLine>): String {
        val oldestFirst = lines.sortedBy { it.timeMillis }
        val box = BoxSessionSummary.summarize(oldestFirst) // CarLink 10186
        // CarLink 10199: the AI Box's sessions are the engines' own USB sessions; the newest of each is
        // written once, under the box.
        val aiBoxSessions = AiBoxSessionSummary.sessions(oldestFirst)
        val aiBox = AiBoxSessionSummary.summarize(oldestFirst, aiBoxSessions) { s -> facts(oldestFirst, s.engine, s.startIndex)?.let(::videoLines).orEmpty() }
        val underTheBox = AiBoxSessionSummary.newestOfEach(aiBoxSessions).map { it.startIndex }
        val facts = Engine.entries.mapNotNull { engine ->
            val start = lastStart(oldestFirst, engine)
            if (start in underTheBox) null else facts(oldestFirst, engine, start)
        }
        return buildString {
            appendLine(HEADING)
            if (facts.isEmpty() && box == null && aiBox == null) appendLine("No session recorded in this log.")
            box?.let { appendLine(it) }
            aiBox?.let { appendLine(it) }
            for (f in facts) {
                val mark = if (f.ended) " (last session)" else " (current session)"
                appendLine("${f.engine}${f.session?.let { " #s$it" } ?: ""}$mark")
                appendLine("  Connection type: " + (f.connection?.let { c -> c + (f.connectionNote?.let { " ($it)" } ?: "") }
                    ?: "unknown (no path line for this session in the log)"))
                appendLine("  IP standard: " + ipStandard(f))
                videoLines(f).forEach { appendLine(it) }
            }
        }.trimEnd()
    }

    private fun videoLines(f: Facts): List<String> = listOfNotNull(
        "  Video codec: " + (f.standard?.let { it + (f.resolution?.let { r -> " $r" } ?: "") }
            ?: f.resolution?.let { "unknown codec, $it" }
            ?: "unknown (no decoder or codec line for this session in the log)"),
        "  Decoder: " + (f.decoder?.let {
            it + if (f.decoderFromAutomaticPicture) " (Automatic picture choice; no decoder line from the engine)" else ""
        } ?: "unknown (no decoder line for this session in the log)"),
        f.videoStage?.let { "  Video stage: $it" },
    )

    private fun lastStart(lines: List<LogLine>, engine: Engine): Int = lines.indexOfLast {
        it.source == LogSource.CARLINK && START.find(it.text)?.groupValues?.get(1) == engine.name
    }

    private fun facts(lines: List<LogLine>, engine: Engine, startIndex: Int): Facts? {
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
        return Facts(
            engine, session, ended, connection, note, standard, resolution, decoder, fromAuto,
            transport, ipFacts(window, engine),
            if (engine == Engine.CARPLAY) CarPlayVideoStage.describe(window.filter { it.source == LogSource.CARPLAY }.map { it.text }) else null,
        )
    }

    internal class IpFacts(
        var actual: String? = null,
        var actualSource: String? = null,
        var published: String? = null,
        var dualStack: Boolean = false,
        var remembered: String? = null,
        var flipNext: String? = null,
        var ipv4Only: Boolean = false,
    )

    private val CP_ACCEPTED = Regex("^airplay TCP accepted family=(IPv4|IPv6)")
    private val CP_TIMING_ACCEPTED = Regex("WIRELESS_TIMING tcp-accepted .*family=(IPv4|IPv6|unknown)(?: published=(IPv4|IPv6))?")
    private val CP_HOTSPOT_FAMILY = Regex("^wireless hotspot backend=.* family=(IPv4|IPv6) .*ipv4Only=(true|false)")
    private val CP_ENDPOINT_FAMILY = Regex("^wireless endpoint addressCount=\\d+ family=(IPv4|IPv6)")
    private val CP_LISTENER = Regex("^wireless AirPlay listener attached bind=.* families=([IPv46+]+)")
    private val CP_SWITCHED = Regex("^wireless AirPlay published family switched from=(?:IPv4|IPv6) to=(IPv4|IPv6)")
    private val CP_REMEMBERED = Regex("^wireless address family remembered=(IPv4|IPv6)")
    private val CP_FLIP = Regex("^wireless address family flip published=(?:IPv4|IPv6) next=(IPv4|IPv6)")
    private val AA_ACCEPTED = Regex("WirelessServer: Accepted client connection from /(\\S+)")
    private val AA_HEAD_UNIT_SERVER = Regex("NetworkDiscovery: Found Headunit Server on (\\S+):5277")

    private fun familyOfAddress(address: String): String? = when {
        ':' in address -> "IPv6"
        Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$").matches(address) -> "IPv4"
        else -> null // masked or unreadable
    }

    private fun ipFacts(window: List<LogLine>, engine: Engine): IpFacts {
        val ip = IpFacts()
        val engineSource = if (engine == Engine.CARPLAY) LogSource.CARPLAY else LogSource.ANDROID_AUTO
        for (line in window) {
            if (line.source != engineSource) continue
            val t = line.text
            if (engine == Engine.CARPLAY) {
                CP_ACCEPTED.find(t)?.let { ip.actual = it.groupValues[1]; ip.actualSource = "control connection" }
                CP_TIMING_ACCEPTED.find(t)?.let {
                    it.groupValues[1].takeIf { f -> f != "unknown" }?.let { f -> ip.actual = f; ip.actualSource = "control connection" }
                    it.groupValues[2].takeIf(String::isNotEmpty)?.let { p -> ip.published = p }
                }
                CP_HOTSPOT_FAMILY.find(t)?.let { ip.published = it.groupValues[1]; ip.ipv4Only = it.groupValues[2] == "true" }
                CP_ENDPOINT_FAMILY.find(t)?.let { ip.published = it.groupValues[1] }
                CP_SWITCHED.find(t)?.let { ip.published = it.groupValues[1] }
                CP_LISTENER.find(t)?.let { ip.dualStack = '+' in it.groupValues[1] }
                CP_REMEMBERED.find(t)?.let { ip.remembered = it.groupValues[1] }
                CP_FLIP.find(t)?.let { ip.flipNext = it.groupValues[1] }
            } else {
                AA_ACCEPTED.find(t)?.let { m -> familyOfAddress(m.groupValues[1].substringBefore('%').trimEnd('.'))?.let { ip.actual = it; ip.actualSource = "client connection" } }
                // NetworkDiscovery probes IPv4 addresses only; the address itself is masked ("[ip]").
                if (AA_HEAD_UNIT_SERVER.containsMatchIn(t)) { ip.actual = "IPv4"; ip.actualSource = "head unit server found" }
            }
        }
        return ip
    }

    private fun ipStandard(f: Facts): String {
        val ip = f.ip
        val notes = mutableListOf<String>()
        val main = when {
            ip.actual != null -> {
                if (ip.published != null && ip.published != ip.actual) notes += "published ${ip.published}"
                "${ip.actual} (${ip.actualSource})"
            }
            ip.published != null -> "${ip.published} (published; no accepted control connection logged)"
            f.transport == "USB" && f.engine == Engine.ANDROID_AUTO -> "unknown (USB; Android Auto logs no address family for it)"
            else -> "unknown (no address-family line for this session in the log)"
        }
        if (ip.dualStack) notes += "listener served IPv4 and IPv6"
        if (ip.ipv4Only) notes += "car hotspot path is IPv4 only"
        ip.remembered?.let { notes += "remembered $it for the next start" }
        ip.flipNext?.let { notes += "flipped to $it for the next attempt" }
        return main + if (notes.isEmpty()) "" else "; " + notes.joinToString("; ")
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

package com.carlink.app.diagnostics

import com.carlink.core.core.Engine

/**
 * The exported Diagnostics log's summary of the newest session of each engine: connection type
 * (the wireless path or USB), the Wi-Fi standard, the video codec and the decoder.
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
 * - Wi-Fi standard: the "Wi-Fi facts" line [WifiFactsRecorder] writes when a wireless session
 *   connects (station frequency, link speed, the access point's advertised HT/VHT/HE and width, and
 *   the standard itself on Android 11+), else the band or frequency the engines log. Android 9 does
 *   not report the standard, so it is named only as advertised or as "likely", otherwise "unknown".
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
        val connectionPath: String?,
        val recorded: WifiFacts?,
        val logged: LoggedRadio?,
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
                appendLine("  Wi-Fi standard: " + wifiStandard(f))
                appendLine("  Video codec: " + (f.standard?.let { it + (f.resolution?.let { r -> " $r" } ?: "") }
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
        val recorded = window.lastOrNull {
            it.source == LogSource.CARLINK && RECORDED.containsMatchIn(it.text) &&
                RECORDED.find(it.text)!!.groupValues[1] == engine.name
        }?.let { parseRecorded(it.text) }
        return Facts(
            engine, session, ended, connection, note, standard, resolution, decoder, fromAuto,
            transport, connection, recorded, loggedRadio(window, engine),
        )
    }

    private val RECORDED = Regex("^CarLink: Wi-Fi facts (CARPLAY|ANDROID_AUTO)\\b(.*)$")

    private fun parseRecorded(text: String): WifiFacts? {
        val rest = RECORDED.find(text)?.groupValues?.get(2) ?: return null
        val kv = rest.trim().split(Regex("\\s+")).mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()
        val scan = kv["scan"]?.let { raw ->
            val parts = raw.split('/')
            val flags = parts[0].split('+').toSet()
            ScanFacts(
                he = "he" in flags, vht = "vht" in flags, ht = "ht" in flags,
                widthMhz = parts.getOrNull(1)?.toIntOrNull(),
                standard = parts.getOrNull(2)?.removePrefix("std")?.toIntOrNull(),
            )
        }
        return WifiFacts(
            sdk = kv["sdk"]?.toIntOrNull() ?: 0,
            role = kv["role"] ?: "unknown",
            frequencyMhz = kv["freq"]?.toIntOrNull(),
            linkSpeedMbps = kv["link"]?.toIntOrNull(),
            standard = kv["standard"]?.toIntOrNull(),
            scan = scan,
            error = kv["error"],
        )
    }

    /** Band/frequency the engines already log for the link the car hosts (access point or P2P group). */
    internal data class LoggedRadio(val frequencyMhz: Int?, val band: String?, val requestedOnly: Boolean, val source: String)

    private val CP_HOTSPOT = Regex("wireless hotspot backend=(\\S+(?: \\S+)*?) .*?band=(\\S+(?: GHz)?) channel=(\\d+) frequency=(\\d+|unknown)MHz")
    private val CP_AP_READY = Regex("STEP wifi/ap-ready: backend=(.+?) ssid=.* band=(.+?) channel=(\\d+) ")
    private val CP_P2P_READY = Regex("Wi-Fi P2P ready .*?band=(\\S+ GHz|Auto) channel=(\\d+) frequencyMHz=(\\d+|null) verified=(true|false)")
    private val CP_EXISTING = Regex("Existing Wi-Fi attached .*?channel=(\\d+)")
    private val AA_GROUP = Regex("onGroupInfoAvailable: .*?Freq: (-?\\d+) MHz")
    private val AA_LEGACY_AP = Regex("LocalHotspot: verified legacy AP \\S+ frequency=(\\d+)MHz")
    private val AA_PINNED = Regex("WifiDirectManager: operating channel (\\d+) \\((\\d+) MHz\\)")

    private fun loggedRadio(window: List<LogLine>, engine: Engine): LoggedRadio? {
        var found: LoggedRadio? = null
        var requested: LoggedRadio? = null
        for (line in window) {
            val t = line.text
            if (engine == Engine.CARPLAY && line.source == LogSource.CARPLAY) {
                CP_HOTSPOT.find(t)?.let {
                    val freq = it.groupValues[4].toIntOrNull()
                    val band = it.groupValues[2].takeIf { b -> b != "Auto" }
                    // On Android 9 the P2P group's own frequency is not readable; that line carries the requested one.
                    if (freq != null || band != null) {
                        if (it.groupValues[1].startsWith("Wi-Fi P2P")) requested = LoggedRadio(freq, band, true, "CarPlay Wi-Fi Direct line")
                        else found = LoggedRadio(freq, band, false, "CarPlay hotspot line")
                    }
                }
                CP_AP_READY.find(t)?.let {
                    val band = it.groupValues[2].takeIf { b -> b.endsWith("GHz") }
                    val channel = it.groupValues[3].toIntOrNull() ?: 0
                    if (found?.frequencyMhz == null && (band != null || channel > 0))
                        found = LoggedRadio(channelFrequency(channel), band, false, "CarPlay access point ready line")
                }
                CP_P2P_READY.find(t)?.let {
                    val verified = it.groupValues[4] == "true"
                    val freq = it.groupValues[3].toIntOrNull()
                    val radio = LoggedRadio(freq, it.groupValues[1].takeIf { b -> b != "Auto" }, !verified, "CarPlay Wi-Fi Direct line")
                    if (verified) found = radio else requested = radio
                }
            }
            if (engine == Engine.ANDROID_AUTO && line.source == LogSource.ANDROID_AUTO) {
                AA_GROUP.find(t)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let {
                    found = LoggedRadio(it, null, false, "Android Auto group line")
                }
                AA_LEGACY_AP.find(t)?.groupValues?.get(1)?.toIntOrNull()?.let {
                    found = LoggedRadio(it, null, false, "Android Auto hotspot line")
                }
                AA_PINNED.find(t)?.let {
                    requested = LoggedRadio(it.groupValues[2].toIntOrNull(), null, true, "Android Auto requested operating channel")
                }
            }
        }
        return found ?: requested
    }

    private fun channelFrequency(channel: Int): Int? = when (channel) {
        in 1..13 -> 2407 + channel * 5
        14 -> 2484
        in 32..177 -> 5000 + channel * 5
        else -> null
    }

    private fun bandOf(frequencyMhz: Int?): String? = when (frequencyMhz) {
        null -> null
        in 2400..2500 -> "2.4 GHz"
        in 4900..5925 -> "5 GHz"
        in 5926..7125 -> "6 GHz"
        else -> null
    }

    private fun standardName(code: Int): String? = when (code) {
        1 -> "Wi-Fi before 4 (802.11a/b/g)"
        4 -> "Wi-Fi 4 (802.11n)"
        5 -> "Wi-Fi 5 (802.11ac)"
        6 -> "Wi-Fi 6 (802.11ax)"
        7 -> "802.11ad"
        8 -> "Wi-Fi 7 (802.11be)"
        else -> null
    }

    private fun wifiStandard(f: Facts): String {
        if (f.transport == "USB" || f.connectionPath == "USB") return "not applicable (USB)"
        if (f.connectionPath == "SELF_MODE") return "not applicable (Android Auto on this screen)"
        val r = f.recorded
        val sdk = r?.sdk ?: 0
        val notReported = if (sdk in 1..29 || sdk == 0) "Android 9 does not report the Wi-Fi standard" else "the standard was not reported"
        // The real standard, when the platform gave it (Android 11+).
        r?.standard?.let(::standardName)?.let { return "$it (reported by Android)" }
        r?.scan?.standard?.let(::standardName)?.let { return "$it (reported by Android for the access point's scan result)" }

        val freq = r?.frequencyMhz ?: f.logged?.frequencyMhz?.takeIf { f.logged.requestedOnly.not() }
        val band = bandOf(freq) ?: f.logged?.band?.takeIf { f.logged.requestedOnly.not() }
        val link = r?.linkSpeedMbps
        val scan = r?.scan
        val facts = listOfNotNull(
            band,
            freq?.let { "$it MHz" },
            link?.let { "$it Mbps" },
            scan?.widthMhz?.let { "$it MHz wide" },
        ).joinToString(", ")
        val role = r?.role ?: when (f.connectionPath) {
            "SAME_WIFI", "HEADUNIT_SERVER" -> "station"
            "CAR_HOTSPOT" -> "ap"
            "WIFI_DIRECT" -> "p2p"
            else -> "unknown"
        }

        // What the access point advertises in its scan result is a real capability, not the negotiated link.
        if (scan != null && (scan.he || scan.vht || scan.ht)) {
            val advertised = when {
                scan.he -> "Wi-Fi 6 (802.11ax)"
                scan.vht -> "Wi-Fi 5 (802.11ac)"
                band == "2.4 GHz" -> "Wi-Fi 4 (802.11n)"
                else -> "Wi-Fi 4 (802.11n) or newer"
            }
            return "access point advertises $advertised" + (if (facts.isNotEmpty()) " ($facts)" else "") +
                "; $notReported for the link itself"
        }

        // Link speed can only exclude older standards: a high rate needs a newer one, a low rate
        // proves nothing because the rate drops with distance.
        if (role == "station" && link != null) {
            if (band == "5 GHz" && link > 300) return "likely Wi-Fi 5 or 6 ($facts); $notReported"
            if (band == "2.4 GHz" && link > 72) return "likely Wi-Fi 4 or newer, wider than 20 MHz ($facts); $notReported"
            if (link > 54) return "likely Wi-Fi 4 or newer ($facts); $notReported"
        }

        val requested = f.logged?.takeIf { it.requestedOnly }
        val extra = when {
            facts.isNotEmpty() -> facts
            requested != null -> "only the requested channel was logged" +
                (requested.frequencyMhz?.let { " (${bandOf(it) ?: ""}${if (bandOf(it) != null) ", " else ""}$it MHz), not the actual one" } ?: "")
            else -> null
        }
        val why = when {
            role == "ap" -> "the car is the access point, and Android 9 does not report its Wi-Fi standard"
            role == "p2p" -> "the car is the Wi-Fi Direct group owner, and Android 9 does not report the group's Wi-Fi standard"
            role == "station" && r == null -> "$notReported, and no Wi-Fi reading was recorded for this session"
            else -> notReported
        }
        return "unknown (" + (extra?.let { "$it; " } ?: "") + why + ")"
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

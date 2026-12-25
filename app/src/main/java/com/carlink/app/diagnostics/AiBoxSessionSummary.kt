package com.carlink.app.diagnostics

import com.carlink.core.core.Engine

/**
 * CarLink 10199 (owner's request): the exported log's summary of the AI Box sessions, one entry for
 * Android Auto and one for CarPlay as for the AutoKit box ([BoxSessionSummary]). The AI Box runs on the
 * direct engines as a USB phone, so its sessions looked like any wired phone's. Read only from lines
 * CarLink already writes; nothing about the connection changes.
 *
 * A USB session counts as the box's when:
 * - CarPlay: the engine's "AIBox-USB decision … aiBox=" line of that session says so; without one, a
 *   device with the box's CarPlay signature was on USB at the start, and no iPhone.
 * - Android Auto: 18d1:4ee1 was on USB at the start, or 18d1:2d00/2d01 that followed it within
 *   [FOLLOW_MS] (the same rule as Home's, AndroidBoxSeen). A Pixel phone has the same id, so the
 *   entry says what it was recognised by.
 * Both only while the driver's AI Box switch was on. Nothing is guessed: a missing line is "unknown".
 */
internal object AiBoxSessionSummary {
    private val START = Regex("^CarLink: start (CARPLAY|ANDROID_AUTO) (USB|WIRELESS)\\b.*#s(\\d+)\\b")
    private val USB_EVENT = Regex("^AIBox-USB: event=(\\S+) vidpid=([0-9a-f]{4}:[0-9a-f]{4}) aiBoxSwitch=(true|false) .*compatibleCarPlay=(true|false)")
    private const val USB_LIST = "AIBox-USB: inventory changed"
    private val DECISION = Regex("\\bAIBox-USB decision vidpid=(\\S+) .*\\baiBox=(true|false)")
    private val FAILED = Regex("^CarLink: (CARPLAY|ANDROID_AUTO) failed: (.*?)(?: #s\\d+)?$")
    private val CLOSED = Regex("^CarLink: (CARPLAY|ANDROID_AUTO) (?:stopped in|attempt \\d+ closed)\\b.*#s(\\d+)\\b")
    private val METER = Regex("\\bAIBox video window=(\\d+)ms frames=(\\d+) .*rejected=(\\d+) resyncs=(\\d+)")
    private val PICTURE = Regex("(?i)\\bfirst frame rendered\\b")
    // CarLink 10203: the Android Auto engine's own 5 s picture count (DiAuto VideoDecoder.logThroughput).
    private val THROUGHPUT = Regex("\\bThroughput over (\\d+)ms: rendered=(\\d+)\\b")
    private val FED = Regex("\\bfed=(\\d+)\\b")
    private val AA_DROPPED = Regex("\\bdropped=(\\d+)\\b")

    private const val ANDROID_BOX = "18d1:4ee1"
    private val ACCESSORY = setOf("18d1:2d00", "18d1:2d01")
    private const val APPLE = "05ac:"
    private const val FOLLOW_MS = 30_000L

    private const val BY_SIGNATURE = "its CarPlay USB signature"
    private const val BY_ID = "its USB id $ANDROID_BOX (a Pixel phone has the same id)"

    class Session(val startIndex: Int, val engine: Engine, val number: String, val window: List<LogLine>, val recognisedBy: String)

    /** What was on USB, from the AIBox-USB lines up to a moment. */
    private class Usb {
        private val present = mutableMapOf<String, Boolean>() // id -> the box's CarPlay signature
        private var switchOn = false
        private var boxSeenAt: Long? = null
        private var accessoryIsBox = false

        fun read(line: LogLine) {
            if (line.source != LogSource.CARLINK) return
            if (line.text.startsWith(USB_LIST)) { present.clear(); return } // every device follows
            val m = USB_EVENT.find(line.text) ?: return
            val (event, id, switch, signature) = m.destructured
            switchOn = switch == "true"
            if (event == "detach") {
                if (id == ANDROID_BOX) boxSeenAt = line.timeMillis
                if (id in ACCESSORY) accessoryIsBox = false
                present -= id
                return
            }
            if (id == ANDROID_BOX) boxSeenAt = line.timeMillis
            // The list is written again when a permission changes: a known accessory keeps its answer.
            if (id in ACCESSORY && !accessoryIsBox) accessoryIsBox = boxSeenAt?.let { line.timeMillis - it in 0..FOLLOW_MS } == true
            present[id] = signature == "true"
        }

        fun recognises(engine: Engine): String? = when {
            !switchOn -> null
            engine == Engine.CARPLAY -> BY_SIGNATURE.takeIf { present.values.any { it } && present.keys.none { it.startsWith(APPLE) } }
            present[ANDROID_BOX] == false || (accessoryIsBox && present.keys.any { it in ACCESSORY }) -> BY_ID
            else -> null
        }
    }

    /** The box's sessions, oldest first. [oldestFirst] all lines. */
    fun sessions(oldestFirst: List<LogLine>): List<Session> {
        val starts = oldestFirst.indices.filter { oldestFirst[it].source == LogSource.CARLINK && START.containsMatchIn(oldestFirst[it].text) }
        // The merged log reverses lines of the same millisecond: a list's heading goes before its devices.
        val events = oldestFirst.filter { it.text.startsWith("AIBox-USB: ") }
            .sortedWith(compareBy({ it.timeMillis }, { if (it.text.startsWith(USB_LIST)) 0 else 1 }))
        val usb = Usb()
        var next = 0
        return starts.mapIndexedNotNull { i, at ->
            val (engineName, transport, number) = START.find(oldestFirst[at].text)!!.destructured
            // By time, not by place: lines of the same millisecond have no order in the merged log.
            while (next < events.size && events[next].timeMillis <= oldestFirst[at].timeMillis) usb.read(events[next++])
            if (transport != "USB") return@mapIndexedNotNull null
            val engine = Engine.valueOf(engineName)
            val window = oldestFirst.subList(at, starts.getOrElse(i + 1) { oldestFirst.size })
            val decision = window.lastOrNull { it.source == LogSource.CARPLAY && DECISION.containsMatchIn(it.text) }
                ?.let { DECISION.find(it.text)!!.groupValues[2] == "true" }
            val by = when {
                engine == Engine.CARPLAY && decision == true -> BY_SIGNATURE
                engine == Engine.CARPLAY && decision == false -> null
                else -> usb.recognises(engine)
            } ?: return@mapIndexedNotNull null
            Session(at, engine, number, window, by)
        }
    }

    /**
     * Null when the log has no AI Box session. [video] gives the "Video codec" and "Decoder" lines of the
     * session that starts at an index, as for a direct phone.
     */
    fun summarize(oldestFirst: List<LogLine>, sessions: List<Session> = sessions(oldestFirst), video: (Session) -> List<String>): String? {
        val newest = sessions.lastOrNull() ?: return null
        val aa = sessions.count { it.engine == Engine.ANDROID_AUTO }
        return buildString {
            appendLine("AI BOX")
            appendLine("  AI Box sessions in this log: ${sessions.size} (Android Auto $aa, CarPlay ${sessions.size - aa})")
            appendLine("  Newest session: " + (if (newest.engine == Engine.CARPLAY) "CarPlay" else "Android Auto") +
                (ended(newest, oldestFirst)?.let { ", ended ($it)" } ?: ", still running at export"))
            for (s in newestOfEach(sessions)) {
                val end = ended(s, oldestFirst)
                appendLine("${s.engine} through the AI Box #s${s.number}" + if (end == null) " (current session)" else " (last session)")
                appendLine("  Connection type: the AI Box on USB")
                appendLine("  Recognised by: ${s.recognisedBy}")
                video(s).forEach { appendLine(it) }
                val source = if (s.engine == Engine.CARPLAY) LogSource.CARPLAY else LogSource.ANDROID_AUTO
                val picture = s.window.firstOrNull { it.source == source && PICTURE.containsMatchIn(it.text) }
                appendLine("  First picture: " + (picture?.let { "%.1f s after the session start".format(java.util.Locale.ROOT, (it.timeMillis - s.window.first().timeMillis) / 1000.0) }
                    ?: "unknown (no first picture line for this session in the log)"))
                meter(s)?.let { appendLine(it) }
                appendLine("  Ended: " + (end ?: "still running at export"))
            }
        }.trimEnd()
    }

    /** The newest Android Auto session and the newest CarPlay one, in that order. */
    fun newestOfEach(sessions: List<Session>): List<Session> =
        listOf(Engine.ANDROID_AUTO, Engine.CARPLAY).mapNotNull { e -> sessions.lastOrNull { it.engine == e } }

    private fun meter(s: Session): String? = if (s.engine == Engine.ANDROID_AUTO) androidAutoMeter(s) else carPlayMeter(s)

    /**
     * CarLink 10203 (owner's request): the AI Box mostly runs Android Auto, whose pictures a second the
     * summary did not give (the 10170 log's 22 a second was counted by hand). From the engine's Throughput
     * lines of this session: shown a second, as received from the box, and dropped. Lines written before
     * `fed=` was added count without it.
     */
    private fun androidAutoMeter(s: Session): String? {
        val lines = s.window.filter { it.source == LogSource.ANDROID_AUTO }
        val windows = lines.mapNotNull { l -> THROUGHPUT.find(l.text)?.let { it to l.text } }
        val millis = windows.sumOf { it.first.groupValues[1].toLong() }
        if (millis <= 0) return null
        val shown = windows.sumOf { it.first.groupValues[2].toLong() } * 1000.0 / millis
        val fed = windows.mapNotNull { FED.find(it.second)?.groupValues?.get(1)?.toLong() }
        val dropped = windows.sumOf { AA_DROPPED.find(it.second)?.groupValues?.get(1)?.toLong() ?: 0L }
        val received = if (fed.size == windows.size) ", %.1f received".format(java.util.Locale.ROOT, fed.sum() * 1000.0 / millis) else ""
        return "  Picture from the box: %.1f frames a second shown on average$received, $dropped dropped, over %d s"
            .format(java.util.Locale.ROOT, shown, millis / 1000)
    }

    private fun carPlayMeter(s: Session): String? {
        val windows = s.window.filter { it.source == LogSource.CARPLAY }.mapNotNull { METER.find(it.text)?.destructured }
        val millis = windows.sumOf { it.component1().toLong() }
        if (millis <= 0) return null
        val fps = windows.sumOf { it.component2().toLong() } * 1000.0 / millis
        return "  Picture from the box: %.1f frames a second on average, ${windows.sumOf { it.component3().toLong() }} rejected, ${windows.sumOf { it.component4().toLong() }} resyncs"
            .format(java.util.Locale.ROOT, fps)
    }

    /** How the session ended, or null while it runs. A replaced session's own end line comes after the next start. */
    private fun ended(s: Session, all: List<LogLine>): String? {
        val mine = s.window.filter { it.source == LogSource.CARLINK }
        mine.firstNotNullOfOrNull { l -> FAILED.find(l.text)?.takeIf { it.groupValues[1] == s.engine.name } }?.let { return it.groupValues[2] }
        val replaced = s.startIndex + s.window.size < all.size
        val closed = all.subList(s.startIndex, all.size).any { l ->
            l.source == LogSource.CARLINK && CLOSED.find(l.text)?.let { it.groupValues[1] == s.engine.name && it.groupValues[2] == s.number } == true
        }
        return when { closed -> "stopped"; replaced -> "another session started"; else -> null }
    }
}

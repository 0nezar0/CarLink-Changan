package com.carlink.legacy.diagnostics

import android.content.Context
import com.carlink.legacy.autokit.LegacyBoxLog
import com.shilapi.xcertplay.DiagnosticRedactor
import com.shilapi.xcertplay.PrivateCrashLog
import com.shilapi.xcertplay.ProcessExitDiagnostics
import com.shilapi.xcertplay.SessionLogFile
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class LogSource(val tag: String) { CARPLAY("CP"), ANDROID_AUTO("AA"), CARLINK("CL") }

/** One line of the combined log. [level] is V/D/I/W/E/A when the source records it. */
data class LogLine(val timeMillis: Long, val source: LogSource, val level: Char?, val text: String) {
    val isProblem: Boolean get() = level == 'E' || level == 'A' || level == 'W'
}

/** What the engines last measured for the running session, read from their own logs. */
data class LinkFigures(
    val atMillis: Long,
    val incomingFps: Int?,
    val decoder: String?,
    val codec: String?,
    val dropped: Int?,
    val late: Int?,
    val decodeMs: Int?,
    val bitrateKbps: Int?,
) {
    /** The engines measure every five seconds; an older reading means the picture has stopped. */
    fun stopped(now: Long): Boolean = now - atMillis > FRESH_MILLIS

    companion object { const val FRESH_MILLIS = 13_000L }
}

enum class AudioKind { MEDIA, NAVIGATION, VOICE, CALL }

/** The sounds playing now, and the rate and buffer of the main one. */
data class AudioFigures(val playing: List<AudioKind>, val sampleRate: Int?, val bufferMillis: Int?)

/**
 * The connection log of modern CarLink's Diagnostics (`ConnectionLog`): the Android Auto receiver's
 * journal, the CarPlay engine's session log and CarLink's own events, merged. The engines have
 * already removed addresses, network names and passwords from their files. Call off the main thread.
 */
object LegacyConnectionLog {
    const val LINES_PER_SOURCE = 400
    private const val TAIL_BYTES = 192 * 1024L
    private const val EXPORT_LINES_PER_SOURCE = 8_000
    private const val EXPORT_TAIL_BYTES = 1024 * 1024L

    private fun androidAutoFiles(c: Context) = File(c.filesDir, "diagnostics").let { listOf(File(it, "previous.log"), File(it, "current.log")) }
    private fun carPlayFiles(c: Context) = File(c.filesDir, "logs").let { listOf(File(it, "previous.log"), File(it, "diplay.log")) }

    /** Changes when any source has a new line, so an unchanged log is not read again. */
    fun stamp(c: Context): Long = (androidAutoFiles(c) + carPlayFiles(c))
        .fold(LegacyBoxLog.count) { acc, f -> acc * 31 + f.length() * 7 + f.lastModified() }

    /** Every source, newest first. */
    fun read(c: Context): List<LogLine> = merge(
        parseAndroidAuto(androidAutoFiles(c).flatMap { tail(it, TAIL_BYTES) }).takeLast(LINES_PER_SOURCE),
        carPlayFiles(c).flatMap { parseCarPlay(tail(it, TAIL_BYTES), it.lastModified()) }.takeLast(LINES_PER_SOURCE),
        events(),
    )

    private fun events() = LegacyBoxLog.entries().mapNotNull { e ->
        DiagnosticRedactor.redact(e.message)?.let { LogLine(e.timeMillis, LogSource.CARLINK, null, "${e.tag}: $it") }
    }

    /** Sources given oldest first, merged newest first. */
    fun merge(vararg sources: List<LogLine>): List<LogLine> =
        sources.toList().flatMap { it.asReversed() }.sortedByDescending { it.timeMillis }

    /** "<epoch millis> [<android.util.Log priority>] <message>" */
    fun parseAndroidAuto(lines: List<String>): List<LogLine> = lines.mapNotNull { raw ->
        val match = ANDROID_AUTO_LINE.matchEntire(raw.trimEnd()) ?: return@mapNotNull null
        val time = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        LogLine(time, LogSource.ANDROID_AUTO, "??VDIWEA".getOrNull(match.groupValues[2].toInt())?.takeIf { it != '?' }, match.groupValues[3])
    }

    /**
     * "HH:mm:ss.SSS  <message>" after a header with the date. Without the header (the file's end was
     * read) the last line is as old as the file, so the days are counted back from there.
     */
    fun parseCarPlay(lines: List<String>, fileModified: Long): List<LogLine> {
        val times = ArrayList<Pair<Long, String>>(lines.size)
        var day = 0L
        var last = -1L
        for (raw in lines) {
            val m = CARPLAY_LINE.matchEntire(raw.trimEnd()) ?: continue
            val (h, min, s, ms) = m.destructured
            val time = ((h.toLong() * 60 + min.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong()
            if (last >= 0 && time < last - HOUR_MILLIS) day++
            last = time
            times += (day * DAY_MILLIS + time) to m.groupValues[5]
        }
        val header = lines.firstNotNullOfOrNull { CARPLAY_HEADER.find(it) }
            ?.let { runCatching { SimpleDateFormat(DATE, Locale.US).parse(it.groupValues[1])?.time }.getOrNull() }
        val midnight = Calendar.getInstance().apply {
            timeInMillis = header ?: if (fileModified > 0) fileModified else System.currentTimeMillis()
            if (header == null) add(Calendar.DAY_OF_MONTH, -day.toInt())
            for (field in listOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND)) set(field, 0)
        }.timeInMillis
        return times.map { (time, text) -> LogLine(midnight + time, LogSource.CARPLAY, carPlayLevel(text), text) }
    }

    private fun carPlayLevel(message: String): Char? {
        val m = message.lowercase(Locale.ROOT)
        return when {
            // The engine's ten-second cable summary counts idle timeouts of a healthy session.
            "wired io " in m -> if ("result=failed" in m) 'E' else if ("result=ended" in m) 'W' else null
            "error" in m || "failed" in m || "exception" in m -> 'E'
            "warn" in m || "timeout" in m || "timed out" in m -> 'W'
            else -> null
        }
    }

    /** The last figures of the session that began at [since] (or in the last hour when that is not known). */
    fun figures(newestFirst: List<LogLine>, androidAuto: Boolean, since: Long?, now: Long = System.currentTimeMillis()): LinkFigures? {
        val from = since ?: (now - HOUR_MILLIS)
        val lines = newestFirst.filter {
            it.source == (if (androidAuto) LogSource.ANDROID_AUTO else LogSource.CARPLAY) && it.timeMillis >= from
        }
        if (androidAuto) {
            val readings = lines.filter { it.text.contains("Throughput over ") }
            val newest = readings.firstOrNull() ?: return null
            val decoder = value(newest.text, "codec=([^\\s,]+)")?.takeIf { it != "null" }
            return LinkFigures(newest.timeMillis, value(newest.text, "fed=\\d+ \\((\\d+)fps\\)")?.toIntOrNull(), decoder, codecName(decoder),
                readings.sumOf { value(it.text, "dropped=(\\d+)")?.toIntOrNull() ?: 0 }, null, null, null)
        }
        // " stream=" marks a second screen (a dashboard map), not the main picture.
        val readings = lines.filter { it.text.contains("video stats ") && " stream=" !in it.text }
        val newest = readings.firstOrNull() ?: return null
        val configured = lines.firstOrNull { DECODER.containsMatchIn(it.text) }?.let { DECODER.find(it.text) }
        return LinkFigures(newest.timeMillis, value(newest.text, "rx=([\\d.,]+)fps")?.replace(',', '.')?.toDoubleOrNull()?.let { Math.round(it).toInt() },
            configured?.groupValues?.get(1), codecName(configured?.groupValues?.get(2)),
            lines.firstNotNullOfOrNull { value(it.text, "stale frame dropped count=(\\d+)") }?.toIntOrNull() ?: 0,
            readings.sumOf { value(it.text, " late=(\\d+)")?.toIntOrNull() ?: 0 },
            value(newest.text, "decode p50=(\\d+)ms")?.toIntOrNull(), value(newest.text, "kbps=(\\d+)")?.toIntOrNull())
    }

    /** The sounds now playing and their rate; null when the engine has not said anything about sound yet. */
    fun audio(newestFirst: List<LogLine>, androidAuto: Boolean, since: Long?, now: Long = System.currentTimeMillis()): AudioFigures? {
        val from = since ?: (now - HOUR_MILLIS)
        val lines = newestFirst.filter {
            it.source == (if (androidAuto) LogSource.ANDROID_AUTO else LogSource.CARPLAY) && it.timeMillis >= from
        }
        if (androidAuto) {
            // The receiver notes each sound's start and end. Its three channels: media, speech (directions too) and system sounds.
            val running = LinkedHashMap<AudioKind, Int>()
            var known = false
            for (line in lines.asReversed()) {
                val start = AUDIO_START.find(line.text)
                val stop = AUDIO_STOP.find(line.text)
                if (start != null) {
                    known = true
                    val kind = when (start.groupValues[1]) { "6" -> AudioKind.MEDIA; "4" -> AudioKind.VOICE; "5" -> AudioKind.NAVIGATION; else -> continue }
                    running[kind] = start.groupValues[2].toInt()
                } else if (stop != null) when (stop.groupValues[1]) {
                    "AUDIO" -> running.remove(AudioKind.MEDIA)
                    "AUDIO1" -> running.remove(AudioKind.VOICE)
                    "AUDIO2" -> running.remove(AudioKind.NAVIGATION)
                }
            }
            return if (known) AudioFigures(running.keys.sorted(), running.values.firstOrNull(), null) else null
        }
        val stats = lines.filter { it.text.contains("audio stats audioType=") }
        if (stats.isEmpty()) return null
        val latest = stats.filter { now - it.timeMillis <= LinkFigures.FRESH_MILLIS && "ended=true" !in it.text }
            .distinctBy { value(it.text, "audioType=(\\S+)") }.filter { "playing=true" in it.text }
        val first = latest.firstOrNull { audioKind(value(it.text, "audioType=(\\S+)")) == AudioKind.MEDIA } ?: latest.firstOrNull()
        val rate = first?.let { value(it.text, "sampleRate=(\\d+)") }?.toIntOrNull()?.takeIf { it > 0 }
        val queued = first?.let { value(it.text, "estimatedQueuedFrames=(\\d+)") }?.toLongOrNull()
        return AudioFigures(latest.mapNotNull { audioKind(value(it.text, "audioType=(\\S+)")) }.distinct().sorted(), rate,
            if (rate != null && queued != null) (queued * 1000 / rate).toInt() else null)
    }

    private fun audioKind(type: String?): AudioKind? = when (type?.lowercase(Locale.ROOT)) {
        "media", "music", "compatibility" -> AudioKind.MEDIA
        "alert", "navigation", "guidance", "tts" -> AudioKind.NAVIGATION
        "speechrecognition", "speech", "siri", "voice", "assistant" -> AudioKind.VOICE
        "telephony", "call", "ringtone" -> AudioKind.CALL
        else -> null
    }

    private fun value(text: String, pattern: String) = Regex(pattern).find(text)?.groupValues?.get(1)

    private fun codecName(from: String?): String? = from?.lowercase(Locale.ROOT)?.let {
        if ("hevc" in it || "h265" in it) "HEVC" else if ("avc" in it || "h264" in it) "H.264" else null
    }

    /** The whole report, as Share log and Copy full log give it; [names] (the owner's phones) are hidden. */
    fun report(c: Context, header: String, names: List<String>): String {
        val androidAuto = parseAndroidAuto(androidAutoFiles(c).flatMap { tail(it, EXPORT_TAIL_BYTES) }).takeLast(EXPORT_LINES_PER_SOURCE)
        val runs = SessionLogFile.REPORT_NAMES.map { File(c.filesDir, "logs/$it") }.filter { it.isFile }.takeLast(4)
        val carPlay = runs.flatMap { parseCarPlay(tail(it, EXPORT_TAIL_BYTES / 2), it.lastModified()) }.takeLast(EXPORT_LINES_PER_SOURCE)
        val time = SimpleDateFormat(DATE, Locale.US)
        val text = buildString {
            appendLine(header)
            appendLine()
            appendLine("=== Recent process exits ===")
            appendLine(runCatching { ProcessExitDiagnostics.report(c) }.getOrElse { "failed (${it.javaClass.simpleName})" })
            for (name in PrivateCrashLog.reportNames) {
                val crash = tail(File(c.filesDir, "logs/$name"), TAIL_BYTES).mapNotNull(DiagnosticRedactor::redact)
                if (crash.any { it.isNotBlank() }) { appendLine("=== $name ==="); crash.forEach { appendLine(it) } }
            }
            val combined = merge(androidAuto, carPlay, events()).asReversed()
            val boxSummary = LegacyBoxSessionSummary.summarize(combined)
            if (boxSummary.isNotEmpty()) {
                appendLine()
                appendLine("=== Box sessions ===")
                boxSummary.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("=== Connection log ===")
            for (line in combined) {
                append(time.format(Date(line.timeMillis))).append("  ").append(line.source.tag).append(' ')
                    .append(line.level ?: '-').append("  ").appendLine(line.text)
            }
        }
        return hide(text, names)
    }

    fun hide(text: String, names: List<String>): String =
        names.map(String::trim).filter { it.length > 2 && !it.equals("iPhone", ignoreCase = true) }.distinct()
            .fold(text) { t, name -> t.replace(name, "[phone]", ignoreCase = true) }

    /** The clipboard takes about 1 MB in one piece: a longer report keeps its head and its newest lines. */
    fun clip(text: String): String =
        if (text.length <= CLIP_MAX) text else text.take(CLIP_HEAD) + "\n…\n" + text.takeLast(CLIP_MAX - CLIP_HEAD)

    private const val CLIP_MAX = 300_000
    private const val CLIP_HEAD = 12_000

    private fun tail(file: File, bytes: Long): List<String> = runCatching {
        if (!file.isFile) return emptyList()
        RandomAccessFile(file, "r").use { raf ->
            val start = (raf.length() - bytes).coerceAtLeast(0)
            raf.seek(start)
            val content = ByteArray((raf.length() - start).toInt())
            raf.readFully(content)
            String(content, Charsets.UTF_8).lines().let { if (start > 0) it.drop(1) else it }
        }
    }.getOrDefault(emptyList())

    private const val HOUR_MILLIS = 60 * 60 * 1000L
    private const val DAY_MILLIS = 24 * HOUR_MILLIS
    private const val DATE = "yyyy-MM-dd HH:mm:ss.SSS"
    // The receiver puts the writing thread's number ("[2] ") before each message.
    private val ANDROID_AUTO_LINE = Regex("(\\d{4,})\\s+\\[(\\d)]\\s?(?:\\[\\d+]\\s)?(.*)")
    private val CARPLAY_LINE = Regex("(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})\\s+(.*)")
    private val CARPLAY_HEADER = Regex("DiPlay log started (\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3})")
    private val AUDIO_START = Regex("AudioDecoder\\.start: channel=(\\d+), .*sampleRate=(\\d+)")
    private val AUDIO_STOP = Regex("Audio Stop: (\\w+)")
    private val DECODER = Regex("(?:^|\\s)decoder=(\\S+) mime=(\\S+) size=")
}

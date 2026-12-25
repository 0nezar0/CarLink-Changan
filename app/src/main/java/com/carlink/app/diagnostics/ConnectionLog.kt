package com.carlink.app.diagnostics

import android.content.Context
import com.carlink.core.detect.ExternalBluetoothProbe
import com.carlink.core.connection.aa.RfcommProbeSnapshot
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.diagnostics.LogMasking
import com.carlink.core.diagnostics.ProcessTag
import com.carlink.core.settings.UnifiedSettingsStore
import com.carlink.core.settings.WifiEnvironmentReader
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Where a connection-log line came from. */
enum class LogSource { CARPLAY, ANDROID_AUTO, CARLINK }

/** One line of the combined connection log. [level] is V/D/I/W/E/A when the source records it. */
data class LogLine(val timeMillis: Long, val source: LogSource, val level: Char?, val text: String) {
    val isProblem: Boolean get() = level == 'E' || level == 'A' || level == 'W'
}

/**
 * The combined connection log Diagnostics shows: DiAuto's journal (written by the `:aa`
 * process to `files/diagnostics/`), DiPlay's session log (`files/logs/diplay.log`) and
 * CarLink's own [EventLog]. All three files belong to this app, so the main process reads them
 * directly. Call [read] and [export] off the main thread.
 */
object ConnectionLog {
    /** Lines kept per source; the screen shows the newest first. */
    const val LINES_PER_SOURCE = 400
    internal const val AA_EXPORT_LINES = 8_000
    internal const val EXPORT_EVENT_LINES = 8_000
    private const val AA_EXPORT_TAIL_BYTES = 1024 * 1024L
    private const val TAIL_BYTES = 192 * 1024L

    fun diAutoFiles(context: Context): List<File> =
        File(context.filesDir, "diagnostics").let { listOf(File(it, "previous.log"), File(it, "current.log")) }

    fun diPlayFiles(context: Context): List<File> =
        File(context.filesDir, "logs").let { listOf(File(it, "previous.log"), File(it, "diplay.log")) }

    /** A cheap fingerprint of the engine log files, to skip re-reading when nothing changed. */
    fun stamp(context: Context): Long =
        (diAutoFiles(context) + diPlayFiles(context)).fold(17L) { acc, f -> acc * 31 + f.length() * 7 + f.lastModified() }

    /** Each engine's recent lines, oldest first: DiAuto, then DiPlay. */
    fun readEngines(context: Context): List<List<LogLine>> = listOf(
        parseDiAuto(diAutoFiles(context).flatMap { tail(it) }).takeLast(LINES_PER_SOURCE),
        diPlayFiles(context).flatMap { file -> parseDiPlay(tail(file), file.lastModified()) }.takeLast(LINES_PER_SOURCE),
    )

    /** More AA history only for the shared export. Keep the live Diagnostics cap and other sources. */
    internal fun readForExport(context: Context, entries: List<EventLog.Entry> = EventLog.entries.value): List<LogLine> =
        merge(
            exportAa(diAutoFiles(context)),
            diPlayFiles(context).flatMap { parseDiPlay(tail(it, AA_EXPORT_TAIL_BYTES), it.lastModified()) }.takeLast(8_000),
            exportEvents(withSaved(context, entries, AA_EXPORT_TAIL_BYTES)),
        )

    internal fun exportAa(files: List<File>): List<LogLine> =
        parseDiAuto(files.flatMap { tail(it, AA_EXPORT_TAIL_BYTES) }).takeLast(AA_EXPORT_LINES)

    /** Preserve the chronological cross-process P2P trace separately from ordinary CarLink events. */
    internal fun exportEvents(entries: List<EventLog.Entry>): List<LogLine> =
        // CarLink 10193: the export kept only the last 400 events, so a day's box sessions were cut
        // (CS75 log 2026-12-24: exactly 400 lines, from 21:29; the iPhone sessions earlier were lost).
        (entries.filterNot { it.tag == "CarLink-P2P" || it.tag == "AIBox-USB" }.takeLast(EXPORT_EVENT_LINES)
            .map { LogLine(it.timeMillis, LogSource.CARLINK, null, "${it.tag}: ${it.message}") } +
            entries.filter { it.tag == "AIBox-USB" }.takeLast(4_000).map { LogLine(it.timeMillis, LogSource.CARLINK, null, "${it.tag}: ${it.message}") } +
            entries.filter { it.tag == "CarLink-P2P" }.takeLast(1200).map {
                LogLine(it.timeMillis, LogSource.CARLINK, null, "${it.tag}: ${it.message}")
            }).sortedBy { it.timeMillis }

    /** Like [read], without the per-source line cap, so an older session's lines are still found. */
    fun readAll(context: Context, entries: List<EventLog.Entry> = EventLog.entries.value): List<LogLine> =
        merge(*(listOf(
            parseDiAuto(diAutoFiles(context).flatMap { tail(it) }),
            diPlayFiles(context).flatMap { file -> parseDiPlay(tail(file), file.lastModified()) },
            events(withSaved(context, entries)),
        )).toTypedArray())

    /** CarLink's own events as log lines, oldest first. */
    fun events(entries: List<EventLog.Entry>): List<LogLine> =
        entries.takeLast(LINES_PER_SOURCE).map { LogLine(it.timeMillis, LogSource.CARLINK, null, "${it.tag}: ${it.message}") }

    /** Every source merged, newest first. */
    fun read(context: Context, entries: List<EventLog.Entry> = EventLog.entries.value): List<LogLine> =
        merge(*(readEngines(context) + listOf(events(withSaved(context, entries)))).toTypedArray())

    /**
     * The in-memory events start at this process's start; a report filed after a restart (the
     * ignition was off) needs the earlier ones from `files/logs/carlink*.log` too.
     */
    fun withSaved(context: Context, entries: List<EventLog.Entry>, tailBytes: Long = TAIL_BYTES): List<EventLog.Entry> {
        val dir = File(context.filesDir, "logs")
        val saved = listOf(File(dir, "carlink.previous.log"), File(dir, "carlink.log"))
            .filter { it.isFile }.flatMap { tail(it, tailBytes) }.mapNotNull(::parseSaved)
        return mergeSaved(saved, entries)
    }

    /**
     * Every saved line, plus the in-memory entries not written yet, oldest first. The file is read
     * whole, not only before this process's first entry: another CarLink process writing the same
     * file (CS75, 2026-12-16, after a quick boot) had its later lines left out of the export. An
     * entry counts as saved when time, tag and first line match; lines the file holds twice stay twice.
     */
    internal fun mergeSaved(saved: List<EventLog.Entry>, entries: List<EventLog.Entry>): List<EventLog.Entry> {
        fun key(e: EventLog.Entry) = Triple(e.timeMillis, e.tag, e.message.lineSequence().firstOrNull().orEmpty())
        val written = saved.mapTo(HashSet(), ::key)
        return (saved + entries.filter { key(it) !in written }).sortedBy { it.timeMillis }
    }

    /** One `carlink.log` line, "epochMillis [tag] message" (EventLog.add), or null. */
    fun parseSaved(line: String): EventLog.Entry? {
        val match = SAVED_LINE.matchEntire(line.trimEnd()) ?: return null
        return EventLog.Entry(match.groupValues[1].toLongOrNull() ?: return null, match.groupValues[2], match.groupValues[3])
    }

    private val SAVED_LINE = Regex("""^(\d{10,})\s+\[([^\]]*)]\s?(.*)$""")

    /** Merges sources given oldest first into one list, newest first; same-millisecond lines keep their order reversed. */
    fun merge(vararg sources: List<LogLine>): List<LogLine> =
        sources.toList().flatMap { it.asReversed() }.sortedByDescending { it.timeMillis }

    /**
     * DiAuto: "<epoch millis> [<android.util.Log priority>] <message>", already redacted by
     * DiAuto; addresses are masked again in case an older build wrote the file.
     */
    fun parseDiAuto(lines: List<String>): List<LogLine> = lines.mapNotNull { raw ->
        val match = DIAUTO_LINE.matchEntire(raw.trimEnd()) ?: return@mapNotNull null
        val time = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        val level = when (match.groupValues[2].toIntOrNull()) {
            2 -> 'V'; 3 -> 'D'; 4 -> 'I'; 5 -> 'W'; 6 -> 'E'; 7 -> 'A'
            else -> null
        }
        LogLine(time, LogSource.ANDROID_AUTO, level, LogMasking.mask(match.groupValues[3]))
    }

    /**
     * DiPlay: a header "DiPlay log started yyyy-MM-dd HH:mm:ss.SSS …", then "HH:mm:ss.SSS  <message>".
     * Lines carry only the time of day, so the date comes from the header (or the file's
     * modification time) and moves on a day when the clock wraps past midnight.
     */
    fun parseDiPlay(lines: List<String>, fileModified: Long): List<LogLine> {
        val header = lines.firstNotNullOfOrNull { DIPLAY_HEADER.find(it) }
        val day = Calendar.getInstance()
        val start = header?.let { runCatching { headerFormat().parse(it.groupValues[1]) }.getOrNull() }
        day.time = start ?: Date(if (fileModified > 0) fileModified else System.currentTimeMillis())
        day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0); day.set(Calendar.SECOND, 0); day.set(Calendar.MILLISECOND, 0)
        var lastTime = -1L
        val out = ArrayList<LogLine>(lines.size)
        for (raw in lines) {
            val match = DIPLAY_LINE.matchEntire(raw.trimEnd()) ?: continue
            val (h, m, s, ms) = match.destructured
            var time = day.timeInMillis + ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong()
            if (lastTime >= 0 && time < lastTime - 60 * 60 * 1000) {
                day.add(Calendar.DAY_OF_MONTH, 1)
                time += 24 * 60 * 60 * 1000L
            }
            lastTime = time
            val message = match.groupValues[5]
            out += LogLine(time, LogSource.CARPLAY, diPlayLevel(message), LogMasking.mask(message))
        }
        return out
    }

    internal fun diPlayLevel(message: String, sdk: Int = android.os.Build.VERSION.SDK_INT): Char? {
        var lower = message.lowercase(Locale.ROOT)
        if ("receivecounters" in lower) {
            // DiPlay's optional kernel receive counters: a counter's name ("…ErrorsDelta=0") is no error.
            lower = lower.replace(COUNTER_DELTA, "")
            // Android 10 and later close /proc/net and the interface statistics to apps, so a
            // missing file there is expected, not a problem.
            val failures = lower.split("failureclass=").drop(1)
            if (sdk >= 29 && failures.isNotEmpty() && failures.all { it.startsWith("filenotfoundexception") }) return null
        }
        // A counter named after an error whose value is zero or none is no error
        // (audio stats: "writeErrors=0 lastWriteError=none").
        lower = lower.replace(ZERO_ERROR_COUNTER, "")
        return when {
            // DiPlay's 10 s wired io summary: an idle iAP2 control read times out every 100 ms in a
            // healthy session (issue #5 reports were all such lines). Only a failure or end is a problem.
            "wired io " in lower -> when {
                "result=failed" in lower -> 'E'
                "result=ended" in lower -> 'W'
                else -> null
            }
            "error" in lower || "failed" in lower || "exception" in lower -> 'E'
            "warn" in lower || "timeout" in lower || "timed out" in lower -> 'W'
            else -> null
        }
    }

    private val COUNTER_DELTA = Regex("[a-z0-9]+delta=-?\\d+")
    private val ZERO_ERROR_COUNTER = Regex("[a-z0-9]*(error|errors|failed|failures|exception)s?=(\\+?0|none)\\b")

    /** The last [TAIL_BYTES] of a file as lines (the first, likely partial, line dropped). */
    internal fun tail(file: File, maxBytes: Long = TAIL_BYTES): List<String> = runCatching {
        if (!file.isFile) return emptyList()
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val start = (length - maxBytes).coerceAtLeast(0)
            raf.seek(start)
            val bytes = ByteArray((length - start).toInt())
            raf.readFully(bytes)
            val lines = String(bytes, Charsets.UTF_8).lines()
            // Keep DiPlay's header even when the tail starts mid-file: it carries the date.
            if (start > 0) lines.drop(1) else lines
        }
    }.getOrDefault(emptyList())

    /** One plain-text report of every line, oldest first, for sharing. */
    fun format(lines: List<LogLine>, header: String): String = buildString {
        appendLine(header)
        appendLine()
        for (engine in com.carlink.core.core.Engine.values()) {
            GitHubIssueReport.lastCheckpoint(lines, engine)?.let { appendLine("Last $engine attempt: $it") }
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        for (line in lines.sortedBy { it.timeMillis }) {
            append(time.format(Date(line.timeMillis))).append("  ")
            append(sourceTag(line.source)).append(' ')
            append(line.level ?: '-').append("  ")
            appendLine(line.text)
        }
    }

    /** The shared log's header followed by the probe's block. */
    fun withProbe(header: String, probeBlock: String): String = "$header\n\n$probeBlock"

    /** The header followed by a blank line and the last session facts; the header alone without facts. */
    fun withFacts(header: String, facts: String): String = if (facts.isEmpty()) header else "$header\n\n$facts"

    fun sourceTag(source: LogSource): String = when (source) {
        LogSource.CARPLAY -> "CP"
        LogSource.ANDROID_AUTO -> "AA"
        LogSource.CARLINK -> "CL"
    }

    /**
     * Writes the combined log into the shared cache folder and returns it (see CarLinkFileProvider).
     * The car stereo's Bluetooth probe follows the header as one block: it says which external
     * module route a stereo needs (design/EXTERNAL_BLUETOOTH.md).
     */
    fun export(context: Context, header: String, additionalPrivateValues: List<String> = emptyList()): File {
        val dir = File(context.cacheDir, CarLinkFileProvider.SHARED_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val stereo = runCatching { ExternalBluetoothProbe.await(context).format() }.getOrElse { "External Bluetooth probe: failed (${it.message})" }
        val savedSettings = runCatching { UnifiedSettingsStore(context).load() }.getOrNull()
        val wifi = savedSettings?.let { runCatching { WifiEnvironmentReader.read(context, it) }.getOrNull() }
        // Passwords are hidden wherever they appear; network names only as whole words.
        val savedPasswords = listOfNotNull(
            savedSettings?.carHotspot?.password, savedSettings?.homeWifi?.password, wifi?.systemHotspot?.password,
        )
        val savedNames = listOfNotNull(
            savedSettings?.carHotspot?.ssid, savedSettings?.homeWifi?.ssid, wifi?.systemHotspot?.ssid, wifi?.joinedSsid,
        )
        val privacy = ExportLogPrivacy(additionalPrivateValues + savedPasswords, savedNames)
        // The newest session of each engine: connection type, video standard and decoder, from the log lines.
        // CarLink 10196: from the lines the export holds; the last 400 events counted 2 box sessions of 30 (car log 2026-12-24).
        val entries = readForExport(context)
        val facts = runCatching { SessionFactsSummary.summarize(entries) }.getOrElse { "" }
        val diagnostics = savedSettings?.advancedDiagnostics ?: com.carlink.core.settings.AdvancedDiagnostics()
        val bluetooth = if (diagnostics.enabled && android.os.Build.VERSION.SDK_INT == 28 &&
            android.os.Build.HARDWARE == "sun8iw17p1" && android.os.Build.BOARD == "exdroid") readBluetoothLog(context, privacy::redact) else null
        val rfcomm = RfcommProbeSnapshot.format(context, diagnostics.enabled) + (bluetooth?.let { "\n${it.status}" } ?: "")
        val probe = "${diagnostics.header()}\n$rfcomm"
        val usbInventory = com.carlink.core.entry.AiBoxUsbTrace.inventory(context)
        val combined = format(entries, withFacts(withProbe(withProbe(withProbe(header, stereo), probe), usbInventory), facts))
        val sanitized = combined.lineSequence().joinToString("\n", transform = privacy::redact)
        return File(dir, "carlink-connection-log-$stamp.txt").apply {
            // Keep the original write/append path. Never write an unfiltered report to the cache.
            writeText(sanitized)
            appendText("\n\n==== System log (CarLink processes) ====\n")
            appendText(systemLogNote(ProcessTag.current, liveProcesses(context), context.packageName) + "\n")
            appendText(appLogcat(privacy::redact))
            appendText("\n\n==== Wheel and media keys (system log, as far back as it goes) ====\n")
            appendText(keyLogcat(privacy::redact))
            bluetooth?.let {
                appendText("\n\n==== Bluetooth stack log (Android-authorized view) ====\n${it.status}\n")
                if (it.lines.isNotEmpty()) appendText(it.lines.joinToString("\n", postfix = "\n"))
            }
        }
    }

    /**
     * What the system log section holds and how to read its pids: Android hands an app every line of
     * its own user id, so lines of CarLink processes that already ended are there too, but on a busy
     * stereo it keeps about the last minute and may drop lines (Android 9's logd), so a missing line
     * proves nothing. carlink.log's own `pid=… proc=…` tags (ProcessTag) are the record that lasts.
     */
    fun systemLogNote(exporter: String, live: List<Pair<Int, String>>, packageName: String): String {
        val alive = if (live.isEmpty()) "unknown" else live.sortedBy { it.first }.joinToString(", ") { (pid, name) -> ProcessTag.format(pid, name, packageName) }
        return "(every line of this app's user id, from live and ended CarLink processes, as far back as Android keeps it; " +
            "a missing line proves nothing) exported by ${exporter.ifEmpty { "pid=? proc=?" }}; alive at export: $alive"
    }

    /** This app's own processes alive now (pid, process name); empty when unreadable. */
    private fun liveProcesses(context: Context): List<Pair<Int, String>> = runCatching {
        context.getSystemService(android.app.ActivityManager::class.java)?.runningAppProcesses.orEmpty()
            .map { it.pid to it.processName }
    }.getOrDefault(emptyList())

    /** The newest [LOGCAT_LINES] lines of this app's own system log, masked like the engine logs; never throws. */
    fun appLogcat(redact: (String) -> String = ::maskLogcat): String = logcat(appLogcatCommand(), redact)

    /** No --pid filter: Android already limits an app to its own user id, and a pid filter would drop ended processes. */
    fun appLogcatCommand(): List<String> = listOf("logcat", "-d", "-v", "threadtime", "-t", LOGCAT_LINES.toString())

    /**
     * The wheel and media keys DiPlay saw ([KEY_TAGS]), read only at export: the system log keeps these few
     * lines far longer than the last [LOGCAT_LINES] of everything, so a key pressed minutes before the export
     * still shows what the head unit sent (a CS75, 2026-12-10: Next stopped the song with sound through CarLink).
     * Nothing is logged or kept while driving; never throws.
     */
    fun keyLogcat(redact: (String) -> String = ::maskLogcat): String = logcat(keyLogcatCommand(), redact)

    /** `logcat -s` with only [KEY_TAGS], newest [KEY_LINES]. */
    fun keyLogcatCommand(): List<String> =
        listOf("logcat", "-d", "-v", "threadtime", "-t", KEY_LINES.toString(), "-s") + KEY_TAGS.map { "$it:V" }

    internal data class BluetoothLog(val lines: List<String>, val reason: String) {
        val status: String get() = "Bluetooth stack log: readable=${if (lines.isEmpty()) "no" else "yes"} " +
            "lines=${lines.size} reason=$reason"
    }

    private val BLUETOOTH_TAGS = listOf("bt_btif_sock", "bt_rfcomm", "bt_sdp", "bt_btif", "BluetoothSocket", "BtGatt", "nfore")
    internal fun bluetoothLogCommand() =
        listOf("logcat", "-d", "-v", "threadtime", "-t", "2000", "-s") + BLUETOOTH_TAGS.map { "$it:V" }

    private val BLUETOOTH_LINE = Regex(
        """^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d+\s+(\d+)\s+\d+\s+[VDIWEAF]\s+([^:]+):.*$""",
    )

    internal fun bluetoothLogView(output: Sequence<String>, bluetoothPids: Set<Int>, redact: (String) -> String): BluetoothLog {
        // The app's own BluetoothSocket lines don't prove that the vendor process is readable.
        val visible = output.mapNotNull { line ->
            val match = BLUETOOTH_LINE.matchEntire(line) ?: return@mapNotNull null
            if (match.groupValues[1].toIntOrNull() !in bluetoothPids || match.groupValues[2].trim() !in BLUETOOTH_TAGS)
                return@mapNotNull null
            redact(line)
        }.toList()
        return BluetoothLog(visible, if (visible.isEmpty()) "no-confirmed-stack-lines" else "stack-pid-matched")
    }

    private fun readBluetoothLog(context: Context, redact: (String) -> String): BluetoothLog = runCatching {
        val names = setOf("com.android.bluetooth", "com.nforetek.bt")
        val pids = liveProcesses(context).filter { (_, name) -> name.substringBefore(':') in names }.map { it.first }.toSet()
        val process = ProcessBuilder(bluetoothLogCommand()).redirectErrorStream(true).start()
        try {
            val task = java.util.concurrent.FutureTask {
                process.inputStream.bufferedReader().useLines { bluetoothLogView(it.take(2_050), pids, redact) }
            }
            Thread(task, "carlink-bt-log-export").apply { isDaemon = true }.start()
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) BluetoothLog(emptyList(), "timeout")
            else if (process.exitValue() != 0) BluetoothLog(emptyList(), "logcat-unavailable")
            else task.get(1, java.util.concurrent.TimeUnit.SECONDS).let {
                if (pids.isEmpty()) BluetoothLog(emptyList(), "stack-pid-not-visible") else it
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }.getOrElse { BluetoothLog(emptyList(), "logcat-unavailable") }

    private fun logcat(command: List<String>, redact: (String) -> String): String = runCatching {
        readLogcatProcess(ProcessBuilder(command).redirectErrorStream(true).start(), redact)
    }.getOrElse { "(logcat unavailable: ${it.javaClass.simpleName})\n" }

    /** A blocking readLine() can outlive the deadline on Android 9. Read on a worker and enforce
     * the deadline independently. Keep only already-redacted complete lines on timeout. */
    internal fun readLogcatProcess(
        process: Process,
        redact: (String) -> String,
        timeoutMillis: Long = LOGCAT_TIMEOUT_MILLIS,
    ): String {
        val out = StringBuffer()
        val reader = java.util.concurrent.FutureTask {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (Thread.currentThread().isInterrupted) break
                    out.append(redact(line) + "\n")
                }
            }
        }
        try {
            Thread(reader, "carlink-logcat-export").apply { isDaemon = true }.start()
            reader.get(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            return out.toString().ifBlank { "(empty)\n" }
        } catch (_: java.util.concurrent.TimeoutException) {
            return out.toString() + "[cut: logcat took too long]\n"
        } finally {
            reader.cancel(true)
            if (process.isAlive) process.destroyForcibly()
        }
    }

    /** Bluetooth/Wi-Fi addresses (LogMasking) and anything that looks like a password or key value. */
    fun maskLogcat(line: String): String = LogMasking.mask(line).replace(SECRET) { "${it.groupValues[1]}=[hidden]" }

    private const val LOGCAT_LINES = 5000
    private const val KEY_LINES = 400

    /** DiPlay's media session ("media key KEYCODE_MEDIA_NEXT -> CarPlay 4 sent=true") and its wheel key service. */
    val KEY_TAGS = listOf("DiPlay-MediaKeys", "DiPlay-WheelKeys")
    private const val LOGCAT_TIMEOUT_MILLIS = 8_000L
    private val SECRET = Regex("(?i)\\b(password|passwd|passphrase|psk|pwd|secret|token)\\b\\s*[=:]\\s*\\S+")

    private fun headerFormat() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    // DiAuto prefixes the logging thread's id ("[2] ") to each message; it is noise here.
    private val DIAUTO_LINE = Regex("(\\d{10,})\\s+\\[(\\d)]\\s?(?:\\[\\d+]\\s)?(.*)")
    private val DIPLAY_LINE = Regex("(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})\\s+(.*)")
    private val DIPLAY_HEADER = Regex("DiPlay log started (\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3})")
}

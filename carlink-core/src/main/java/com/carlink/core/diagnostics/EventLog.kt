package com.carlink.core.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * CarLink's own connection events (detection, engine hand-offs, decisions), kept in memory in
 * the main process so Diagnostics can show them next to the engines' logs. A small ring buffer,
 * mirrored to `files/logs/carlink.log` once [attachFile] is called (Android's own log rotates
 * within minutes on busy devices, so connection timings were lost). Addresses are masked before
 * they are stored.
 *
 * Call [add] from anywhere in the main process; it is cheap and thread-safe.
 */
object EventLog {
    const val CAPACITY = 400

    data class Entry(val timeMillis: Long, val tag: String, val message: String)

    private val lock = Any()
    private val buffer = ArrayDeque<Entry>(CAPACITY)
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())

    /** Oldest first. */
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    @Volatile private var file: java.io.File? = null
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "carlink-eventlog").apply { isDaemon = true; priority = WRITER_PRIORITY } }
    private const val FILE_LIMIT_BYTES = 1_000_000L
    // Java 4 is Android's background nice level: log writes never compete with a projection's decoder.
    private const val WRITER_PRIORITY = 4

    /** Mirrors every entry to [dir]/carlink.log ("epochMillis [tag] message"), keeping one previous file. */
    fun attachFile(dir: java.io.File) {
        dir.mkdirs()
        file = java.io.File(dir, "carlink.log")
    }

    fun add(tag: String, message: String) = add(tag, message, System.currentTimeMillis())

    /** [add] with an explicit time (tests, imported entries). */
    fun add(tag: String, message: String, timeMillis: Long) = add(tag, message, timeMillis, null)

    /** afterPersist runs on the writer, after a successful append and release of the process lock. */
    internal fun add(tag: String, message: String, timeMillis: Long, afterPersist: (() -> Unit)?) {
        val entry = Entry(timeMillis, tag, LogMasking.mask(message))
        file?.let { target ->
            writer.execute {
                runCatching {
                    val lockFile = java.io.File(target.parentFile, "carlink.log.lock")
                    java.io.RandomAccessFile(lockFile, "rw").use { handle ->
                        handle.channel.lock().use {
                            if (target.length() > FILE_LIMIT_BYTES) target.renameTo(java.io.File(target.parentFile, "carlink.previous.log"))
                            target.appendText("${entry.timeMillis} [${entry.tag}] ${entry.message}\n")
                        }
                    }
                    afterPersist?.invoke()
                }
            }
        }
        synchronized(lock) {
            if (buffer.size == CAPACITY) buffer.removeFirst()
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
    }

    fun clear() = synchronized(lock) {
        buffer.clear()
        _entries.value = emptyList()
    }
}

/**
 * Masks hardware addresses the way DiAuto's report does ("[address]"), and the value of anything
 * written as `password=…`, `passphrase: …` or `psk=…` ("[hidden]"). The engines already drop such
 * lines when they write them; this covers CarLink's own log and older files.
 */
object LogMasking {
    // `[-:]`, not `[:-]`: Android's ICU regex reads `[:` as a POSIX class and fails to compile.
    private val mac = Regex("(?i)(?<![0-9a-f:])(?:[0-9a-f]{2}[-:]){5}[0-9a-f]{2}(?![0-9a-f:])")
    private val secret = Regex("(?i)\\b(password|passphrase|passwd|psk|pre.?shared.?key|wpa.?key)(\\s*(?:=|:)\\s*)(\"[^\"]*\"|'[^']*'|[^\\s,;)]+)")

    // Older builds logged Android Location.toString(), scaled coordinates and local phone
    // numbers. Keep tags and labelled state/counters, never the numeric private values.
    private val androidLocation = Regex("""(?i)\bLocation\[[^\r\n]*""")
    private val legacyLastKnown = Regex("""(?i)(\bLast known location:\s*)(?=[-+]?\p{Nd}|Location\[)[^\r\n]*""")
    private val positionPair = Regex("""(?i)(\b(?:location|coordinates|gps)["']?\s*[=:]\s*)[\[(]?\s*[-+]?\p{Nd}{1,3}(?:[.]\p{Nd}+)?\s*[,/]\s*[-+]?\p{Nd}{1,3}(?:[.]\p{Nd}+)?\s*[\])]?(?=\s|[,;}\]]|$)""")
    private val coordinate = Regex("""(?i)(\b(?:m?(?:latitude|longitude)(?:degrees|e[67])?|(?:lat|lon|lng)(?:e[67])?)["']?\s*[=:]\s*)["']?[-+]?\p{Nd}+(?:[.,]\p{Nd}+)?["']?(?![\p{L}\p{N}])""")
    private val phone = Regex("""(?i)(\b(?:phone[\s_-]*number|mobile[\s_-]*number|caller[\s_-]*(?:number|id)|dial(?:ed|led)[\s_-]*number|msisdn|telephone)["']?\s*[=:]\s*)["']?\+?[\p{Nd}(][\p{Nd}(). \t-]{3,26}[\p{Nd})]["']?(?=\s|[,;}\]]|$)""")
    private val internationalPhone = Regex("""(?<![\w+])\+[1-9\u0661-\u0669\u06f1-\u06f9]\p{Nd}{0,2}(?:[ .()-]?\p{Nd}){7,14}(?!\p{Nd})""")
    // Actual legacy DiAuto NextTurnDetail line, not arbitrary "destination=" (which may be a port).
    private val legacyRoad = Regex("""(?i)(\bNav: NextTurnDetail road=).*?(?=\s+hasNextTurn=|$)""")

    fun maskPrivatePositionAndPhone(text: String): String {
        val lastKnown = legacyLastKnown.replace(text) { it.groupValues[1] + "****" }
        val locations = androidLocation.replace(lastKnown, "Location[****]")
        val roads = legacyRoad.replace(locations) { it.groupValues[1] + "****" }
        val pairs = positionPair.replace(roads) { it.groupValues[1] + "****" }
        val coordinates = coordinate.replace(pairs) { it.groupValues[1] + "****" }
        val localNumbers = phone.replace(coordinates) { it.groupValues[1] + "****" }
        return internationalPhone.replace(localNumbers, "****")
    }

    fun mask(text: String): String = maskPrivatePositionAndPhone(text).replace(mac, "[address]")
        .replace(secret) { "${it.groupValues[1]}${it.groupValues[2]}[hidden]" }
}

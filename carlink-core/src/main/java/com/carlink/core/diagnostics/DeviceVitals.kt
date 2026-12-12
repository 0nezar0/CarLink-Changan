package com.carlink.core.diagnostics

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import java.io.File

/**
 * The head unit's vitals while a projection is connected: CPU speed (and the ceiling the kernel
 * holds it under), temperatures, how busy the CPU is and how much of that is CarLink's own
 * process (DiPlay's CarPlay decoder runs in it), and free memory. One [EventLog] line every
 * [INTERVAL_MILLIS], numbers only.
 *
 * Why: on a CS75 (2026-12-09) the CarPlay picture slowed about 4 minutes into a session: HEVC
 * decoding went from ~45 ms to ~180 ms a frame with the phone still sending 30 fps. Heat
 * slowing the CPU, memory running low or another process taking the CPU all look the same in the
 * engine's log; these lines tell them apart.
 *
 * Reads a few small sysfs/procfs files on its own background-priority thread; files the
 * firmware hides are left out of the line. Never throws.
 */
object DeviceVitals {
    const val INTERVAL_MILLIS = 30_000L
    private const val MAX_ZONES = 6

    data class Zone(val name: String, val celsius: Double)

    /** One reading; null where the device would not say. Jiffies are cumulative, for [busyPercent]. */
    data class Reading(
        val cpuMhz: Int? = null,
        val cpuCeilingMhz: Int? = null,
        val cpuTopMhz: Int? = null,
        val zones: List<Zone> = emptyList(),
        val memFreeMb: Int? = null,
        val totalJiffies: Long? = null,
        val idleJiffies: Long? = null,
        val ownJiffies: Long? = null,
    )

    /** Reads everything under [root] ("/" on a device; a fake tree in tests). */
    fun read(root: File = File("/")): Reading {
        val cpus = File(root, "sys/devices/system/cpu").listFiles { f -> f.name.matches(Regex("cpu\\d+")) }
            ?.sortedBy { it.name.removePrefix("cpu").toInt() }.orEmpty()
        fun freqs(name: String) = cpus.mapNotNull { File(it, "cpufreq/$name").longOrNull() }
        val cur = freqs("scaling_cur_freq")
        val ceiling = freqs("scaling_max_freq")
        val top = freqs("cpuinfo_max_freq")
        val zones = File(root, "sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }
            ?.sortedBy { it.name.removePrefix("thermal_zone").toIntOrNull() ?: Int.MAX_VALUE }.orEmpty()
            .mapNotNull { dir ->
                val raw = File(dir, "temp").longOrNull() ?: return@mapNotNull null
                val celsius = celsius(raw) ?: return@mapNotNull null
                Zone(File(dir, "type").textOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: dir.name, celsius)
            }.take(MAX_ZONES)
        val (total, idle) = cpuJiffies(File(root, "proc/stat").textOrNull())
        return Reading(
            cpuMhz = cur.maxOrNull()?.let { (it / 1000).toInt() },
            cpuCeilingMhz = ceiling.maxOrNull()?.let { (it / 1000).toInt() },
            cpuTopMhz = top.maxOrNull()?.let { (it / 1000).toInt() },
            zones = zones,
            memFreeMb = memFreeMb(File(root, "proc/meminfo").textOrNull()),
            totalJiffies = total,
            idleJiffies = idle,
            ownJiffies = ownJiffies(File(root, "proc/self/stat").textOrNull()),
        )
    }

    /** sysfs gives millidegrees on most kernels, whole degrees on some; nonsense is dropped. */
    fun celsius(raw: Long): Double? {
        val c = if (raw >= 1000 || raw <= -1000) raw / 1000.0 else raw.toDouble()
        return c.takeIf { it > -40 && it < 200 }
    }

    /** MemAvailable, or MemFree + Cached on kernels older than 3.14. */
    fun memFreeMb(meminfo: String?): Int? {
        if (meminfo == null) return null
        val kb = meminfo.lineSequence().mapNotNull { line ->
            val parts = line.split(Regex("\\s+"))
            if (parts.size >= 2) parts[0].removeSuffix(":") to parts[1].toLongOrNull() else null
        }.filter { it.second != null }.associate { it.first to it.second!! }
        val available = kb["MemAvailable"] ?: (kb["MemFree"] ?: return null) + (kb["Cached"] ?: 0)
        return (available / 1024).toInt()
    }

    /** The "cpu" line of /proc/stat: all jiffies, and idle + iowait. */
    fun cpuJiffies(stat: String?): Pair<Long?, Long?> {
        val line = stat?.lineSequence()?.firstOrNull { it.startsWith("cpu ") } ?: return null to null
        val values = line.removePrefix("cpu").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (values.size < 4) return null to null
        // user nice system idle iowait irq softirq steal (guest time is already in user).
        val counted = values.take(8)
        return counted.sum() to (counted[3] + (counted.getOrNull(4) ?: 0))
    }

    /** utime + stime of /proc/self/stat (fields 14 and 15; the name in parentheses may hold spaces). */
    fun ownJiffies(stat: String?): Long? {
        val rest = stat?.substringAfterLast(')', "")?.trim()?.split(Regex("\\s+")) ?: return null
        // rest[0] is field 3 (state), so field n is rest[n - 3].
        val utime = rest.getOrNull(11)?.toLongOrNull() ?: return null
        val stime = rest.getOrNull(12)?.toLongOrNull() ?: return null
        return utime + stime
    }

    /** Whole-CPU busy share and CarLink's share between two readings, in percent of all cores. */
    fun busyPercent(before: Reading, after: Reading): Pair<Int?, Int?> {
        val total = delta(before.totalJiffies, after.totalJiffies)?.takeIf { it > 0 } ?: return null to null
        val idle = delta(before.idleJiffies, after.idleJiffies)
        val own = delta(before.ownJiffies, after.ownJiffies)
        fun pct(part: Long) = ((part * 100 + total / 2) / total).toInt().coerceIn(0, 100)
        return idle?.let { pct(total - it) } to own?.let { pct(it) }
    }

    private fun delta(a: Long?, b: Long?): Long? = if (a != null && b != null && b >= a) b - a else null

    /** "CPU 1104 MHz (ceiling 1104 of 1104), busy 62%, CarLink 41%; temps cpu 58°C, gpu 55°C; 612 MB free". */
    fun describe(now: Reading, before: Reading?): String {
        val parts = mutableListOf<String>()
        now.cpuMhz?.let { mhz ->
            val ceiling = now.cpuCeilingMhz?.let { c -> " (ceiling $c" + (now.cpuTopMhz?.let { " of $it" } ?: "") + ")" } ?: ""
            parts += "CPU $mhz MHz$ceiling"
        }
        if (before != null) {
            val (busy, own) = busyPercent(before, now)
            busy?.let { parts += "busy $it%" }
            own?.let { parts += "CarLink $it%" }
        }
        val head = parts.joinToString(", ")
        val temps = now.zones.takeIf { it.isNotEmpty() }
            ?.joinToString(", ", prefix = "temps ") { "${it.name} ${"%.0f".format(java.util.Locale.ROOT, it.celsius)}°C" }
        val memory = now.memFreeMb?.let { "$it MB free" }
        return listOfNotNull(head.takeIf { it.isNotEmpty() }, temps, memory).joinToString("; ").ifEmpty { "nothing readable" }
    }

    // ---- Sampling while a projection is connected ------------------------------------------

    private val lock = Any()
    private var thread: HandlerThread? = null // guarded by lock
    private var handler: Handler? = null // guarded by lock
    private var label = ""
    private var previous: Reading? = null
    private var startedAt = 0L

    private val sample = object : Runnable {
        override fun run() {
            runCatching {
                val now = read()
                val minutes = (SystemClock.elapsedRealtime() - startedAt) / 60_000.0
                EventLog.add("Vitals", "$label +${"%.1f".format(java.util.Locale.ROOT, minutes)} min: ${describe(now, previous)}")
                previous = now
            }
            // Only on the thread it ran on: after a quick stop and start, a run that was under way on the
            // old thread must not add a second loop to the new one (two lines each time, wrong busy %).
            synchronized(lock) { handler?.takeIf { it.looper == android.os.Looper.myLooper() }?.postDelayed(this, INTERVAL_MILLIS) }
        }
    }

    /** A projection ([what], e.g. "CARPLAY") is connected: a line now, then every [INTERVAL_MILLIS]. */
    fun start(what: String) {
        runCatching {
            synchronized(lock) {
                stopLocked()
                val t = HandlerThread("carlink-vitals", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
                thread = t
                label = what
                previous = null
                startedAt = SystemClock.elapsedRealtime()
                handler = Handler(t.looper).also { it.post(sample) }
            }
        }
    }

    /** The projection left Connected. */
    fun stop() {
        runCatching { synchronized(lock) { stopLocked() } }
    }

    private fun stopLocked() {
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        handler = null
        thread = null
    }

    private fun File.textOrNull(): String? = runCatching { if (canRead()) readText() else null }.getOrNull()
    private fun File.longOrNull(): Long? = textOrNull()?.trim()?.toLongOrNull()
}

package com.carlink.legacy.diagnostics

import android.content.Context
import android.os.SystemClock
import java.util.Locale

/** One phone's record as Diagnostics shows it. */
data class PhoneRecord(
    val androidAuto: Boolean,
    val name: String?,
    val attempts: Int,
    val successes: Int,
    /** The middle time from the start of an attempt to its session. */
    val usualMillis: Long?,
    /** [PhoneHistory.USB] or a `LegacyWirelessPath` name. */
    val bestPath: String?,
    /** Newest first. */
    val problems: List<Problem>,
) {
    data class Problem(val atMillis: Long, val path: String, val kind: Kind)

    enum class Kind { NO_ANSWER, WIFI_SETUP, UNREACHED, USB, BLOCKED, DROPPED, OTHER }
}

/**
 * How often each phone connects, how fast and what went wrong: modern CarLink's `ConnectionProfiles`
 * without the parts that steer its own session layer. An attempt nobody asked for (at app start, or the
 * engine trying again after the phone left) counts only when it connects: the phone may not be there.
 */
object PhoneHistory {
    const val USB = "USB"
    private const val MAX_OUTCOMES = 20
    private const val MAX_PROBLEMS = 5
    private const val MAX_PHONES = 8
    /** A session that comes back this soon was interrupted; one that does not was the phone leaving. */
    private const val DROP_WINDOW_MILLIS = 3 * 60_000L
    /** An attempt given up later than this had no answer; before it the driver just changed their mind. */
    private const val PATIENCE_MILLIS = 60_000L
    private const val PREFS = "carlink_phone_history"

    private class Outcome(val path: String, val millis: Long?)

    private class Phone(val key: String) {
        var name: String? = null
        var lastUsed = 0L
        val outcomes = ArrayList<Outcome>()
        val problems = ArrayList<PhoneRecord.Problem>()
    }

    private class Attempt(val androidAuto: Boolean, val key: String, val name: String?, val path: String, val counted: Boolean, val since: Long) {
        var connected = false
    }

    private val phones = LinkedHashMap<String, Phone>()
    private var app: Context? = null
    private var current: Attempt? = null
    private var dropped: Pair<Attempt, Long>? = null
    internal var elapsed: () -> Long = { SystemClock.elapsedRealtime() }
    internal var wall: () -> Long = { System.currentTimeMillis() }

    /** An attempt begins. [id] is the phone's address, or null when the cable or the receiver does not say which phone it is. */
    @Synchronized fun begin(context: Context, androidAuto: Boolean, id: String?, name: String?, path: String, byDriver: Boolean) {
        load(context)
        leave()
        current = Attempt(androidAuto, (if (androidAuto) "AA:" else "CP:") + (id ?: "phone").uppercase(Locale.ROOT), name, path, byDriver, elapsed())
    }

    /** The driver ended the attempt or the session, or starts another. */
    @Synchronized fun leave() {
        val a = current ?: return
        if (!a.connected && a.counted && elapsed() - a.since >= PATIENCE_MILLIS) fail(a, PhoneRecord.Kind.NO_ANSWER)
        current = null
    }

    @Synchronized fun connected() {
        val a = current ?: return
        if (a.connected) return
        a.connected = true
        val now = elapsed()
        dropped?.let { (old, at) ->
            if (old.key == a.key && now - at <= DROP_WINDOW_MILLIS) problem(old, PhoneRecord.Kind.DROPPED, wall() - (now - at))
        }
        dropped = null
        // A receiver that waited for the phone, or an engine trying again, says nothing about the speed.
        phone(a).outcomes.add(Outcome(a.path, (now - a.since).takeIf { a.counted }))
        save()
    }

    /** The link failed or ended by itself; the engines go on trying, which is the next attempt. */
    @Synchronized fun lost(kind: PhoneRecord.Kind) {
        val a = current ?: return
        if (a.connected) dropped = a to elapsed()
        else if (a.counted) fail(a, kind)
        current = Attempt(a.androidAuto, a.key, a.name, a.path, false, elapsed())
    }

    /** A running session broke off. Before one ran, the receiver passes through "disconnected" on its way. */
    @Synchronized fun dropped() { if (current?.connected == true) lost(PhoneRecord.Kind.DROPPED) }

    /** The CarPlay engine's own words for a lost link, before it tries again. */
    @JvmStatic fun carPlayLost(reason: String, startupFailure: String?) {
        val a = synchronized(this) { current } ?: return
        if (a.androidAuto) return
        // While connected the engine also restarts by itself, for a dashboard screen that appeared.
        if (a.connected && !reason.startsWith("CarPlay transport error")) return
        lost(when {
            startupFailure == "FIRST_TCP_TIMEOUT" -> PhoneRecord.Kind.UNREACHED
            startupFailure != null -> PhoneRecord.Kind.WIFI_SETUP
            a.path == USB -> PhoneRecord.Kind.USB
            else -> PhoneRecord.Kind.OTHER
        })
    }

    /** Most recently used first. */
    @Synchronized fun records(context: Context): List<PhoneRecord> {
        load(context)
        return phones.values.sortedByDescending { it.lastUsed }.map { p ->
            val good = p.outcomes.filter { it.millis != FAILED }
            val times = good.mapNotNull { it.millis }.sorted()
            val best = p.outcomes.groupBy { it.path }.filterValues { list -> list.any { it.millis != FAILED } }
                .maxByOrNull { (_, list) -> (list.count { it.millis != FAILED } + 1.0) / (list.size + 2.0) }?.key
            PhoneRecord(p.key.startsWith("AA:"), p.name, p.outcomes.size, good.size, times.getOrNull(times.size / 2), best, p.problems.asReversed().toList())
        }
    }

    private fun fail(a: Attempt, kind: PhoneRecord.Kind) {
        phone(a).outcomes.add(Outcome(a.path, FAILED))
        problem(a, kind, wall())
    }

    private fun problem(a: Attempt, kind: PhoneRecord.Kind, at: Long) {
        phone(a).problems.add(PhoneRecord.Problem(at, a.path, kind))
        save()
    }

    private fun phone(a: Attempt): Phone = phones.getOrPut(a.key) { Phone(a.key) }.also {
        it.lastUsed = wall()
        if (!a.name.isNullOrBlank()) it.name = a.name
    }

    // ---------------------------------------------------------------- storage

    private fun load(context: Context) {
        if (app != null) return
        app = context.applicationContext
        phones.clear()
        var phone: Phone? = null
        for (line in prefs()?.getString("phones", null).orEmpty().lines()) runCatching {
            val f = line.split('\t')
            when (f[0]) {
                "P" -> phone = Phone(f[1]).also { it.lastUsed = f[2].toLong(); it.name = f[3].ifEmpty { null }; phones[it.key] = it }
                "O" -> phone?.outcomes?.add(Outcome(f[1], f[2].toLongOrNull()))
                "R" -> phone?.problems?.add(PhoneRecord.Problem(f[1].toLong(), f[2], PhoneRecord.Kind.valueOf(f[3])))
            }
        }
    }

    private fun save() {
        while (phones.size > MAX_PHONES) phones.values.minByOrNull { it.lastUsed }?.let { phones.remove(it.key) }
        val text = StringBuilder()
        for (p in phones.values) {
            while (p.outcomes.size > MAX_OUTCOMES) p.outcomes.removeAt(0)
            while (p.problems.size > MAX_PROBLEMS) p.problems.removeAt(0)
            text.append("P\t${p.key}\t${p.lastUsed}\t${p.name.orEmpty().replace(Regex("\\s+"), " ")}\n")
            p.outcomes.forEach { text.append("O\t${it.path}\t${it.millis ?: ""}\n") }
            p.problems.forEach { text.append("R\t${it.atMillis}\t${it.path}\t${it.kind}\n") }
        }
        prefs()?.edit()?.putString("phones", text.toString())?.apply()
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** For tests: as after a restart of the app. */
    @Synchronized internal fun reset() {
        app = null; current = null; dropped = null; phones.clear()
    }

    private const val FAILED = -1L
}

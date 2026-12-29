package com.carlink.legacy.autokit

import android.util.Log
import java.util.ArrayDeque

/**
 * CarLink's own events: connections and USB box sessions (AutoKit and AI Box).
 * Included in diagnostic exports without raw serials, IPs, or MACs.
 */
object LegacyBoxLog {
    class Entry(val timeMillis: Long, val tag: String, val message: String)

    private const val MAX_LINES = 250
    private val lock = Any()
    private val lines = ArrayDeque<Entry>(MAX_LINES)

    /** Lines ever added, so a reader can tell that there is something new. */
    @Volatile var count = 0L
        private set

    fun add(tag: String, message: String) {
        runCatching { Log.i("CarLink-$tag", message) }
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(Entry(System.currentTimeMillis(), tag, message))
            count++
        }
    }

    /** Oldest first. */
    fun entries(): List<Entry> = synchronized(lock) { lines.toList() }

    fun clear() = synchronized(lock) { lines.clear() }
}

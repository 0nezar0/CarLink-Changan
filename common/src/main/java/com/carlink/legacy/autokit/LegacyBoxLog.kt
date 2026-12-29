package com.carlink.legacy.autokit

import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Compact ring-buffered event log for legacy USB box sessions (AutoKit and AI Box).
 * Included in diagnostic exports without raw serials, IPs, or MACs.
 */
object LegacyBoxLog {
    private const val MAX_LINES = 250
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun add(tag: String, message: String) {
        runCatching { Log.i("CarLink-$tag", message) }
        val stamped = synchronized(lock) {
            val line = "${timeFmt.format(Date())} [$tag] $message"
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(line)
            line
        }
        stamped
    }

    fun snapshot(): List<String> = synchronized(lock) { lines.toList() }

    fun clear() = synchronized(lock) { lines.clear() }
}

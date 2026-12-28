package com.carlink.core.settings

import android.util.AtomicFile
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/** One opt-in epoch. Empty on fresh installs and after switching off. */
data class AdvancedDiagnostics(val activation: String = "", val sinceMillis: Long? = null) {
    val enabled: Boolean get() = activation.isNotEmpty()
    fun header(): String = "advancedDiagnostics=${if (enabled) "on" else "off"} since=${sinceMillis ?: "none"}"
}

/**
 * Unified diagnostics setting shared by the UI, session worker and :aa.
 * The atomic file and short lock avoid stale SharedPreferences between processes.
 * Neither updating nor claiming this setting sends a connection command.
 */
class AdvancedDiagnosticsStore(dir: File) {
    private val snapshot = AtomicFile(File(dir, "advanced-diagnostics"))
    private val lock = File(dir, "advanced-diagnostics.lock")

    enum class Probe { RFCOMM, FCE }

    private data class Persisted(
        val setting: AdvancedDiagnostics = AdvancedDiagnostics(),
        val rfcommClaimed: Boolean = false,
        val fceClaimed: Boolean = false,
    )

    fun load(): AdvancedDiagnostics = locked(AdvancedDiagnostics()) { read().setting }

    fun setEnabled(enabled: Boolean): AdvancedDiagnostics? = locked<AdvancedDiagnostics?>(null) {
        val old = read()
        if (old.setting.enabled == enabled) return@locked old.setting
        val next = if (enabled) AdvancedDiagnostics(UUID.randomUUID().toString(), System.currentTimeMillis())
                   else AdvancedDiagnostics()
        write(Persisted(next))
        next
    }

    /**
     * CarLink 10170 (owner's request): on by default in the trial, so the first car log has the extra
     * checks. Only when the setting was never written: a driver who turned it off keeps it off.
     */
    fun enableIfNeverSet(): AdvancedDiagnostics? = locked<AdvancedDiagnostics?>(null) {
        if (snapshot.baseFile.exists()) return@locked null
        val next = AdvancedDiagnostics(UUID.randomUUID().toString(), System.currentTimeMillis())
        write(Persisted(next))
        next
    }

    /** Claim only the epoch that the attempt started with; off, stale, or spent means no work. */
    fun claim(probe: Probe, activation: String): Boolean {
        if (activation.isEmpty()) return false
        return locked(false) {
            val old = read()
            if (old.setting.activation != activation) return@locked false
            val next = when (probe) {
                Probe.RFCOMM -> if (old.rfcommClaimed) return@locked false else old.copy(rfcommClaimed = true)
                Probe.FCE -> if (old.fceClaimed) return@locked false else old.copy(fceClaimed = true)
            }
            write(next)
            true
        }
    }

    private fun read(): Persisted {
        val fields = try {
            snapshot.readFully().toString(Charsets.UTF_8).split(' ')
        } catch (_: java.io.FileNotFoundException) { return Persisted() }
        if (fields.size != 4) return Persisted()
        val since = fields[1].toLongOrNull()?.takeIf { it > 0 } ?: return Persisted()
        return Persisted(AdvancedDiagnostics(fields[0], since), fields[2] == "1", fields[3] == "1")
    }

    private fun write(value: Persisted) {
        val s = value.setting
        val out = snapshot.startWrite()
        try {
            out.write("${s.activation} ${s.sinceMillis ?: 0} ${if (value.rfcommClaimed) 1 else 0} ${if (value.fceClaimed) 1 else 0}"
                .toByteArray(Charsets.UTF_8))
            snapshot.finishWrite(out)
        } catch (e: Exception) {
            snapshot.failWrite(out)
            throw e
        }
    }

    private fun <T> locked(fallback: T, operation: () -> T): T = synchronized(processLock) {
        runCatching {
            RandomAccessFile(lock, "rw").use { file ->
                file.channel.lock().use { operation() }
            }
        }.getOrDefault(fallback)
    }

    private companion object { val processLock = Any() }
}

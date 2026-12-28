package com.carlink.core.connection

import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/** Where the session recorded in [OwnerRecord] is. */
enum class OwnerPhase {
    IDLE, STARTING, CONNECTING, CONNECTED, STOPPING;

    /** Starting, connecting or connected: an automatic start is ignored then. */
    val running: Boolean get() = this == STARTING || this == CONNECTING || this == CONNECTED
}

/**
 * The one session of this install, shared by every CarLink process (same uid) through a small file
 * under a kernel lock ([FileOwnerStore]). A CS75 log (2026-12-16) showed a second main process after
 * a quick boot starting its own session (#s1) while the first one's Android Auto (#s2) was connected
 * on the car hotspot; each process only knew its own state.
 *
 * - [seq] hands out the session numbers (#sN), so a number never repeats across processes.
 * - [token], [ownerPid], [phase], [beat]: the process that owns the current session and its last sign of life.
 * - [enginePid], [linkPath], [linkBeat]: the Android Auto engine (":aa") that holds a live link, written by that engine.
 * - [pausedAt]: when the driver paused automatic starts (wall clock; 0 when not paused); null until
 *   written once (the stored preference counts then). A pause ends by itself after [SessionOwners.PAUSE_MILLIS].
 * - [source]: the car source the owner asked for, so a process that adopts the session does not ask again.
 *
 * [phone] is the phone's address, for a process that adopts the session; it stays in this private
 * file and is never logged.
 */
data class OwnerRecord(
    val seq: Int = 0,
    val session: Int = 0,
    val token: String = "",
    val ownerPid: Int = 0,
    val engine: String = "",
    val transport: String = "",
    val path: String = "",
    val phone: String = "",
    val phase: OwnerPhase = OwnerPhase.IDLE,
    val beat: Long = 0,
    val enginePid: Int = 0,
    val linkPath: String = "",
    val linkBeat: Long = 0,
    val pausedAt: Long? = null,
    val source: String = "",
    val lastReleasedPid: Int = 0,
    /** The boot (Settings.Global.BOOT_COUNT, -1 when unreadable) the driver's pause was made in; null when not stamped. */
    val pausedBoot: Int? = null,
    /** The time since boot (elapsedRealtime) when the driver's pause was made; used when the boot count cannot be read. */
    val pausedElapsed: Long? = null,
    /** The boot (/proc/sys/kernel/random/boot_id) the record was last written in; empty in a record from before this field. */
    val bootId: String = "",
) {
    fun encode(): String = buildList {
        add("seq=$seq"); add("session=$session"); add("token=$token"); add("ownerPid=$ownerPid")
        add("engine=$engine"); add("transport=$transport"); add("path=$path"); add("phone=$phone")
        add("phase=${phase.name}"); add("beat=$beat"); add("enginePid=$enginePid"); add("linkPath=$linkPath")
        add("linkBeat=$linkBeat"); pausedAt?.let { add("pausedAt=$it") }; add("source=$source")
        if (lastReleasedPid != 0) add("lastReleasedPid=$lastReleasedPid")
        pausedBoot?.let { add("pausedBoot=$it") }; pausedElapsed?.let { add("pausedElapsed=$it") }
        if (bootId.isNotEmpty()) add("bootId=$bootId")
    }.joinToString("\n", postfix = "\n")

    /** Where the session is, for the log: "connected on CAR_HOTSPOT". */
    fun describe(): String = "${phase.name.lowercase()} on ${path.ifEmpty { linkPath.ifEmpty { "an unknown path" } }}"

    companion object {
        /** Lenient: a missing, unreadable or half-written file reads as an empty record (never a crash). */
        fun decode(text: String): OwnerRecord {
            val v = text.lineSequence().mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
            }.toMap()
            fun int(key: String) = v[key]?.toIntOrNull() ?: 0
            fun long(key: String) = v[key]?.toLongOrNull() ?: 0L
            fun str(key: String) = v[key].orEmpty()
            return OwnerRecord(
                seq = int("seq"), session = int("session"), token = str("token"), ownerPid = int("ownerPid"),
                engine = str("engine"), transport = str("transport"), path = str("path"), phone = str("phone"),
                phase = runCatching { OwnerPhase.valueOf(v["phase"].orEmpty()) }.getOrDefault(OwnerPhase.IDLE),
                beat = long("beat"), enginePid = int("enginePid"), linkPath = str("linkPath"), linkBeat = long("linkBeat"),
                pausedAt = v["pausedAt"]?.toLongOrNull(), source = str("source"),
                lastReleasedPid = int("lastReleasedPid"),
                pausedBoot = v["pausedBoot"]?.toIntOrNull(), pausedElapsed = v["pausedElapsed"]?.toLongOrNull(),
                bootId = str("bootId"),
            )
        }
    }
}

/** Reads, decides and writes [OwnerRecord] as one step that no other thread or process can split. */
interface OwnerStore {
    /** [block] gets the record and returns the record to keep (the same one: nothing written) and a result. */
    fun <T> update(block: (OwnerRecord) -> Pair<OwnerRecord, T>): T
}

/**
 * The record in [file] under FileChannel.lock: the kernel's lock holds across every process of
 * this uid, two processes with the same name included. Threads of one process wait on [LOCK] first
 * (a JVM holds one lock per file).
 */
class FileOwnerStore(private val file: File) : OwnerStore {
    override fun <T> update(block: (OwnerRecord) -> Pair<OwnerRecord, T>): T = synchronized(LOCK) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { raf ->
            val lock = raf.channel.lock()
            try {
                val bytes = ByteArray(raf.length().toInt().coerceIn(0, MAX_BYTES))
                raf.seek(0)
                raf.readFully(bytes)
                val old = OwnerRecord.decode(String(bytes, Charsets.UTF_8))
                val (new, result) = block(old)
                if (new != old) {
                    val out = new.encode().toByteArray(Charsets.UTF_8)
                    raf.seek(0)
                    raf.write(out)
                    raf.setLength(out.size.toLong())
                    raf.channel.force(false)
                }
                result
            } finally {
                lock.release()
            }
        }
    }

    private companion object {
        val LOCK = Any()
        const val MAX_BYTES = 4096
    }
}

/** In memory, for tests: two [SessionOwners] on one store behave like two processes. */
class MemoryOwnerStore(@Volatile var record: OwnerRecord = OwnerRecord()) : OwnerStore {
    override fun <T> update(block: (OwnerRecord) -> Pair<OwnerRecord, T>): T = synchronized(this) {
        val (new, result) = block(record)
        record = new
        result
    }
}

/**
 * One process's view of [OwnerRecord]: who may start a session, and the session's phase for the
 * others. [pid] is this process, [clock] is the time since boot (the same in every process),
 * [pidAlive] says whether a process still exists, and [changed] tells the other processes that
 * the owner or the phase changed (a content observer, no broadcast).
 */
class SessionOwners(
    private val store: OwnerStore,
    val pid: Int,
    private val clock: () -> Long,
    private val pidAlive: (Int) -> Boolean,
    private val changed: () -> Unit = {},
    /** Wall-clock time for the driver's pause, which ends after [PAUSE_MILLIS] like the stored preference. */
    private val wallClock: () -> Long = System::currentTimeMillis,
    /** Settings.Global.BOOT_COUNT now, -1 when unreadable: the driver's pause ends with a new boot. */
    private val bootCount: () -> Int = { -1 },
    /** Writes the one "driver pause cleared: new boot" line. */
    private val log: (String) -> Unit = {},
    /**
     * This boot's id, the same in every process and different after every kernel boot; empty when it
     * cannot be read (then a record from an earlier boot is treated as today).
     */
    private val bootId: () -> String = { "" },
) {
    /** This boot's id, read once per process. */
    private val currentBoot: String by lazy { runCatching(bootId).getOrDefault("") }

    /**
     * Every locked read-decide-write goes through here. A record written in an earlier boot (or before
     * the boot id existed: installing kills every process) still names its engine and owner pids and
     * their beats, counted from that boot. Once the new boot's elapsedRealtime passes the old beat,
     * that old link or owner looks alive for [STALE_MILLIS], and its pid may have been reused
     * (CS75 log 2026-12-17, build 10139: 22 refusals "live link on HEADUNIT_SERVER held by engine
     * pid=3898", an engine of the previous boot). Such a record loses its session state here; the
     * session counter, the session number and the driver's pause stay (the pause follows its own
     * new-boot rule).
     */
    private fun <T> update(block: (OwnerRecord) -> Pair<OwnerRecord, T>): T {
        var cleared: String? = null
        val current = currentBoot
        val result = store.update { raw ->
            val r = if (current.isNotEmpty() && raw.bootId != current) {
                if (raw.ownerPid > 0 || raw.enginePid > 0 || raw.token.isNotEmpty() || raw.phase != OwnerPhase.IDLE) {
                    cleared = "owner record from an earlier boot cleared (was: " + raw.describe() +
                        ", engine pid=" + raw.enginePid + ", owner pid=" + raw.ownerPid + ", #s" + raw.session + ")"
                }
                raw.copy(bootId = current, token = "", ownerPid = 0, phase = OwnerPhase.IDLE, beat = 0,
                    enginePid = 0, linkPath = "", linkBeat = 0, source = "", lastReleasedPid = 0)
            } else raw
            val (next, t) = block(r)
            (if (current.isNotEmpty() && next.bootId != current) next.copy(bootId = current) else next) to t
        }
        cleared?.let(log)
        return result
    }

    /** What an automatic start may do. */
    sealed interface Claim {
        /** Go ahead as session [session] with [token]; the record says "starting". */
        data class Started(val session: Int, val token: String) : Claim
        /** A session is starting, connecting or connected (here or in another process): nothing starts. */
        data class Ignored(val record: OwnerRecord) : Claim
        /** The session is stopping: start once it has stopped. */
        data class Deferred(val record: OwnerRecord) : Claim
        /** The driver paused automatic starts. */
        data object Paused : Claim
    }

    fun read(): OwnerRecord = update { it to it }

    /** The owner or the engine is alive and gave a sign of life within [STALE_MILLIS]. */
    fun live(r: OwnerRecord, now: Long = clock()): Boolean =
        linkLive(r, now) || (r.phase != OwnerPhase.IDLE && r.ownerPid > 0 && fresh(r.beat, now) && pidAlive(r.ownerPid))

    /** The owning main process exists and gave a sign of life within [STALE_MILLIS]. */
    fun ownerLive(r: OwnerRecord, now: Long = clock()): Boolean =
        r.ownerPid > 0 && r.token.isNotEmpty() && fresh(r.beat, now) && pidAlive(r.ownerPid)

    /** An Android Auto engine holds a live link (its process exists and it gave a sign of life recently). */
    fun linkLive(r: OwnerRecord, now: Long = clock()): Boolean =
        r.enginePid > 0 && fresh(r.linkBeat, now) && pidAlive(r.enginePid)

    /** The live session, or null. */
    fun liveSession(): OwnerRecord? = read().takeIf { r -> (r.phase.running || linkLive(r)) && live(r) }

    /** An engine holds a live link on [path] now (the car hotspot is then on, whatever a reading says). */
    fun liveLinkOn(path: String): Boolean = read().let { r -> linkLive(r) && r.linkPath == path }

    /**
     * An automatic start (boot, Home, Bluetooth, ACC): read, decide and write "starting" in one
     * locked step, so three requests a second apart start one session. A record left by this very
     * process ([pid]) with no live link is its own session, already stopped: callers only ask while
     * they run nothing.
     */
    fun claimAutomatic(engine: String, transport: String, phone: String?, resumeSession: Int? = null): Claim {
        var cleared: String? = null
        val claim = update { r ->
        val (kept, line) = endPauseOfEarlierBoot(r)
        cleared = line
        val r = kept
        val now = clock()
        val mine = r.ownerPid == pid && !linkLive(r, now)
        when {
            paused(r) == true -> r to Claim.Paused
            !mine && (r.phase.running || linkLive(r, now)) && live(r, now) -> r to Claim.Ignored(r)
            !mine && r.phase == OwnerPhase.STOPPING && live(r, now) -> r to Claim.Deferred(r)
            else -> started(r, now, engine, transport, phone, resumeSession)
        }
        }
        cleared?.let(log)
        if (claim is Claim.Started) changed()
        return claim
    }

    /**
     * The driver asked (or plugged in a phone): always goes through and replaces whatever owned the
     * session. The pause is the caller's business (a USB start does not clear it).
     */
    fun claimUser(engine: String, transport: String, phone: String?, resumeSession: Int? = null): Claim.Started =
        update { r -> started(r, clock(), engine, transport, phone, resumeSession) }.also { changed() }

    private fun started(
        r: OwnerRecord, now: Long, engine: String, transport: String, phone: String?, resumeSession: Int?,
    ): Pair<OwnerRecord, Claim.Started> {
        // Only the exact, most recently released claim from this process can retain its number.
        val resume = resumeSession != null && resumeSession > 0 && resumeSession == r.session &&
            r.phase == OwnerPhase.IDLE && r.token.isEmpty() && r.lastReleasedPid == pid && !linkLive(r, now)
        val n = if (resume) r.session else r.seq + 1
        val token = UUID.randomUUID().toString()
        return r.copy(seq = maxOf(r.seq, n), session = n, token = token, ownerPid = pid, engine = engine, transport = transport,
            path = "", phone = phone.orEmpty(), phase = OwnerPhase.STARTING, beat = now, source = "",
            lastReleasedPid = 0) to Claim.Started(n, token)
    }

    /**
     * The owner's session moved on: [phase] on [path]. Only while [token] still owns the record; IDLE
     * gives the session up. Returns false when another process owns the session now.
     */
    fun publish(token: String, phase: OwnerPhase, path: String?): Boolean {
        var notify = false
        val owned = update { r ->
            if (r.token != token || token.isEmpty()) return@update r to false
            val now = clock()
            val next = if (phase == OwnerPhase.IDLE) {
                r.copy(token = "", ownerPid = 0, phase = OwnerPhase.IDLE, beat = now, source = "", lastReleasedPid = r.ownerPid)
            } else {
                r.copy(phase = phase, path = path ?: r.path, beat = now, ownerPid = pid)
            }
            notify = next.phase != r.phase || next.path != r.path || next.token != r.token
            next to true
        }
        if (notify) changed()
        return owned
    }

    /** The owner is alive (every minute while a session runs). */
    fun beat(token: String): Boolean = update { r ->
        if (r.token != token || token.isEmpty()) r to false else r.copy(beat = clock()) to true
    }

    /**
     * This process takes over the live session (its owner process is gone, or none was recorded):
     * the same #sN, a new token, this [pid]. Null when nothing runs.
     */
    fun adopt(engine: String): OwnerRecord? = update { r ->
        val now = clock()
        if (!linkLive(r, now) && !(r.phase.running && live(r, now))) return@update r to null
        val n = if (r.session > 0) r.session else r.seq + 1
        val next = r.copy(seq = maxOf(r.seq, n), session = n, token = UUID.randomUUID().toString(), ownerPid = pid,
            engine = r.engine.ifEmpty { engine }, path = r.path.ifEmpty { r.linkPath }, phase = OwnerPhase.CONNECTED, beat = now, lastReleasedPid = 0)
        next to next
    }?.also { changed() }

    /** The car source the owner asked for ([token]'s session). */
    fun setSource(token: String, source: String?) {
        update { r -> if (r.token != token || token.isEmpty()) r to Unit else r.copy(source = source.orEmpty()) to Unit }
    }

    /**
     * The driver's pause as recorded (ended after [PAUSE_MILLIS], or with a new boot), or null when
     * never written here. A pause from an earlier boot is cleared here, once, with its log line.
     */
    fun paused(): Boolean? {
        var cleared: String? = null
        val result = update { r ->
            val (kept, line) = endPauseOfEarlierBoot(r)
            cleared = line
            kept to paused(kept)
        }
        cleared?.let(log)
        return result
    }

    /** [r] with a pause made in an earlier boot ended (pausedAt 0), and the line to log; else [r] unchanged. */
    private fun endPauseOfEarlierBoot(r: OwnerRecord): Pair<OwnerRecord, String?> {
        if (paused(r) != true) return r to null
        val boot = bootCount()
        if (!DriverPauseBoot.newBoot(r.pausedBoot, r.pausedElapsed, boot, clock())) return r to null
        return r.copy(pausedAt = 0L, pausedBoot = null, pausedElapsed = null) to DriverPauseBoot.clearedLine(r.pausedBoot, boot)
    }

    private fun paused(r: OwnerRecord): Boolean? = r.pausedAt?.let { at -> at > 0 && wallClock() - at in 0 until PAUSE_MILLIS }

    /** The driver paused automatic starts (true) or connected again (false); seen by every process at once. */
    fun setPaused(value: Boolean) {
        update { r ->
            if (value) r.copy(pausedAt = wallClock(), pausedBoot = bootCount(), pausedElapsed = clock()) to Unit
            else r.copy(pausedAt = 0L, pausedBoot = null, pausedElapsed = null) to Unit
        }
    }

    // --- The Android Auto engine (":aa") ---------------------------------------------------------

    /**
     * The engine in process [enginePid] has a live link ([up]) or lost it. A link nobody owns (its
     * main process gone) still counts as a connected session, so no automatic start takes the radio.
     */
    fun engineLink(enginePid: Int, up: Boolean) {
        var notify = false
        update { r ->
            val now = clock()
            val next = if (up) {
                val base = r.copy(enginePid = enginePid, linkPath = r.path.ifEmpty { r.linkPath }, linkBeat = now)
                if (r.phase == OwnerPhase.IDLE) base.copy(phase = OwnerPhase.CONNECTED, beat = now) else base
            } else if (r.enginePid != enginePid) {
                r
            } else {
                r.copy(enginePid = 0, linkPath = "", linkBeat = 0, phase = if (r.token.isEmpty()) OwnerPhase.IDLE else r.phase)
            }
            notify = next.enginePid != r.enginePid || next.phase != r.phase
            next to Unit
        }
        if (notify) changed()
    }

    /** The engine's link is alive (each keepalive summary). */
    fun engineBeat(enginePid: Int) {
        update { r -> if (r.enginePid != enginePid) r to Unit else r.copy(linkBeat = clock()) to Unit }
    }

    /**
     * The engine's own check before a wireless start or a Wi-Fi re-init: the reason it refuses when
     * another live engine holds the link, or when the session is connected and [token] is not its
     * owner's (a process that lost the session). The session's own token always passes, so its
     * retries, next path and fallbacks work; a dead or stale owner never blocks. Null: go ahead.
     */
    fun refusal(enginePid: Int, token: String?): String? {
        val r = read()
        val now = clock()
        return when {
            linkLive(r, now) && r.enginePid != enginePid ->
                "live link on ${r.linkPath.ifEmpty { "an unknown path" }} held by engine pid=${r.enginePid} #s${r.session}"
            token != null && r.token.isNotEmpty() && token != r.token && r.phase == OwnerPhase.CONNECTED && live(r, now) ->
                "live link on ${r.path.ifEmpty { "an unknown path" }} owned by pid=${r.ownerPid} #s${r.session}"
            else -> null
        }
    }

    private fun fresh(beat: Long, now: Long) = beat in 1..now && now - beat <= STALE_MILLIS

    companion object {
        /** A session gives a sign of life every minute; two and a half missed minutes mean its owner is gone. */
        const val STALE_MILLIS = 150_000L
        const val BEAT_MILLIS = 60_000L
        /** As CarLinkPreferences.PAUSE_MILLIS: a driver's pause ends by itself after ten minutes. */
        const val PAUSE_MILLIS = 10 * 60_000L
        /** Under the app's files directory. */
        const val FILE = "locks/session-owner"
    }
}

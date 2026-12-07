package com.carlink.core.detect

import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.carlink.core.diagnostics.EventLog

enum class ProfileSupport { SUPPORTED, UNSUPPORTED, UNKNOWN }

/** [reason] is a short fixed token for the log. */
data class ProfileVerdict(val support: ProfileSupport, val reason: String)

/** The reason of a profile whose proxy connected in this session. */
internal const val REASON_CONNECTED = "proxy-connected"

/**
 * Whether this Android exposes a standard Bluetooth profile service, so CarLink does not ask for
 * a proxy that can only fail ("Could not bind to Bluetooth A2DP Service").
 *
 * Up to API 33 a profile proxy binds, in our own process, the one enabled system service answering
 * `android.bluetooth.IBluetoothXxx` (resolveSystemService), with the same query as below, so "no
 * service" means the bind cannot work. (HEADSET on API 25-28 binds inside system_server, which
 * resolves the same way, and no package filtering exists before API 30.)
 * From API 34 the bind runs inside system_server, which first checks its own supported-profile
 * list, and every profile service is `enabled=true` in the manifest; from API 35 there is no
 * per-profile service. From API 34 this check answers UNKNOWN and blocks nothing.
 *
 * Two sources, kept apart: [computed] comes from [ensure] only (replaced whole each time), and
 * [connected] from proxy callbacks only. A connected profile reads SUPPORTED; when it disconnects
 * the computed verdict takes over again. Only UNSUPPORTED stops a request. Nothing is stored and
 * nothing keys on a device or brand.
 *
 * [generation] keeps a late [ensure] result from being written; [session] (bumped by [onStarted]
 * and [onStopped] only) keeps an old proxy timer from logging.
 */
object BluetoothProfileSupport {
    private const val TAG = "BtProfile"

    /** Last API where a missing service can be trusted (the proxy binds in our own process). */
    internal const val LAST_PRECHECK_SDK = 33

    /** The adapter service itself: if even this does not resolve, the query is blind. */
    private const val CONTROL_ACTION = "android.bluetooth.IBluetooth"

    const val PROXY_TIMEOUT_MS = 5_000L

    // Hidden in the public SDK: A2DP_SINK, AVRCP_CONTROLLER, HEADSET_CLIENT.
    const val A2DP_SINK = 11
    const val AVRCP_CONTROLLER = 12
    const val HEADSET_CLIENT = 16

    private class Entry(val profile: Int, val label: String, val action: String)

    private val ENTRIES = listOf(
        Entry(BluetoothProfile.HEADSET, "headset", "android.bluetooth.IBluetoothHeadset"),
        Entry(BluetoothProfile.A2DP, "a2dp", "android.bluetooth.IBluetoothA2dp"),
        Entry(A2DP_SINK, "a2dp-sink", "android.bluetooth.IBluetoothA2dpSink"),
        Entry(AVRCP_CONTROLLER, "avrcp-ctl", "android.bluetooth.IBluetoothAvrcpController"),
        Entry(HEADSET_CLIENT, "hfp-client", "android.bluetooth.IBluetoothHeadsetClient"),
    )

    /** The verdicts of one evaluation, carrying the raw query numbers for the summary line. */
    private class Computed(
        val sdk: Int,
        val control: Int,
        val counts: Map<Int, Int>,
        verdicts: Map<Int, ProfileVerdict>,
    ) : Map<Int, ProfileVerdict> by verdicts

    private val lock = Any()
    private var computed: Map<Int, ProfileVerdict> = emptyMap() // from ensure only (and the proxy timer)
    private val connected = mutableSetOf<Int>() // from proxy callbacks only
    private var started = false
    private var evaluated = false
    private var failure: String? = null
    private var generation = 0 // guards a late ensure result only
    private var session = 0 // bumped by onStarted/onStopped only; the timer reads it
    private var sdkUsed = 0
    private var controlCount = -1
    private var counts: Map<Int, Int> = emptyMap()
    private val timeouts = HashMap<Int, Runnable>()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    @VisibleForTesting
    @Volatile
    internal var computeForTest: ((Context) -> Map<Int, ProfileVerdict>)? = null

    /**
     * Pure decision from the query counts. [serviceCount] / [controlCount] are the number of
     * enabled system services answering the action, or -1 when the query failed.
     */
    internal fun decide(sdk: Int, controlCount: Int, serviceCount: Int): ProfileVerdict = when {
        sdk > LAST_PRECHECK_SDK -> ProfileVerdict(ProfileSupport.UNKNOWN, "api$sdk-no-precheck")
        controlCount < 0 || serviceCount < 0 -> ProfileVerdict(ProfileSupport.UNKNOWN, "precheck-failed")
        controlCount == 0 -> ProfileVerdict(ProfileSupport.UNKNOWN, "precheck-blind")
        serviceCount == 0 -> ProfileVerdict(ProfileSupport.UNSUPPORTED, "no-service")
        serviceCount == 1 -> ProfileVerdict(ProfileSupport.SUPPORTED, "service-found")
        else -> ProfileVerdict(ProfileSupport.UNKNOWN, "multiple-services")
    }

    /** From PhonesRepository.start(), before getProfileProxy. */
    fun onStarted() {
        synchronized(lock) { started = true; ++session }
    }

    /** Read by the proxy timer when it is scheduled. */
    internal fun currentSession(): Int = synchronized(lock) { session }

    /** The timer stays silent if the session changed, it stopped, or the profile connected. ensure does not affect it. */
    internal fun timerStale(s: Int, profile: Int): Boolean = synchronized(lock) {
        s != session || !started || profile in connected
    }

    /**
     * Runs the check (cheap, no Bluetooth permission needed); no lock is held while querying.
     * Call it before [shouldRequestProxy], on the same thread. Called after stop() it writes a
     * result (evaluated = true) but does not set started again: intended.
     */
    fun ensure(context: Context) {
        val gen = synchronized(lock) {
            computed = emptyMap(); evaluated = false; failure = null
            sdkUsed = 0; controlCount = -1; counts = emptyMap()
            ++generation // does not touch session, connected or started
        }

        // Outside the lock.
        val result: Result<Map<Int, ProfileVerdict>> = try {
            Result.success(computeForTest?.invoke(context) ?: computeVerdicts(context))
        } catch (e: Exception) {
            Result.failure(e)
        } catch (e: LinkageError) {
            Result.failure(e) // NoSuchMethodError / NoClassDefFoundError / ExceptionInInitializerError
        }

        val line = synchronized(lock) {
            if (gen != generation) return // a newer ensure or onStopped came first: write and log nothing
            result.fold(
                onSuccess = { fresh ->
                    computed = fresh.toMap() // a copy, not a reference
                    if (fresh is Computed) {
                        sdkUsed = fresh.sdk; controlCount = fresh.control; counts = fresh.counts.toMap()
                    }
                    evaluated = true
                },
                onFailure = { failure = name(it) },
            )
            summaryLocked()
        }
        log(line)
    }

    fun verdict(profile: Int): ProfileVerdict = synchronized(lock) { verdictLocked(profile) }

    /** False only when this OS cannot serve the profile; everything else still asks. */
    fun shouldRequestProxy(profile: Int): Boolean = verdict(profile).support != ProfileSupport.UNSUPPORTED

    /**
     * Call right after `getProfileProxy`. [asked] is its result, or null when it threw.
     * `false` causes no failed bind, so it is logged only and blocks nothing.
     * `true` only means "the proxy object exists": a 5 s timer waits for onServiceConnected
     * and, if silent, logs UNKNOWN.
     */
    fun afterRequest(profile: Int, asked: Boolean?) {
        val reason = when (asked) {
            true -> { startTimer(profile); return }
            false -> "proxy-refused"
            null -> "proxy-threw"
        }
        synchronized(lock) {
            if (profile in connected) return
            computed = computed + (profile to ProfileVerdict(ProfileSupport.UNKNOWN, reason))
        }
        log("bt-profile ${labelOf(profile)}=unknown reason=$reason")
    }

    /** From the ServiceListener: a real proxy proves the profile works. */
    fun onProxyConnected(profile: Int) {
        synchronized(lock) {
            // Safety net: the listener in PhonesRepository already drops a late callback.
            if (!started) return
            connected += profile
        }
        cancelTimer(profile) // after the check, so a dropped callback touches no timer
    }

    /** From the ServiceListener: the proxy went away. The computed verdict takes over again. */
    fun onProxyDisconnected(profile: Int) = synchronized(lock) {
        connected -= profile
    }

    fun onStopped() = synchronized(lock) {
        cancelTimersLocked()
        ++generation
        ++session
        started = false
        computed = emptyMap()
        connected.clear()
        evaluated = false
        failure = null
        sdkUsed = 0; controlCount = -1; counts = emptyMap()
    }

    /** One line for the log and the BtDiag dump. */
    fun summary(): String = synchronized(lock) { summaryLocked() }

    @VisibleForTesting
    fun resetForTest() = synchronized(lock) {
        cancelTimersLocked()
        ++generation // never reset to 0: a call left pending by an earlier test must fail the gen check
        ++session
        started = false
        computed = emptyMap()
        connected.clear()
        evaluated = false
        failure = null
        sdkUsed = 0; controlCount = -1; counts = emptyMap()
        computeForTest = null
    }

    // ---- internals (the *Locked ones need the lock held) ----

    private fun verdictLocked(profile: Int): ProfileVerdict =
        if (profile in connected) ProfileVerdict(ProfileSupport.SUPPORTED, REASON_CONNECTED)
        else computed[profile] ?: ProfileVerdict(
            ProfileSupport.UNKNOWN,
            when {
                failure != null -> "ensure-failed"
                evaluated -> "not-reported"
                else -> "not-evaluated"
            },
        )

    /** The final verdict per profile; a connected one wins. */
    private fun effectiveLocked(): Map<Int, ProfileVerdict> =
        computed + connected.associateWith { ProfileVerdict(ProfileSupport.SUPPORTED, REASON_CONNECTED) }

    private fun summaryLocked(): String {
        val failed = failure
        val conn = connected.sorted()
        val connPart = if (conn.isEmpty()) "all=unknown" else "connected=$conn others=unknown"
        return when {
            failed != null -> "bt-profile ensure-failed $failed | $connPart nothing-blocked"
            !evaluated ->
                if (conn.isEmpty()) "bt-profile not-evaluated"
                else "bt-profile not-evaluated | connected=$conn others=unknown"
            else -> "bt-profile ${profilesPart()}"
        }
    }

    private fun profilesPart(): String {
        val effective = effectiveLocked()
        val body = ENTRIES.joinToString(" ") { entry ->
            val v = effective[entry.profile] ?: verdictLocked(entry.profile)
            "${entry.label}=${v.support.name.lowercase()} reason=${v.reason}"
        }
        val resolved = ENTRIES.joinToString(",") { "${it.label}:${counts[it.profile] ?: -1}" }
        return "$body | sdk=$sdkUsed control=$controlCount resolved=$resolved"
    }

    private fun computeVerdicts(context: Context): Computed {
        val sdk = Build.VERSION.SDK_INT
        val pm = if (sdk <= LAST_PRECHECK_SDK) context.applicationContext.packageManager else null
        val control = if (pm != null) countSystemServices(pm, CONTROL_ACTION) else -1
        val found = HashMap<Int, Int>()
        val verdicts = HashMap<Int, ProfileVerdict>()
        for (entry in ENTRIES) {
            val count = if (pm != null) countSystemServices(pm, entry.action) else -1
            found[entry.profile] = count
            verdicts[entry.profile] = decide(sdk, control, count)
        }
        return Computed(sdk, control, found, verdicts)
    }

    private fun startTimer(profile: Int) {
        val s = currentSession()
        lateinit var task: Runnable
        task = Runnable {
            var reason = "no-callback-5s"
            synchronized(lock) {
                timeouts.remove(profile, task)
                if (timerStale(s, profile)) return@Runnable
                if (computed[profile]?.reason == "service-found") reason = "service-found-no-callback-5s"
                computed = computed + (profile to ProfileVerdict(ProfileSupport.UNKNOWN, reason))
            }
            log("bt-profile ${labelOf(profile)}=unknown reason=$reason")
        }
        synchronized(lock) {
            timeouts.remove(profile)?.let { main.removeCallbacks(it) }
            timeouts[profile] = task
        }
        main.postDelayed(task, PROXY_TIMEOUT_MS)
    }

    private fun cancelTimer(profile: Int) {
        synchronized(lock) { timeouts.remove(profile)?.let { main.removeCallbacks(it) } }
    }

    private fun cancelTimersLocked() {
        if (timeouts.isEmpty()) return
        timeouts.values.forEach { main.removeCallbacks(it) }
        timeouts.clear()
    }

    private fun labelOf(profile: Int) = ENTRIES.firstOrNull { it.profile == profile }?.label ?: "profile$profile"

    private fun name(t: Throwable): String = t.javaClass.simpleName.ifEmpty { t.javaClass.name }

    /**
     * Same rule as the framework's resolveSystemService: enabled services (flag 0 leaves out the
     * disabled ones) of an app with FLAG_SYSTEM. -1 when the query throws.
     */
    private fun countSystemServices(pm: PackageManager, action: String): Int = runCatching {
        val intent = Intent(action)
        val found = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        found.count { ((it.serviceInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0 }
    }.getOrDefault(-1)

    private fun log(message: String) {
        runCatching { EventLog.add(TAG, message) }
        runCatching { Log.i(TAG, message) }
    }
}

package com.carlink.core.detect

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.carlink.core.diagnostics.EventLog
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Read-only Bluetooth diagnostic lines (`BtDiag`) so a car log can show whether the
 * head unit's sink-side profiles (A2DP_SINK, HEADSET_CLIENT, AVRCP_CONTROLLER) are
 * visible to Android. Does not change connection behaviour. Safe to call from any
 * thread; every probe is wrapped in runCatching. Delayed dumps run on this object's
 * own daemon thread, never on the app's main looper.
 */
@SuppressLint("MissingPermission")
object BluetoothDiagnostics {
    const val TAG = "BtDiag"

    private const val HOME_THROTTLE_MS = 60_000L
    private const val AFTER_CONNECT_MS = 30_000L
    private const val AFTER_SESSION_END_MS = 8_000L
    private const val HEADSET = 1
    private const val A2DP = 2
    private const val A2DP_SINK = 11
    private const val AVRCP_CONTROLLER = 12
    private const val HEADSET_CLIENT = 16

    // Hidden BluetoothProfile action strings (sink / controller side).
    private const val ACTION_A2DP_SINK =
        "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED"
    private const val ACTION_HEADSET_CLIENT =
        "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED"
    private const val ACTION_AVRCP_CONTROLLER =
        "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED"

    // Tight tokens: plain "bt" over-matches, so require a name boundary or ".bt.".
    private val PACKAGE_NAME_INTEREST = Regex(
        """bluetooth|\.bt\.|[._]bt[._]|^bt[._]|[._]bt$|^bt$|fce|changan""",
        RegexOption.IGNORE_CASE,
    )
    private val SERVICE_NAME_INTEREST = Regex("bt|blue|fce|changan", RegexOption.IGNORE_CASE)

    @Volatile private var app: Context? = null
    @Volatile private var sessionPhase: () -> String = { "unknown" }
    private val lastHomeDumpAt = AtomicLong(0)
    private val dumpSeq = AtomicInteger(0)
    private val lock = Any()
    private var repoStarts = 0 // guarded by lock
    private var receiverRegistered = false // guarded by lock
    private var pending: ScheduledFuture<*>? = null // guarded by lock
    private var pendingReason: String? = null // guarded by lock
    @Volatile private var connecting: () -> Boolean = { false }
    private var previousServices: Set<String>? = null // worker thread
    private var previousPackages: Set<String>? = null // worker thread
    private val worker: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "carlink-btdiag").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }

    fun attach(context: Context) {
        app = context.applicationContext
    }

    /**
     * Wired from [com.carlink.core.connection.Connection.get] so this file never imports
     * the connection package. Returns a short label such as "idle" or "CARPLAY/connected".
     */
    fun setSessionPhaseProvider(provider: () -> String) {
        sessionPhase = provider
    }

    fun onRepositoryStarted(context: Context) {
        attach(context)
        val ctx = app ?: return
        synchronized(lock) {
            repoStarts++
            if (!receiverRegistered) {
                receiverRegistered = runCatching { register(ctx) }.onFailure {
                    log("lifecycle", "receiver register failed ${it.javaClass.simpleName}: ${it.message}")
                }.isSuccess
            }
        }
        dumpHome()
    }

    fun onRepositoryStopped() {
        synchronized(lock) {
            repoStarts = (repoStarts - 1).coerceAtLeast(0)
            if (repoStarts == 0 && receiverRegistered) {
                runCatching { app?.unregisterReceiver(receiver) }
                    .onFailure { log("lifecycle", "receiver unregister failed ${it.javaClass.simpleName}: ${it.message}") }
                receiverRegistered = false
            }
        }
    }

    /** Home / phone-list open: at most once per [HOME_THROTTLE_MS]. */
    fun dumpHome() {
        // A projection still streams behind Home: its decoder keeps the CPU, the dump waits for the next Home.
        if (com.carlink.core.connection.ProjectionQuiet.active) {
            log("home", "skipped (a projection is connected) session=${phaseLabel()}")
            return
        }
        val now = SystemClock.elapsedRealtime()
        val last = lastHomeDumpAt.get()
        if (now - last < HOME_THROTTLE_MS && last != 0L) {
            log("home", "skipped (throttled ${now - last}ms) session=${phaseLabel()}")
            return
        }
        if (!lastHomeDumpAt.compareAndSet(last, now)) return
        dump("home")
    }

    fun setConnectingProvider(provider: () -> Boolean) {
        connecting = provider
    }

    fun onSessionStarting() {
        synchronized(lock) {
            if (pending?.cancel(false) == true) {
                log("schedule", "cancelled $pendingReason (new connection)")
            }
            pending = null
            pendingReason = null
        }
    }

    /** Session reached Connected. Replaces any pending delayed dump. */
    fun onSessionConnected(engine: String) {
        schedule("after30s-$engine", AFTER_CONNECT_MS)
    }

    /**
     * Session left Active (ended, failed or blocked). Cancels a pending after30s dump and
     * schedules the idle reference dump, giving the phone time to bring A2DP / HFP back.
     */
    fun onSessionEnded(from: String) {
        log("schedule", "session ended from=$from")
        schedule("idle-after-session", AFTER_SESSION_END_MS)
    }

    /**
     * The session left Connected but is still Active (for example Retrying): the pending
     * after30s dump no longer describes a connected session, so it is cancelled. Does not
     * touch an idle-after-session dump.
     */
    fun onSessionLeftConnected(to: String) {
        runCatching {
            synchronized(lock) {
                val reason = pendingReason
                if (reason != null && reason.startsWith("after30s") && pending?.cancel(false) == true) {
                    log("schedule", "cancelled $reason (session left connected to=$to)")
                    pending = null
                    pendingReason = null
                }
            }
        }.onFailure {
            log("schedule", "cancel failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun schedule(reason: String, delayMs: Long) {
        runCatching {
            synchronized(lock) {
                val previous = pending
                val previousReason = pendingReason
                if (previous != null && previous.cancel(false)) {
                    log("schedule", "cancelled $previousReason")
                }
                pendingReason = reason
                pending = worker.schedule(
                    { runDump(reason) },
                    delayMs,
                    TimeUnit.MILLISECONDS,
                )
            }
            log("schedule", "scheduled $reason in ${delayMs}ms")
        }.onFailure {
            log("schedule", "schedule failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    fun dump(reason: String) {
        runCatching { worker.execute { runDump(reason) } }.onFailure {
            log(reason, "dump not queued ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** Always runs on [worker]. */
    private fun runDump(reason: String) {
        if (connecting()) {
            log(reason, "dump cancelled (connection starting)")
            return
        }
        val ctx = app
        if (ctx == null) {
            log(reason, "dump skipped: not attached")
            return
        }
        runCatching { dumpNow(ctx, reason) }.onFailure {
            log(reason, "dump failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun dumpNow(ctx: Context, reason: String) {
        val id = dumpSeq.incrementAndGet()
        val prefix = "#$id $reason"
        fun line(message: String) = logRaw("$prefix $message")
        // Phase is read here, on the worker, at the same moment as the profile states.
        line("dump reason=$reason session=${phaseLabel()}")
        val adapter = runCatching {
            ctx.getSystemService(BluetoothManager::class.java)?.adapter
        }.getOrNull()
        if (adapter == null) {
            line("adapter missing")
        } else {
            val enabled = runCatching { adapter.isEnabled }.fold({ "$it" }, { "unreadable ${it.javaClass.simpleName}" })
            val name = maskName(runCatching { adapter.name }.getOrNull())
            line("adapter enabled=$enabled name=$name")
            line("profiles ${profileLine(adapter)}")
            line(BluetoothProfileSupport.summary())
            logBonded(adapter, ::line)
        }
        logAudio(ctx, ::line)
        if (!connecting()) logServices(::line)
        if (!connecting()) logPackages(ctx, ::line)
        line("dump done reason=$reason")
    }

    private fun phaseLabel(): String =
        runCatching { sessionPhase() }.getOrElse { "unreadable ${it.javaClass.simpleName}" }

    private fun profileLine(adapter: BluetoothAdapter): String =
        listOf(
            "HEADSET" to HEADSET,
            "A2DP" to A2DP,
            "A2DP_SINK" to A2DP_SINK,
            "AVRCP_CONTROLLER" to AVRCP_CONTROLLER,
            "HEADSET_CLIENT" to HEADSET_CLIENT,
        ).joinToString(" ") { (label, id) ->
            val state = runCatching { adapter.getProfileConnectionState(id) }.fold(
                { stateName(it) },
                { "unreadable ${it.javaClass.simpleName}" },
            )
            "$label($id)=$state"
        }

    private fun logBonded(adapter: BluetoothAdapter, line: (String) -> Unit) {
        if (!hasConnectPermission()) {
            line("bonded skipped: no permission")
            return
        }
        val devices = runCatching { adapter.bondedDevices?.toList().orEmpty() }.getOrElse {
            line("bonded unreadable ${it.javaClass.simpleName}: ${it.message}")
            return
        }
        line("bonded=${devices.size}")
        for (device in devices) {
            val name = maskName(runCatching { device.name }.getOrNull())
            val addr = maskAddress(runCatching { device.address }.getOrNull())
            val connected = runCatching {
                BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as? Boolean
            }.fold({ it?.toString() ?: "null" }, { "unreadable ${it.javaClass.simpleName}" })
            val uuids = runCatching { device.uuids?.map { shortUuid(it.uuid.toString()) } }
                .fold(
                    { list -> if (list.isNullOrEmpty()) "none" else list.joinToString(",") },
                    { "unreadable ${it.javaClass.simpleName}" },
                )
            line("device name=$name addr=$addr connected=$connected uuids=$uuids")
        }
    }

    private fun logAudio(ctx: Context, line: (String) -> Unit) {
        // Side information only: these APIs describe Android sending audio TO a Bluetooth
        // sink. A head unit that is itself the sink decodes and plays on its internal
        // output, so a2dpOn=false and no TYPE_BLUETOOTH_* device is the normal case.
        val audio = runCatching { ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        if (audio == null) {
            line("audio missing")
            return
        }
        val a2dpOn = runCatching { @Suppress("DEPRECATION") audio.isBluetoothA2dpOn }
            .fold({ "$it" }, { "unreadable ${it.javaClass.simpleName}" })
        val scoOn = runCatching { @Suppress("DEPRECATION") audio.isBluetoothScoOn }
            .fold({ "$it" }, { "unreadable ${it.javaClass.simpleName}" })
        line("audio a2dpOn=$a2dpOn scoOn=$scoOn")
        val devices = runCatching { audio.getDevices(AudioManager.GET_DEVICES_ALL).toList() }
            .getOrElse {
                line("audioDevices unreadable ${it.javaClass.simpleName}: ${it.message}")
                return
            }
        if (devices.isEmpty()) {
            line("audioDevices none")
            return
        }
        for (device in devices) {
            val type = runCatching { device.type }.fold({ audioTypeName(it) }, { "unreadable" })
            val name = maskName(runCatching { device.productName?.toString() }.getOrNull())
            line("audioDevice type=$type name=$name")
        }
    }

    private fun logServices(line: (String) -> Unit) {
        val names = runCatching {
            val list = Class.forName("android.os.ServiceManager")
                .getMethod("listServices")
                .invoke(null) as? Array<*>
            list?.mapNotNull { it as? String }
                ?.filter { SERVICE_NAME_INTEREST.containsMatchIn(it) }
                ?.sorted()
                .orEmpty()
        }.getOrElse {
            line("services unreadable ${it.javaClass.simpleName}: ${it.message}")
            return
        }
        val current = names.toSet()
        logInventory("services", previousServices, current, line)
        previousServices = current
    }

    private fun logPackages(ctx: Context, line: (String) -> Unit) {
        val listed = runCatching {
            val pm = ctx.packageManager
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0).mapNotNull { info ->
                val pkg = info.packageName
                if (!PACKAGE_NAME_INTEREST.containsMatchIn(pkg)) return@mapNotNull null
                val version = PackageInfoCompat.getLongVersionCode(info)
                val versionName = info.versionName
                val label = runCatching {
                    info.applicationInfo?.loadLabel(pm)?.toString()
                }.getOrNull()?.takeIf { it.isNotBlank() }
                if (label == null) "$pkg ($versionName/$version)" else "$pkg ($versionName/$version) label=${maskName(label)}"
            }.sorted()
        }.getOrElse {
            line("packages unreadable ${it.javaClass.simpleName}: ${it.message}")
            return
        }
        val current = listed.toSet()
        logInventory("packages", previousPackages, current, line)
        previousPackages = current
    }

    private fun logInventory(label: String, previous: Set<String>?, current: Set<String>, line: (String) -> Unit) {
        if (previous == null) {
            line("$label ${current.joinToString(", ").ifEmpty { "none" }}")
            return
        }
        val added = current - previous
        val removed = previous - current
        if (added.isNotEmpty()) line("$label added=${added.joinToString(", ")}")
        if (removed.isNotEmpty()) line("$label removed=${removed.joinToString(", ")}")
    }

    private fun register(ctx: Context) {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(ACTION_A2DP_SINK)
            addAction(ACTION_HEADSET_CLIENT)
            addAction(ACTION_AVRCP_CONTROLLER)
        }
        // EXPORTED is required below API 33: ContextCompat maps NOT_EXPORTED to a
        // signature permission the Bluetooth service does not hold, so ACL / sink
        // events would arrive silently never. Safe here because these actions are
        // protected system broadcasts (same flag PhonesRepository already uses).
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        log("lifecycle", "receiver registered")
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching {
                val action = intent.action ?: return
                val device = IntentCompat.getParcelableExtra(
                    intent,
                    BluetoothDevice.EXTRA_DEVICE,
                    BluetoothDevice::class.java,
                )
                val addr = maskAddress(device?.address)
                val name = maskName(runCatching { device?.name }.getOrNull())
                val label = when (action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> "ACL_CONNECTED"
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> "ACL_DISCONNECTED"
                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> "A2DP ${stateChange(intent)}"
                    BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> "HEADSET ${stateChange(intent)}"
                    ACTION_A2DP_SINK -> "A2DP_SINK ${stateChange(intent)}"
                    ACTION_HEADSET_CLIENT -> "HEADSET_CLIENT ${stateChange(intent)}"
                    ACTION_AVRCP_CONTROLLER -> "AVRCP_CONTROLLER ${stateChange(intent)}"
                    else -> return
                }
                log("event", "$label name=$name addr=$addr session=${phaseLabel()}")
            }.onFailure {
                log("event", "event failed ${it.javaClass.simpleName}: ${it.message}")
            }
        }
    }

    private fun stateChange(intent: Intent): String {
        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
        val previous = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1)
        return "state=${stateName(state)} previous=${stateName(previous)}"
    }

    private fun stateName(state: Int): String = when (state) {
        BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
        BluetoothProfile.STATE_CONNECTING -> "connecting"
        BluetoothProfile.STATE_CONNECTED -> "connected"
        BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
        -1 -> "missing"
        else -> "unknown($state)"
    }

    private fun audioTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "TYPE_BUILTIN_EARPIECE($type)"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "TYPE_BUILTIN_SPEAKER($type)"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "TYPE_WIRED_HEADSET($type)"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "TYPE_WIRED_HEADPHONES($type)"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "TYPE_BLUETOOTH_SCO($type)"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "TYPE_BLUETOOTH_A2DP($type)"
        AudioDeviceInfo.TYPE_HDMI -> "TYPE_HDMI($type)"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "TYPE_USB_DEVICE($type)"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "TYPE_USB_HEADSET($type)"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "TYPE_USB_ACCESSORY($type)"
        AudioDeviceInfo.TYPE_DOCK -> "TYPE_DOCK($type)"
        AudioDeviceInfo.TYPE_FM -> "TYPE_FM($type)"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "TYPE_BUILTIN_MIC($type)"
        AudioDeviceInfo.TYPE_FM_TUNER -> "TYPE_FM_TUNER($type)"
        AudioDeviceInfo.TYPE_TELEPHONY -> "TYPE_TELEPHONY($type)"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "TYPE_LINE_ANALOG($type)"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "TYPE_LINE_DIGITAL($type)"
        AudioDeviceInfo.TYPE_IP -> "TYPE_IP($type)"
        AudioDeviceInfo.TYPE_BUS -> "TYPE_BUS($type)"
        else -> "TYPE_UNKNOWN($type)"
    }

    private fun shortUuid(raw: String): String {
        val lower = raw.lowercase()
        if (lower == "00000000-deca-fade-deca-deafdecacafe") return "iap2"
        if (lower.startsWith("4de17a00-52cb-11e6-bdf4-")) return "android-auto"
        val short = Regex("^0000([0-9a-f]{4})-0000-1000-8000-00805f9b34fb$").find(lower)?.groupValues?.get(1)
        return when (short) {
            "110a" -> "a2dp-src"
            "110b" -> "a2dp-snk"
            "110c" -> "avrcp-tg"
            "110e" -> "avrcp-ct"
            "1108" -> "hsp"
            "1112" -> "hsp-ag"
            "111e" -> "hfp-hf"
            "111f" -> "hfp-ag"
            "1203" -> "generic-audio"
            null -> raw.take(8)
            else -> short
        }
    }

    internal fun maskAddress(address: String?): String {
        val hex = address?.replace(":", "")?.replace("-", "").orEmpty()
        return if (hex.length >= 4) "…${hex.takeLast(4)}" else "…"
    }

    /** First and last code point plus length, e.g. iPhone -> i…e(6). Needs API 24+. */
    internal fun maskName(name: String?): String {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return "?"
        val cps = trimmed.codePoints().toArray()
        fun cp(index: Int) = String(intArrayOf(cps[index]), 0, 1)
        return if (cps.size <= 2) "…(${cps.size})" else "${cp(0)}…${cp(cps.lastIndex)}(${cps.size})"
    }

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            (app?.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)

    private fun log(scope: String, message: String) {
        logRaw("#$scope $message")
    }

    private fun logRaw(message: String) {
        runCatching { EventLog.add(TAG, message) }
        runCatching { Log.i(TAG, message) }
    }
}

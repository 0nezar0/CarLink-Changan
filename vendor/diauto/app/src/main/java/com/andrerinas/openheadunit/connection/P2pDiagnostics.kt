package com.andrerinas.openheadunit.connection

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.HostIntegration
import com.andrerinas.openheadunit.utils.AppLog

// CarLink: process-lifetime observer; kept alive for the phone-server control after P2P stop().
@SuppressLint("MissingPermission")
object P2pDiagnostics {
    // CarLink: host records channel lifetime across DiAuto, DiPlay and core.
    @Volatile var channelTrace: ((String, String, Any?, Boolean) -> Unit)? = null
    private const val AP_ACTION = "android.net.wifi.WIFI_AP_STATE_CHANGED"
    private const val P2P_ACTION = WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION
    private val handler = Handler(Looper.getMainLooper())
    private val window = P2pTraceWindow()
    private var windowPending = false
    private var registered = false
    @Volatile var activeReceiver = false
    private var wifiState: Int? = null
    private var apState: Int? = null
    private var lastCall: Mark? = null
    private var lastNetwork: Mark? = null
    private var lastLinks: Set<String>? = null
    private val detailCount = mutableMapOf<String, Int>()
    private var serial = 0L

    private data class Mark(val name: String, val at: Long)
    data class Call(val id: Long, val name: String, val at: Long)

    @Synchronized
    fun observe(context: Context) {
        if (registered) return
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { signal(app, intent, isInitialStickyBroadcast) }
        }
        try {
            ContextCompat.registerReceiver(app, receiver, IntentFilter().apply {
                addAction(P2P_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(AP_ACTION)
                @Suppress("DEPRECATION")
                addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            }, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        } catch (_: Exception) {
            log("p2p observer unavailable")
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    private fun signal(context: Context, intent: Intent, sticky: Boolean) {
        val now = SystemClock.elapsedRealtime()
        when (intent.action) {
            P2P_ACTION -> {
                if (!activeReceiver) activeState(intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1), sticky)
            }
            WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                val state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, -1)
                if (!sticky && wifiState != state) lastNetwork = Mark("wifi-$state", now)
                if (wifiState != state) detail("wifi-state", "network event=wifi wifiState=$state initialSticky=$sticky")
                wifiState = state
            }
            AP_ACTION -> {
                val state = intent.getIntExtra("wifi_state", -1)
                if (!sticky && apState != state) lastNetwork = Mark("ap-$state", now)
                if (apState != state) detail("ap-state", "network event=tethering apState=$state initialSticky=$sticky")
                apState = state
            }
            ConnectivityManager.CONNECTIVITY_ACTION -> {
                val links = runCatching {
                    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
                    cm.allNetworks.mapNotNull { cm.getLinkProperties(it)?.interfaceName }
                        .filter { it == "eth1" || it == "wlan0" }.toSet()
                }.getOrNull() ?: return
                if (links == lastLinks) return
                if (!sticky && lastLinks != null) lastNetwork = Mark("connectivity", now)
                lastLinks = links
                detail("connectivity", "network event=CONNECTIVITY_ACTION eth1=${"eth1" in links} " +
                    "wlan0=${"wlan0" in links} initialSticky=$sticky")
            }
        }
    }

    @Synchronized
    fun activeState(state: Int, sticky: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val call = lastCall
        val network = lastNetwork
        val callAge = age(now, call)
        val netAge = age(now, network)
        val predecessor = (if (callAge == "none") "no-call" else call!!.name) + "/" +
            (if (netAge == "none") "no-net-change" else network!!.name)
        beginWindow()
        if (window.state(state, now, predecessor)) {
            log("WIFI_P2P_STATE_CHANGED_ACTION state=$state lastCall=${call?.name ?: "none"} " +
                "lastCallMsAgo=${call?.let { now - it.at } ?: "none"} wifiState=${wifiState ?: "unknown"} " +
                "apState=${apState ?: "unknown"} lastNetwork=${network?.name ?: "none"} " +
                "lastNetworkMsAgo=${network?.let { now - it.at } ?: "none"} " +
                "flipsLast10s=${window.rollingFlips(now)} initialSticky=$sticky elapsedMs=$now")
        }
    }

    private fun age(now: Long, mark: Mark?) =
        if (mark == null || now - mark.at >= P2pTraceWindow.WINDOW_MS) "none" else (now - mark.at).toString()

    @Synchronized
    fun quietHostRestart() { beginWindow(); window.quietHostRestart() }

    @Synchronized
    fun detail(key: String, message: String) {
        beginWindow()
        val count = (detailCount[key] ?: 0) + 1
        detailCount[key] = count
        if (count <= 5) log(message)
    }

    private fun beginWindow() {
        if (windowPending) return
        windowPending = true
        handler.postDelayed({
            synchronized(this) {
                window.finish()?.let(::log)
                val suppressed = detailCount.filterValues { it > 5 }.mapValues { it.value - 5 }
                if (suppressed.isNotEmpty()) log("p2p repeated details suppressed=$suppressed")
                detailCount.clear()
                windowPending = false
            }
        }, P2pTraceWindow.WINDOW_MS)
    }

    @Synchronized
    fun call(name: String, reason: String): Call {
        val now = SystemClock.elapsedRealtime()
        val stamp = Call(++serial, name, now)
        lastCall = Mark(name, now)
        window.call(name)
        detail("call-$name", "p2p call=$name reason=$reason session=${HostIntegration.diagnosticAaSession?.let { "#s$it" } ?: "none"} id=${stamp.id}")
        return stamp
    }

    fun result(call: Call, outcome: String) {
        detail("result-${call.name}", "p2p result=${call.name} $outcome ms=${SystemClock.elapsedRealtime() - call.at} id=${call.id}")
    }

    fun <T> sync(name: String, reason: String, channel: Any? = null, block: () -> T): T {
        val stamp = call(name, reason)
        return try {
            block().also {
                val ok = it != null && it != false
                result(stamp, if (ok) "ok" else "failed(rejected)")
                if (name == "initialize" || name == "close") {
                    channelTrace?.invoke(if (name == "initialize") "open" else "close",
                        "DiAuto.$reason", if (name == "initialize") it else channel, ok)
                }
            }
        } catch (e: Throwable) {
            result(stamp, "failed(${e.javaClass.simpleName})")
            if (name == "initialize" || name == "close") {
                channelTrace?.invoke(if (name == "initialize") "open" else "close", "DiAuto.$reason", channel, false)
            }
            throw e
        }
    }

    fun action(
        name: String, reason: String, listener: WifiP2pManager.ActionListener,
        invoke: (WifiP2pManager.ActionListener) -> Unit,
    ) {
        val stamp = call(name, reason)
        val traced = object : WifiP2pManager.ActionListener {
            override fun onSuccess() { result(stamp, "ok"); listener.onSuccess() }
            override fun onFailure(reason: Int) { result(stamp, "failed($reason)"); listener.onFailure(reason) }
        }
        try { invoke(traced) } catch (e: Throwable) {
            result(stamp, "failed(${e.javaClass.simpleName})")
            throw e
        }
    }

    fun <T> query(name: String, reason: String, listener: (T) -> Unit, invoke: ((T) -> Unit) -> Unit) {
        val stamp = call(name, reason)
        try {
            invoke { value -> result(stamp, if (value != null) "ok" else "ok(empty)"); listener(value) }
        } catch (e: Throwable) {
            result(stamp, "failed(${e.javaClass.simpleName})")
            throw e
        }
    }

    private fun log(message: String) = AppLog.i("WifiDirectManager: $message")
}

package com.carlink.core.connection.aa

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.HostIntegration.EngineEvent
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.diagnostics.ProcessTag
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Diagnostic-only: no service start, state transition, transport decision or session adoption. */
internal object AaOriginLog {
    private const val TAG = "CarLink-AA2"
    private val work = Executors.newSingleThreadExecutor { Thread(it, "carlink-aa-origin-log").apply { isDaemon = true } }
    private val written = mutableSetOf<String>() // Main worker only; one warning per receipt handled by this process.
    private val validOrigin = Regex("[a-z0-9-]{1,36}")

    fun engineStarted(app: Context) {
        val main = runCatching {
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.runningAppProcesses?.let { processes ->
                if (processes.any { it.processName == app.packageName }) "yes" else "no"
            }
        }.getOrNull() ?: "unknown"
        val elapsed = SystemClock.elapsedRealtime()
        val boot = runCatching {
            android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT)
        }.getOrDefault(-1)
        EventLog.add("CarLink", ProcessTag.startLine(ProcessTag.current,
            processAgeMillis = elapsed - Process.getStartElapsedRealtime(), uptimeMillis = elapsed, bootCount = boot) +
            " mainPresentAtAaStart=$main" + if (main == "no") " startupOrder=aa-first-observed" else "")
    }

    fun persistEngineEvent(app: Context, kind: EngineEvent, detail: String?): Boolean {
        val verb = when (kind) {
            EngineEvent.LINK_START -> "link start"
            EngineEvent.LINK_LIVE -> "link live"
            EngineEvent.LINK_TRIGGER -> "link trigger"
            else -> return false
        }
        val data = AaProtocol.parseDetail(detail)
        val origin = data["origin"]?.takeIf(validOrigin::matches) ?: "unknown"
        val session = data["session"]?.takeIf { it.startsWith("#s") && it.drop(2).toIntOrNull()?.let { n -> n > 0 } == true } ?: "none"
        val transport = data["transport"]?.takeIf { it in setOf("tcp", "usb", "nearby") } ?: "none"
        val duration = if (kind == EngineEvent.LINK_LIVE) " elapsedMs=${data["elapsedMs"]?.toLongOrNull() ?: 0}" else ""
        val at = System.currentTimeMillis()
        val observation = if (kind == EngineEvent.LINK_START) {
            val connection = data["connection"]?.takeIf { it.matches(Regex("@[0-9a-f]{1,8}")) } ?: "none"
            val thread = data["thread"]?.toLongOrNull()?.takeIf { it > 0 }?.toString() ?: "none"
            val poke = data["lastBtPokeMsAgo"]?.toLongOrNull()?.takeIf { it >= 0 }?.toString() ?: "none"
            val auto = data["lastAutoStart"]?.takeIf { it in setOf("wake", "bt-autostart", "wifi-autostart") } ?: "none"
            " connection=$connection thread=$thread lastBtPokeMsAgo=$poke lastAutoStart=$auto"
        } else ""
        val line = "$verb origin=$origin session=$session transport=$transport$duration$observation pid=${Process.myPid()} proc=aa"
        android.util.Log.i(TAG, line)
        EventLog.add(TAG, line, at) {
            // The broadcast is only a delivery hint. A receipt written before it covers a main process
            // that was not yet started, without waking that process just for logging.
            if (kind == EngineEvent.LINK_LIVE && session == "none") runCatching { writeReceipt(app, at, origin) }
            AaEngineHooks.sendEvent(app, kind.name, detail)
        }
        return true
    }

    private fun receipts(app: Context) = File(app.filesDir, "logs/aa-origin-receipts")

    private fun writeReceipt(app: Context, at: Long, origin: String) {
        val dir = receipts(app)
        if (!dir.exists()) dir.mkdirs()
        val key = UUID.randomUUID().toString()
        // Main only reads complete receipts; rename on the same filesystem publishes atomically.
        val temporary = File(dir, "$key.tmp")
        try {
            temporary.writeText("$at $origin")
            temporary.renameTo(File(dir, "$key.live"))
        } finally {
            temporary.delete()
        }
    }

    fun installMain(app: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getStringExtra(AaProtocol.EXTRA_KIND) == EngineEvent.LINK_LIVE.name) drain(app)
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(AaProtocol.ACTION_EVENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        drain(app)
    }

    private fun drain(app: Context) {
        work.execute {
            runCatching {
                receipts(app).listFiles { f -> f.name.endsWith(".live") }
                    ?.sortedBy { it.lastModified() }?.forEach { receipt ->
                        if (!written.add(receipt.name)) return@forEach
                        val entry = runCatching { receipt.readText().split(" ", limit = 2) }.getOrNull()
                        val at = entry?.firstOrNull()?.toLongOrNull()
                        val origin = entry?.getOrNull(1)?.takeIf(validOrigin::matches)
                        if (at == null || origin == null) {
                            receipt.delete()
                        } else {
                            EventLog.add("CarLink", "a live Android Auto link exists with no CarLink session (origin=$origin)", at) {
                                if (receipt.delete()) work.execute { written.remove(receipt.name) }
                            }
                        }
                    }
            }
        }
    }
}

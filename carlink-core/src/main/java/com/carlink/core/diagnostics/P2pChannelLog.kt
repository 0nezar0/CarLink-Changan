package com.carlink.core.diagnostics

import android.os.Process
import android.os.SystemClock
import java.lang.ref.WeakReference

/** Counts only observed channels in this process, never the system or another PID. */
internal class ObservedP2pChannels {
    private val channels = mutableListOf<WeakReference<Any>>()

    fun update(event: String, channel: Any?, ok: Boolean): Int {
        channels.removeAll { it.get() == null || (ok && event == "close" && it.get() === channel) }
        if (event == "open" && ok && channel != null && channels.none { it.get() === channel }) {
            channels.add(WeakReference(channel))
        }
        return channels.size
    }
}

internal object P2pChannelLog {
    const val TAG = "CarLink-P2P"
    private val observed = ObservedP2pChannels()

    // Preserve existing lifetimes: a diagnostic reference must not keep a Channel alive.
    @Synchronized
    fun record(event: String, owner: String, channel: Any?, ok: Boolean) {
        runCatching {
            val process = ProcessTag.current.ifEmpty { "pid=${Process.myPid()} proc=unknown" }
            val count = observed.update(event, channel, ok)
            val at = SystemClock.elapsedRealtime()
            val operation = if (event == "removeGroup") "call=removeGroup" else "channel=$event"
            val result = if (event == "removeGroup") "" else if (ok) " result=ok" else " result=failed"
            EventLog.add(TAG, "p2p $operation owner=$owner $process openChannelsThisProcess=$count elapsedMs=$at$result")
        }
    }

    fun <T : Any> open(owner: String, block: () -> T?): T? {
        val value = try { block() } catch (e: Throwable) {
            record("open", owner, null, false)
            throw e
        }
        record("open", owner, value, value != null)
        return value
    }

    fun close(owner: String, channel: Any, block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            record("close", owner, channel, false)
            throw e
        }
        record("close", owner, channel, true)
    }

    fun install() {
        com.andrerinas.openheadunit.connection.P2pDiagnostics.channelTrace = ::record
        com.shilapi.xcertplay.compat.P2pChannelTrace.sink = ::record
    }
}

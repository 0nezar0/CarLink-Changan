package com.carlink.core.connection.aa

import android.content.Context
import com.carlink.core.connection.SharedOwner
import com.carlink.core.connection.SessionOwners
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The ":aa" engine's live link in the shared owner record ([SharedOwner]): written when the phone's
 * projection is up or gone, and refreshed every minute while it lasts, so every CarLink process
 * knows a link runs (on which path) even when the main process that started it is gone. Off the
 * main thread: the record sits behind a file lock.
 */
internal object AaOwnerLink {
    private val io = Executors.newSingleThreadScheduledExecutor { Thread(it, "carlink-aa-owner").apply { isDaemon = true } }
    @Volatile private var up = false
    private var beating: ScheduledFuture<*>? = null

    /** A live link: the handshake is complete or the projection's transport started (as the state report). */
    fun linkUp(connection: String): Boolean =
        connection == AaProtocol.CONNECTION_HANDSHAKE_COMPLETE || connection == AaProtocol.CONNECTION_TRANSPORT_STARTED

    fun onConnection(context: Context, connection: String) {
        val now = linkUp(connection)
        if (now == up) return
        up = now
        val app = context.applicationContext
        val pid = android.os.Process.myPid()
        io.execute {
            runCatching { SharedOwner.get(app).engineLink(pid, now) }
            beating?.cancel(false)
            beating = if (now) io.scheduleWithFixedDelay({ runCatching { SharedOwner.get(app).engineBeat(pid) } },
                SessionOwners.BEAT_MILLIS, SessionOwners.BEAT_MILLIS, TimeUnit.MILLISECONDS) else null
        }
    }

    /** A keepalive line from the engine (first reply, each minute's summary): the link is alive. */
    fun onKeepalive(context: Context) {
        if (!up) return
        val app = context.applicationContext
        val pid = android.os.Process.myPid()
        io.execute { runCatching { SharedOwner.get(app).engineBeat(pid) } }
    }
}

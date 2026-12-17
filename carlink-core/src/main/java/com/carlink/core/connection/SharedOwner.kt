package com.carlink.core.connection

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.SystemClock
import java.io.File

/**
 * This process's [SessionOwners] on the app's private record file (files/locks/session-owner).
 * A change of owner or phase is announced with a content-observer notification on the app's own
 * provider authority, not a broadcast: it only makes each process read the record again under the
 * lock, so a forged notification changes nothing.
 */
object SharedOwner {
    @Volatile private var instance: SessionOwners? = null

    fun get(context: Context): SessionOwners = instance ?: synchronized(this) {
        instance ?: create(context.applicationContext).also { instance = it }
    }

    /** The app's Android Auto settings provider authority (AndroidManifest), path "session-owner". */
    fun uri(context: Context): Uri = Uri.parse("content://${context.packageName}.androidauto.settings/session-owner")

    /** Calls [onChange] on [handler]'s thread after each announced change, from any CarLink process. */
    fun observe(context: Context, handler: Handler, onChange: () -> Unit) {
        val app = context.applicationContext
        runCatching {
            app.contentResolver.registerContentObserver(uri(app), false, object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = onChange()
            })
        }.onFailure { com.carlink.core.diagnostics.EventLog.add("CarLink", "session owner: could not watch the record (${it.javaClass.simpleName})") }
    }

    /** The kernel's boot id; else "count:<BOOT_COUNT>"; else empty (records from earlier boots stay as today). */
    private fun bootId(app: Context): String {
        val kernel = runCatching { java.io.File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrDefault("")
        if (kernel.isNotEmpty()) return kernel
        val count = runCatching {
            android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT)
        }.getOrDefault(-1)
        return if (count >= 0) "count:$count" else ""
    }

    private fun create(app: Context): SessionOwners = SessionOwners(
        store = FileOwnerStore(File(app.filesDir, SessionOwners.FILE)),
        pid = android.os.Process.myPid(),
        clock = SystemClock::elapsedRealtime,
        pidAlive = { pid -> pid > 0 && File("/proc/$pid").exists() },
        changed = { runCatching { app.contentResolver.notifyChange(uri(app), null, false) } },
        bootCount = {
            runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }
                .getOrDefault(-1)
        },
        log = { com.carlink.core.diagnostics.EventLog.add("CarLink", it) },
        bootId = { bootId(app) },
    )
}

package com.andrerinas.openheadunit.connection

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.os.IBinder
import java.util.UUID

// CarLink: read-only diagnostics, never consulted by connection policy.
internal object RfcommHolderDiagnostics {
    private val uuidText = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

    fun localUuids(adapter: BluetoothAdapter): List<String>? = runCatching {
        val uuids = adapter.javaClass.getMethod("getUuids").invoke(adapter)
        val values = when (uuids) {
            is Array<*> -> uuids.toList()
            is List<*> -> uuids
            else -> return@runCatching null
        }
        values.mapNotNull { it?.toString()?.takeIf(uuidText::matches) }
    }.getOrNull()

    fun uuidLine(stage: String, aaUuid: UUID, entries: List<String>?): String {
        val listed = when {
            entries == null -> "unreadable"
            entries.any { it.equals(aaUuid.toString(), ignoreCase = true) } -> "yes"
            else -> "no"
        }
        return "uuid holder $stage aaListed=$listed count=${entries?.size ?: 0} uuids=${entries.orEmpty()}"
    }

    fun visibility(before: List<String>?, during: List<String>?, random: UUID): String = when {
        before == null || during == null -> "unverified"
        before.none { it.equals(random.toString(), true) } && during.any { it.equals(random.toString(), true) } -> "reflects-app-registration"
        else -> "app-registration-not-observed"
    }

    fun channel(server: BluetoothServerSocket): Int? {
        // Preserve 0/-1 as evidence rather than treating them as inaccessible.
        val byMethod = runCatching {
            val method = server.javaClass.getDeclaredMethod("getChannel").apply { isAccessible = true }
            method.invoke(server) as? Int
        }.getOrNull()
        return byMethod ?: (field(server, "mChannel") as? Int) ?: field(server, "mSocket")?.let { field(it, "mPort") as? Int }
    }

    private fun field(target: Any, name: String): Any? = runCatching {
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target)
    }.getOrNull()

    fun dualInteractiveDescriptor(): String = runCatching {
        val service = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, "com.fce.dualinteractive.service") as? IBinder ?: return "not-visible"
        service.interfaceDescriptor?.takeIf { it.matches(Regex("[A-Za-z0-9_.]{1,200}")) } ?: "unreadable"
    }.getOrDefault("unreadable")
}

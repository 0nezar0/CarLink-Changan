package com.carlink.core.connection

import android.content.Context
import com.carlink.core.core.Engine
import com.carlink.core.detect.KnownPhones
import com.carlink.core.settings.WirelessPath

/** The wireless path that last connected, per phone and engine; tried first next time. */
class PathMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("carlink_path_memory", Context.MODE_PRIVATE)

    fun lastWorking(engine: Engine, phoneAddress: String): WirelessPath? =
        prefs.getString(key(engine, phoneAddress), null)?.let { runCatching { WirelessPath.valueOf(it) }.getOrNull() }

    fun remember(engine: Engine, phoneAddress: String, path: WirelessPath) {
        prefs.edit().putString(key(engine, phoneAddress), path.name)
            .remove(MISSES + key(engine, phoneAddress)).apply()
    }

    /**
     * The remembered head unit server did not answer a start that began with it. The second miss
     * in a row forgets the path, so the next start is Automatic again (it still finds the server
     * beside Wi-Fi Direct and remembers it anew). Returns true when the path was forgotten.
     */
    fun headUnitServerMissed(engine: Engine, phoneAddress: String): Boolean {
        val k = key(engine, phoneAddress)
        if (lastWorking(engine, phoneAddress) != WirelessPath.HEADUNIT_SERVER) return false
        val misses = prefs.getInt(MISSES + k, 0) + 1
        if (misses >= MISSES_TO_FORGET) {
            prefs.edit().remove(k).remove(MISSES + k).apply()
            return true
        }
        prefs.edit().putInt(MISSES + k, misses).apply()
        return false
    }

    fun forget(phoneAddress: String) {
        prefs.edit().apply {
            Engine.entries.forEach { remove(key(it, phoneAddress)); remove(MISSES + key(it, phoneAddress)) }
        }.apply()
    }

    private fun key(engine: Engine, address: String) = "${engine.name}:${KnownPhones.normalize(address)}"

    companion object {
        private const val MISSES = "server_misses:"
        const val MISSES_TO_FORGET = 2
    }
}

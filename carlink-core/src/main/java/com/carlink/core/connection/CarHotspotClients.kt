package com.carlink.core.connection

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.lang.reflect.Proxy

/**
 * Android 9's Soft AP callback counts associated stations, unlike ARP or server discovery.
 * This only uses access the installed app already has; a denied or missing OEM API stays unknown.
 * All callback state is confined to the session's main looper.
 */
internal object CarHotspotClients {
    fun watch(context: Context): SessionManager.CarHotspotClientWatch? {
        if (context.checkSelfPermission("android.permission.NETWORK_SETTINGS") != PackageManager.PERMISSION_GRANTED) return null
        return runCatching {
            val wifi = context.getSystemService(WifiManager::class.java) ?: return null
            val type = Class.forName("android.net.wifi.WifiManager\$SoftApCallback")
            val register = WifiManager::class.java.getMethod("registerSoftApCallback", type, Handler::class.java)
            val unregister = WifiManager::class.java.getMethod("unregisterSoftApCallback", type)
            var enabled = false
            var count: Int? = null
            var emptySinceMs: Long? = null
            var sawClient = false
            var closed = false
            val callback = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
                when (method.name) {
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "CarLinkHotspotClients"
                    "onStateChanged" -> {
                        if (!closed) {
                            val wasEnabled = enabled
                            enabled = args?.firstOrNull() == 13 // Android P WIFI_AP_STATE_ENABLED.
                            if (!enabled) {
                                count = null
                                emptySinceMs = null
                            } else if (!wasEnabled && count == 0) emptySinceMs = SystemClock.uptimeMillis()
                        }
                        null
                    }
                    "onNumClientsChanged" -> {
                        if (!closed) {
                            count = (args?.firstOrNull() as? Int)?.takeIf { it >= 0 }
                            if ((count ?: 0) > 0) sawClient = true
                            if (!enabled || count != 0) emptySinceMs = null
                            else if (emptySinceMs == null) emptySinceMs = SystemClock.uptimeMillis()
                        }
                        null
                    }
                    else -> null
                }
            }
            try {
                register.invoke(wifi, callback, Handler(Looper.getMainLooper()))
            } catch (e: Exception) {
                closed = true
                runCatching { unregister.invoke(wifi, callback) }
                return null
            }
            object : SessionManager.CarHotspotClientWatch {
                override fun reading() = if (closed || !enabled) null else count?.let {
                    SessionManager.CarHotspotClientReading(it, emptySinceMs.takeUnless { sawClient })
                }

                override fun close() {
                    closed = true
                    runCatching { unregister.invoke(wifi, callback) }
                }
            }
        }.getOrNull()
    }
}

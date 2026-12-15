package com.shilapi.xcertplay.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

/**
 * CarLink: logging only. Asks the kernel which local address and interface it would use to reach the
 * iPhone without sending anything: an unbound UDP socket, connect() (a route lookup, no packet), close.
 * The answer is compared with the AirPlay session's own local address. It runs on its own daemon
 * thread, catches every error, and never throws into or delays the session. The line has no addresses.
 *
 * A link-local session address says nothing about the IPv4 route, so ipv4RouteProven is true only
 * for a match on a routable IPv4 session address.
 */
object RouteProbe {
    private const val PROBE_PORT = 9
    @Volatile private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
    }

    fun launch(at: String, peer: InetAddress?, sessionLocal: InetAddress?, log: (String) -> Unit) {
        if (peer == null || peer.isLoopbackAddress || peer.isAnyLocalAddress) return
        runCatching {
            Thread({
                val line = runCatching { probe(at, peer, sessionLocal) }
                    .getOrElse { "route-probe at=$at error=${errorName(it)}" }
                runCatching { log(line) }
            }, "carlink-route-probe").apply {
                isDaemon = true
                start()
            }
        }
    }

    internal fun probe(
        at: String,
        peer: InetAddress,
        sessionLocal: InetAddress?,
        openSocket: () -> DatagramSocket = { DatagramSocket() },
        interfaceName: (InetAddress) -> String? = { NetworkInterface.getByInetAddress(it)?.name },
        activeNetwork: () -> String = { describeActiveNetwork() },
    ): String {
        val reference = sessionLocal ?: peer
        val family = if (reference is Inet6Address) "IPv6" else "IPv4"
        val linkLocal = reference.isLinkLocalAddress
        val active = runCatching { activeNetwork() }.getOrElse { "unknown" }
        val chosen: InetAddress? = try {
            openSocket().use { socket ->
                socket.connect(InetSocketAddress(peer, PROBE_PORT))
                socket.localAddress
            }
        } catch (error: Exception) {
            return format(at, family, linkLocal, null, "error:${errorName(error)}", active)
        }
        val routed = chosen?.takeUnless { it.isAnyLocalAddress }
        val match = when {
            routed == null -> "error:NoRoute"
            sessionLocal == null -> "unknown"
            else -> routed.address.contentEquals(sessionLocal.address).toString()
        }
        val iface = routed?.let { runCatching { interfaceName(it) }.getOrNull() }
        return format(at, family, linkLocal, iface, match, active)
    }

    internal fun format(at: String, family: String, linkLocal: Boolean, iface: String?, match: String, active: String): String {
        val ipv4RouteProven = match == "true" && family == "IPv4" && !linkLocal
        return "route-probe at=$at family=$family linkLocal=$linkLocal iface=${iface ?: "unknown"} match=$match " +
            "ipv4RouteProven=$ipv4RouteProven activeNetwork=$active"
    }

    private fun errorName(error: Throwable): String = error.javaClass.simpleName.ifEmpty { "Exception" }

    private fun describeActiveNetwork(): String {
        val context = appContext ?: return "unknown"
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return "unknown"
        val network = connectivity.activeNetwork ?: return "none"
        val capabilities = connectivity.getNetworkCapabilities(network)
        val type = when {
            capabilities == null -> "unknown"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "OTHER"
        }
        val iface = connectivity.getLinkProperties(network)?.interfaceName ?: "unknown"
        return "$type/$iface"
    }
}

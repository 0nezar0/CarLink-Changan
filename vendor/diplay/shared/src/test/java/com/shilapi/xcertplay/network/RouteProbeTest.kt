package com.shilapi.xcertplay.network

import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteProbeTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val noAddress = Regex("""\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}|::|[0-9a-fA-F]{1,4}:[0-9a-fA-F]{1,4}""")

    private fun probe(sessionLocal: InetAddress?, openSocket: () -> DatagramSocket = { DatagramSocket() }) =
        RouteProbe.probe("tcp-accepted", loopback, sessionLocal, openSocket, { "lo" }, { "WIFI/wlan0" })

    @Test fun theRouteToThePeerLeavesFromTheSessionAddress() {
        assertEquals(
            "route-probe at=tcp-accepted family=IPv4 linkLocal=false iface=lo match=true ipv4RouteProven=true activeNetwork=WIFI/wlan0",
            probe(loopback),
        )
    }

    @Test fun aRouteFromAnotherAddressIsAMismatch() {
        val line = probe(InetAddress.getByName("10.20.30.40"))
        assertTrue(line, line.contains(" match=false ipv4RouteProven=false "))
        assertFalse(line, noAddress.containsMatchIn(line))
    }

    @Test fun aLinkLocalSessionNeverProvesTheIpv4Route() {
        val line = RouteProbe.format("setup", "IPv4", linkLocal = true, iface = "wlan0", match = "true", active = "WIFI/wlan0")
        assertEquals("route-probe at=setup family=IPv4 linkLocal=true iface=wlan0 match=true ipv4RouteProven=false activeNetwork=WIFI/wlan0", line)
        val ipv6 = probe(InetAddress.getByName("fe80::1"))
        assertTrue(ipv6, ipv6.contains("family=IPv6 linkLocal=true"))
        assertTrue(ipv6, ipv6.contains("ipv4RouteProven=false"))
        assertFalse(ipv6, noAddress.containsMatchIn(ipv6))
    }

    @Test fun aSocketErrorIsLoggedByTypeAndNeverThrown() {
        val line = probe(loopback) { throw SocketException("no route") }
        assertEquals(
            "route-probe at=tcp-accepted family=IPv4 linkLocal=false iface=unknown match=error:SocketException ipv4RouteProven=false activeNetwork=WIFI/wlan0",
            line,
        )
    }

    @Test fun launchLogsFromItsOwnThreadAndSurvivesAThrowingLogger() {
        val lines = LinkedBlockingQueue<String>()
        val threads = LinkedBlockingQueue<String>()
        RouteProbe.launch("setup", InetAddress.getByName("192.0.2.1"), InetAddress.getByName("192.0.2.2")) {
            threads.add(Thread.currentThread().name)
            lines.add(it)
        }
        val line = lines.poll(5, TimeUnit.SECONDS)
        assertNotNull(line)
        assertTrue(line, line!!.startsWith("route-probe at=setup "))
        assertFalse(line, noAddress.containsMatchIn(line))
        assertEquals("carlink-route-probe", threads.poll())
        RouteProbe.launch("setup", InetAddress.getByName("192.0.2.1"), null) { throw IllegalStateException("logger") }
        val skipped = LinkedBlockingQueue<String>()
        RouteProbe.launch("setup", null, null) { skipped.add(it) }
        RouteProbe.launch("setup", loopback, loopback) { skipped.add(it) }
        Thread.sleep(500)
        assertNull("no peer or a loopback peer is not probed: ${skipped.peek()}", skipped.peek())
    }
}

package com.shilapi.xcertplay.airplay

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import org.junit.Assert.assertTrue
import org.junit.Test

/** CarLink: the timing counters follow a real loopback exchange and change nothing in it. */
class NtpClockCountersTest {
    @org.junit.Before fun needsIpv6Loopback() {
        org.junit.Assume.assumeTrue("no IPv6 loopback", runCatching {
            java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("::1")).use { true }
        }.getOrDefault(false))
    }

    private val iphone = InetAddress.getByName("::1")

    @Test
    fun countsOurRequestsTheirRepliesTheirRequestsAndOurReplies() {
        val ntp = NtpClock()
        val phone = DatagramSocket(InetSocketAddress(iphone, 0))
        try {
            phone.soTimeout = 3000
            val port = ntp.listen()
            ntp.start(iphone, phone.localPort)
            repeat(2) {
                val request = DatagramPacket(ByteArray(64), 64)
                phone.receive(request)
                val t1 = ByteBuffer.wrap(request.data).getLong(24)
                val response = ByteArray(32)
                response[0] = 0x80.toByte()
                response[1] = 211.toByte()
                ByteBuffer.wrap(response).putLong(8, t1).putLong(16, t1).putLong(24, t1)
                phone.send(DatagramPacket(response, response.size, iphone, port))
            }
            val ask = ByteArray(32)
            ask[0] = 0x80.toByte()
            ask[1] = 210.toByte()
            phone.send(DatagramPacket(ask, ask.size, iphone, port))
            var answered = false
            val deadline = System.currentTimeMillis() + 3000
            while (!answered && System.currentTimeMillis() < deadline) {
                val reply = DatagramPacket(ByteArray(64), 64)
                phone.receive(reply)
                answered = (reply.data[1].toInt() and 0xff) == 211
            }
            Thread.sleep(200)
            val line = ntp.counters.summary("test")
            val values = Regex("""(\w+)=(\S+)""").findAll(line).associate { it.groupValues[1] to it.groupValues[2] }
            assertTrue(line, answered)
            assertTrue(line, values.getValue("requestsSent").toInt() >= 2)
            assertTrue(line, values.getValue("repliesReceived").toInt() == 2)
            assertTrue(line, values.getValue("requestsReceived").toInt() == 1)
            assertTrue(line, values.getValue("repliesSent").toInt() == 1)
            assertTrue(line, values.getValue("sendErrors") == "0")
            assertTrue(line, !Regex("""\d+\.\d+\.\d+\.\d+|::""").containsMatchIn(line))
        } finally {
            ntp.close()
            phone.close()
        }
    }
}

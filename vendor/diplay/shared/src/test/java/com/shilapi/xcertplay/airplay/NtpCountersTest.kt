package com.shilapi.xcertplay.airplay

import java.net.PortUnreachableException
import org.junit.Assert.assertEquals
import org.junit.Test

class NtpCountersTest {
    @Test fun aFreshClockReportsZerosAndNoError() {
        assertEquals(
            "ntp-stats at=teardown requestsSent=0 repliesReceived=0 requestsReceived=0 repliesSent=0 " +
                "sendErrors=0 lastSendError=none uptimeSec=0",
            NtpCounters { 0L }.summary("teardown"),
        )
    }

    @Test fun countsEachDirectionAndTheLastSendErrorType() {
        var now = 5_000_000_000L
        val counters = NtpCounters { now }
        counters.started()
        repeat(3) { counters.requestSent() }
        counters.replyReceived()
        repeat(2) { counters.requestReceived() }
        counters.replySent()
        counters.sendError(java.net.SocketException("x"))
        counters.sendError(PortUnreachableException("y"))
        now += 12_400_000_000L
        assertEquals(
            "ntp-stats at=setup+10s requestsSent=3 repliesReceived=1 requestsReceived=2 repliesSent=1 " +
                "sendErrors=2 lastSendError=PortUnreachableException uptimeSec=12",
            counters.summary("setup+10s"),
        )
    }
}

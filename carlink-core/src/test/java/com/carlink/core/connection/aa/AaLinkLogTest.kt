package com.carlink.core.connection.aa

import com.andrerinas.openheadunit.HostIntegration.EngineEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [AaLinkLog]: the keepalive's lines in the persistent CarLink log. */
class AaLinkLogTest {
    @Test fun firstPingFirstReplyMinuteSummaryAndTheTimeoutsLastMessageAge() {
        assertEquals("Android Auto: first head unit ping sent", AaLinkLog.line(EngineEvent.LINK_PING.name, "event=first-sent"))
        assertEquals("Android Auto: first ping reply from the phone (round trip 38 ms)",
            AaLinkLog.line(EngineEvent.LINK_PING.name, "event=first-reply;rttMs=38"))
        assertEquals("Android Auto pings this session: sent=12 replies=12 max round trip 95 ms",
            AaLinkLog.line(EngineEvent.LINK_PING.name, "event=summary;sent=12;replies=12;maxRttMs=95"))
        assertEquals("Android Auto pings this session: sent=3 replies=0 max round trip none",
            AaLinkLog.line(EngineEvent.LINK_PING.name, "event=summary;sent=3;replies=0;maxRttMs=none"))
        assertEquals("Android Auto read timeout: nothing from the phone for 15000 ms; last message 15001 ms ago, pings unanswered=3",
            AaLinkLog.line(EngineEvent.LINK_READ_TIMEOUT.name, "millis=15000;pingsUnanswered=3;lastMessageAgeMs=15001"))
        assertEquals("Android Auto read timeout: nothing from the phone for 15000 ms; last message never, pings unanswered=0",
            AaLinkLog.line(EngineEvent.LINK_READ_TIMEOUT.name, "millis=15000;pingsUnanswered=0;lastMessageAgeMs=none"))
        assertNull(AaLinkLog.line(EngineEvent.FIRST_VIDEO_FRAME.name, null))
    }
}

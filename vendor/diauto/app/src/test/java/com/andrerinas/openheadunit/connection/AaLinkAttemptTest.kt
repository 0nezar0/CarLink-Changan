package com.andrerinas.openheadunit.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AaLinkAttemptTest {
    @Test fun eachTransportEntryHasItsOwnOrigin() {
        val expected = mapOf(
            AaLinkOrigin.HEAD_UNIT_SERVER to "hu-server-autoconnect",
            AaLinkOrigin.PHONE_INBOUND to "phone-inbound-5288",
            AaLinkOrigin.NEARBY to "nearby",
            AaLinkOrigin.USB to "usb",
            AaLinkOrigin.SELF to "self",
            AaLinkOrigin.MANUAL_TCP to "manual-tcp",
            AaLinkOrigin.UNKNOWN to "unknown",
        )
        assertEquals(AaLinkOrigin.entries.toSet(), expected.keys)
        expected.forEach { (origin, label) ->
            assertTrue(AaLinkAttempt(origin, null, "tcp", 100).detail().startsWith("origin=$label;"))
        }
    }

    @Test fun sessionIsFrozenWhenTheConnectionIsSelected() {
        val hostSession = arrayOf<Int?>(null)
        val early = AaLinkAttempt(AaLinkOrigin.PHONE_INBOUND, hostSession[0], "tcp", 100)
        hostSession[0] = 12
        val commanded = AaLinkAttempt(AaLinkOrigin.HEAD_UNIT_SERVER, hostSession[0], "tcp", 200)
        hostSession[0] = null
        assertEquals("origin=phone-inbound-5288;session=none;transport=tcp;elapsedMs=130", early.liveDetail(230))
        assertEquals("origin=hu-server-autoconnect;session=#s12;transport=tcp;elapsedMs=30", commanded.liveDetail(230))
    }

    @Test fun recentTriggersDoNotChangeTheOriginAndRepeatHandshakesKeepTheSocketHash() {
        val attempt = AaLinkAttempt(AaLinkOrigin.PHONE_INBOUND, null, "tcp", 100)
        assertEquals(
            "origin=phone-inbound-5288;session=none;transport=tcp;connection=@caf;thread=17;" +
                "lastBtPokeMsAgo=5;lastAutoStart=wifi-autostart",
            attempt.startDetail(0xcaf, 17, 105, 100, "wifi-autostart"),
        )
        assertTrue(attempt.startDetail(0xcaf, 23, 110, null, null)
            .endsWith("connection=@caf;thread=23;lastBtPokeMsAgo=none;lastAutoStart=none"))
    }
}

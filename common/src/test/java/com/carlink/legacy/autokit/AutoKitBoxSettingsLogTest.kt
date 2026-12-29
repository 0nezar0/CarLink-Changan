package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10180: the box's settings messages, keys only, with nothing personal in the log.
class AutoKitBoxSettingsLogTest {
    private fun summary(json: String) = AutoKitBoxSettingsLog.summary(json.toByteArray())

    @Test fun numbersAndTypesAreShown() {
        assertEquals("MDLinkType=\"CarPlay\" MDOSVersion=\"18.1\" phase=7 ok=true",
            summary("""{"MDLinkType":"CarPlay","MDOSVersion":"18.1","phase":7,"ok":true}"""))
    }

    @Test fun namesAndAddressesShowOnlyTheirLength() {
        val s = summary("""{"btName":"Nezar iPhone","btMacAddr":"AA:BB:CC:DD:EE:FF","MDModel":"iPhone15,2"}""")
        assertEquals("btName=text(12) btMacAddr=text(17) MDModel=text(10)", s)
        assertFalse(s.contains("Nezar"))
        assertFalse(s.contains("AA:BB"))
    }

    @Test fun personalTextUnderATypeKeyStaysHidden() {
        assertTrue(summary("""{"userType":"a@b.c"}""").contains("userType=text(5)"))
    }

    @Test fun nestedAndEmptyPayloads() {
        assertEquals("box={...} a=1 list=[...]", summary("""{"box":{"a":1},"list":[1]}"""))
        assertEquals("no keys", summary(""))
    }
}

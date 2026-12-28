package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10173: with a box on USB, only automatic wireless starts are skipped.
class SessionManagerBoxTest {
    private fun request(transport: Transport, automatic: Boolean) =
        SessionRequest(Engine.ANDROID_AUTO, transport, "00:11:22:33:44:55", null, automatic = automatic)

    @Test fun automaticWirelessWaitsWhileABoxIsPlugged() {
        assertTrue(boxHoldsAutomatic(request(Transport.WIRELESS, automatic = true), boxAttached = true))
    }

    @Test fun everythingElseIsUnchanged() {
        assertFalse(boxHoldsAutomatic(request(Transport.WIRELESS, automatic = true), boxAttached = false))
        assertFalse(boxHoldsAutomatic(request(Transport.WIRELESS, automatic = false), boxAttached = true)) // the driver's start
        assertFalse(boxHoldsAutomatic(request(Transport.USB, automatic = true), boxAttached = true)) // the AI Box's own USB start
    }
}

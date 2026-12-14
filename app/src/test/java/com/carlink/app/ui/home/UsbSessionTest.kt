package com.carlink.app.ui.home

import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A session on the cable is the one case where Home's Network cell and sheet must not name a wireless path as in use. */
class UsbSessionTest {
    private fun link(stage: LinkStage, transport: Transport?) = LinkState(stage, Engine.CARPLAY, transport, "Sara’s iPhone")

    @Test fun startingSilentAndRunningUsbSessionsCount() {
        listOf(HomeMode.CONNECTING, HomeMode.NOT_ANSWERING, HomeMode.CONNECTED).forEach {
            assertTrue("$it", onUsbSession(it, link(LinkStage.CONNECTED, Transport.USB)))
        }
    }

    @Test fun wirelessSessionsAndIdleHomeDoNot() {
        assertFalse(onUsbSession(HomeMode.CONNECTED, link(LinkStage.CONNECTED, Transport.WIRELESS)))
        assertFalse(onUsbSession(HomeMode.READY_PHONE, LinkState.Idle))
        // Idle on a stereo where wireless cannot start has its own state: nothing "next" to name.
        assertFalse(onUsbSession(HomeMode.CABLE_ONLY, LinkState.Idle))
        // A failed attempt is over, even one that was on the cable.
        assertFalse(onUsbSession(HomeMode.FAILED, link(LinkStage.FAILED, Transport.USB)))
    }
}

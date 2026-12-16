package com.carlink.core.connection.aa

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AaOwnerLinkTest {
    @Test fun onlyAProjectionThatIsUpCountsAsALiveLink() {
        assertTrue(AaOwnerLink.linkUp(AaProtocol.CONNECTION_HANDSHAKE_COMPLETE))
        assertTrue(AaOwnerLink.linkUp(AaProtocol.CONNECTION_TRANSPORT_STARTED))
        listOf(AaProtocol.CONNECTION_DISCONNECTED, AaProtocol.CONNECTION_CONNECTING, AaProtocol.CONNECTION_CONNECTED,
            AaProtocol.CONNECTION_STARTING_TRANSPORT, AaProtocol.CONNECTION_ERROR).forEach { assertFalse(it, AaOwnerLink.linkUp(it)) }
    }
}

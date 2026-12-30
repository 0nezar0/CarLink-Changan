package com.carlink.legacy.autokit

import com.carlink.legacy.autokit.CarPlayBoxLinkSession.Phase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoKitLinkTest {
    @After fun reset() { AutoKitLink.ended(); AutoKitLink.cancel = null }

    @Test fun theDialFollowsTheBoxFromUsbToThePicture() {
        AutoKitLink.step(1)
        assertEquals(1, AutoKitLink.state.step)
        AutoKitLink.phase(Phase.Linked(phoneConnected = false))
        AutoKitLink.boxName("AutoBox-1")
        assertEquals(2, AutoKitLink.state.step)
        AutoKitLink.phoneType(5)
        AutoKitLink.phase(Phase.Linked(phoneConnected = true))
        assertEquals(AutoKitLink.State(3, engine = "Android Auto", boxName = "AutoBox-1"), AutoKitLink.state)
        AutoKitLink.picture(5_000)
        AutoKitLink.phase(Phase.Linked(phoneConnected = true)) // told late
        assertTrue(AutoKitLink.state.connected)
        AutoKitLink.phase(Phase.Linked(phoneConnected = false)) // the phone left, the box stays
        assertFalse(AutoKitLink.state.connected)
        assertEquals(2, AutoKitLink.state.step)
    }

    @Test fun aLatePictureDoesNotReviveAnEndedSession() {
        AutoKitLink.step(1)
        AutoKitLink.ended()
        AutoKitLink.picture(5_000)
        AutoKitLink.phoneType(3)
        assertFalse(AutoKitLink.inSession)
    }

    @Test fun cancelWorksOnlyDuringASession() {
        var cancelled = 0
        AutoKitLink.cancel = { cancelled++ }
        assertFalse(AutoKitLink.cancelSession())
        AutoKitLink.permissionRefused()
        assertTrue(AutoKitLink.cancelSession())
        assertEquals(1, cancelled)
    }
}

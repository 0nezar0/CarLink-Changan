package com.carlink.core.autokit

import com.carlink.core.core.Engine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** CarLink 10168: the box state behind Home's box button and dial. */
class BoxLinkTest {
    @Before fun reset() = BoxLink.resetForTest()
    @After fun clear() = BoxLink.resetForTest()

    @Test fun aPluggedInBoxIsShownAndGoesWhenUnplugged() {
        BoxLink.attached(BoxKind.AUTOKIT)
        assertEquals(BoxKind.AUTOKIT, BoxLink.state.value.kind)
        assertFalse(BoxLink.state.value.inSession)
        BoxLink.detached(BoxKind.AUTOKIT)
        assertNull(BoxLink.state.value.kind)
    }

    @Test fun theStepsFollowTheBoxConnection() {
        BoxLink.attached(BoxKind.AUTOKIT)
        BoxLink.step(BoxKind.AUTOKIT, 1)
        assertTrue(BoxLink.state.value.connecting)
        BoxLink.step(BoxKind.AUTOKIT, 2)
        BoxLink.boxName(BoxKind.AUTOKIT, "AutoKit-1234")
        BoxLink.step(BoxKind.AUTOKIT, 3)
        assertEquals(3, BoxLink.state.value.step)
        assertEquals("AutoKit-1234", BoxLink.state.value.boxName)
        BoxLink.engine(BoxKind.AUTOKIT, BoxLink.engineForPhoneType(5))
        BoxLink.connected(BoxKind.AUTOKIT, now = 1000L)
        val s = BoxLink.state.value
        assertTrue(s.connected); assertFalse(s.connecting)
        assertEquals(4, s.step); assertEquals(1000L, s.connectedAt); assertEquals(Engine.ANDROID_AUTO, s.engine)
    }

    @Test fun theBoxRestartingMidSessionKeepsTheSession() {
        BoxLink.step(BoxKind.AUTOKIT, 2)
        BoxLink.detached(BoxKind.AUTOKIT)
        assertTrue(BoxLink.state.value.inSession)
        BoxLink.ended(BoxKind.AUTOKIT, stillAttached = true)
        assertEquals(BoxKind.AUTOKIT, BoxLink.state.value.kind)
        assertFalse(BoxLink.state.value.inSession)
        BoxLink.step(BoxKind.AUTOKIT, 1)
        BoxLink.ended(BoxKind.AUTOKIT, stillAttached = false)
        assertNull(BoxLink.state.value.kind)
    }

    @Test fun cancelOnlyActsOnARunningBoxSession() {
        var cancelled = 0
        BoxLink.cancel = { cancelled++ }
        BoxLink.attached(BoxKind.AUTOKIT)
        assertFalse(BoxLink.cancelSession())
        BoxLink.step(BoxKind.AUTOKIT, 1)
        assertTrue(BoxLink.cancelSession())
        assertEquals(1, cancelled)
    }

    @Test fun phoneTypesNameTheEngine() {
        assertEquals(Engine.CARPLAY, BoxLink.engineForPhoneType(3))
        assertEquals(Engine.ANDROID_AUTO, BoxLink.engineForPhoneType(5))
        assertNull(BoxLink.engineForPhoneType(null))
        assertNull(BoxLink.engineForPhoneType(7))
    }

    // CarLink 10173: a refused permission is kept for Home until the next attempt; not outside a session.
    @Test fun refusedPermissionShowsUntilTheNextAttempt() {
        BoxLink.permissionRefused(BoxKind.AUTOKIT)
        assertFalse(BoxLink.state.value.permissionRefused)
        BoxLink.attached(BoxKind.AUTOKIT)
        BoxLink.step(BoxKind.AUTOKIT, 1)
        BoxLink.permissionRefused(BoxKind.AUTOKIT)
        assertTrue(BoxLink.state.value.permissionRefused)
        assertTrue(BoxLink.state.value.inSession)
        BoxLink.step(BoxKind.AUTOKIT, 1)
        assertFalse(BoxLink.state.value.permissionRefused)
    }
}

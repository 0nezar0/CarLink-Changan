package com.carlink.core.connection.aa

import com.carlink.core.connection.MemoryOwnerStore
import com.carlink.core.connection.SessionOwners
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Wheel keys from two main processes: the phone gets each press once, and never a key left held. */
class AaKeyGateTest {
    private val store = MemoryOwnerStore()
    private val alive = setOf(100, 200)
    private fun owners(pid: Int) = SessionOwners(store, pid, { 10_000L }, { it in alive })
    private val sent = mutableListOf<String>()
    private val gate = AaKeyGate { store.record.token.ifEmpty { null } }

    @Test fun onePressFromTwoProcessesReachesThePhoneOnce() {
        val owner = owners(100).claimUser("ANDROID_AUTO", "WIRELESS", null)
        gate.load()
        val other = "token-of-the-second-main-process"
        // Both processes heard the wheel and both send the press.
        val fromOwner = gate.press(owner.token) { down -> sent += if (down) "down" else "up" }
        val fromOther = gate.press(other) { down -> sent += if (down) "down" else "up" }
        assertNull(fromOwner)
        assertNotNull(fromOther)
        assertEquals(listOf("down", "up"), sent)
    }

    @Test fun anOwnerChangeRightAfterTheKeyDownStillSendsItsKeyUp() {
        val first = owners(100).claimUser("ANDROID_AUTO", "WIRELESS", null)
        gate.load()
        gate.press(first.token) { down ->
            sent += if (down) "down" else "up"
            // Another process takes the session between the down and the up.
            if (down) { owners(200).claimUser("ANDROID_AUTO", "WIRELESS", null); gate.load() }
        }
        assertEquals(listOf("down", "up"), sent)
        // The next press from the old owner is refused as a whole: no lone down or up.
        assertNotNull(gate.press(first.token) { down -> sent += if (down) "down" else "up" })
        assertEquals(listOf("down", "up"), sent)
    }

    @Test fun aChangeNotYetAnnouncedIsReadBeforeRefusing() {
        owners(100).claimUser("ANDROID_AUTO", "WIRELESS", null)
        gate.load()
        val newer = owners(200).claimUser("ANDROID_AUTO", "WIRELESS", null) // not announced to the engine yet
        assertNull(gate.press(newer.token) { down -> sent += if (down) "down" else "up" })
        assertEquals(listOf("down", "up"), sent)
    }

    @Test fun pressesWithoutATokenOrWithoutAnOwnerAreSent() {
        assertNull(gate.press(null) { sent += "x" })
        gate.load()
        assertNull(gate.press("any") { sent += "y" })
        assertEquals(listOf("x", "x", "y", "y"), sent)
    }
}

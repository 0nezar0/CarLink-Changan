package com.carlink.app.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// CarLink 10173: a phone in accessory mode (wired Android Auto) is not named AI Box on Home.
class AndroidBoxSeenTest {
    @Before fun reset() = AndroidBoxSeen.resetForTest()

    @Test fun phoneInAccessoryModeIsNotTheBox() {
        assertFalse(AndroidBoxSeen.update(emptySet(), 0))
        assertFalse(AndroidBoxSeen.update(setOf(0x2d01), 1_000))
        assertFalse(AndroidBoxSeen.update(setOf(0x2d01), 60_000))
    }

    @Test fun boxKeepsItsNameAfterItsAccessorySwitch() {
        assertTrue(AndroidBoxSeen.update(setOf(0x4ee1), 0))
        assertFalse(AndroidBoxSeen.update(emptySet(), 1_000)) // re-enumerating
        assertTrue(AndroidBoxSeen.update(setOf(0x2d00), 3_000))
        assertTrue(AndroidBoxSeen.update(setOf(0x2d00), 600_000)) // stays the box while plugged in
    }

    @Test fun accessoryLongAfterTheBoxIsAPhone() {
        assertTrue(AndroidBoxSeen.update(setOf(0x4ee1), 0))
        assertFalse(AndroidBoxSeen.update(emptySet(), 1_000))
        assertFalse(AndroidBoxSeen.update(setOf(0x2d01), 1_000 + AndroidBoxSeen.FOLLOW_MS + 1))
    }

    @Test fun unpluggingEndsTheBoxAccessory() {
        AndroidBoxSeen.update(setOf(0x4ee1), 0)
        assertTrue(AndroidBoxSeen.update(setOf(0x2d00), 2_000))
        assertFalse(AndroidBoxSeen.update(emptySet(), 120_000))
        assertFalse(AndroidBoxSeen.update(setOf(0x2d00), 200_000)) // a phone plugged in later
    }
}

package com.carlink.legacy.aibox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LegacyAndroidBoxSeenTest {
    @Before fun reset() = LegacyAndroidBoxSeen.resetForTest()

    @Test fun phoneInAccessoryModeIsNotTheBox() {
        assertFalse(LegacyAndroidBoxSeen.update(emptySet(), 0))
        assertFalse(LegacyAndroidBoxSeen.update(setOf(0x2d01), 1_000))
        assertFalse(LegacyAndroidBoxSeen.update(setOf(0x2d01), 60_000))
    }

    @Test fun boxKeepsItsNameAfterItsAccessorySwitch() {
        assertTrue(LegacyAndroidBoxSeen.update(setOf(0x4ee1), 0))
        assertFalse(LegacyAndroidBoxSeen.update(emptySet(), 1_000)) // re-enumerating
        assertTrue(LegacyAndroidBoxSeen.update(setOf(0x2d00), 3_000))
        assertTrue(LegacyAndroidBoxSeen.update(setOf(0x2d00), 600_000)) // stays the box while plugged in
    }

    @Test fun accessoryLongAfterTheBoxIsAPhone() {
        assertTrue(LegacyAndroidBoxSeen.update(setOf(0x4ee1), 0))
        assertFalse(LegacyAndroidBoxSeen.update(emptySet(), 1_000))
        assertFalse(LegacyAndroidBoxSeen.update(setOf(0x2d01), 1_000 + LegacyAndroidBoxSeen.FOLLOW_MS + 1))
    }

    @Test fun unpluggingEndsTheBoxAccessory() {
        LegacyAndroidBoxSeen.update(setOf(0x4ee1), 0)
        assertTrue(LegacyAndroidBoxSeen.update(setOf(0x2d00), 2_000))
        assertFalse(LegacyAndroidBoxSeen.update(emptySet(), 120_000))
    }
}

package com.carlink.legacy.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LegacySettingsPrefsTest {
    @Test
    fun defaultsMatchModernCarLink() {
        val ctx = RuntimeEnvironment.getApplication()
        assertTrue(LegacySettingsPrefs.autoConnectBluetooth(ctx))
        assertTrue(LegacySettingsPrefs.autoConnectUsb(ctx))
        assertFalse(LegacySettingsPrefs.startOnBoot(ctx))
        assertEquals(LegacySettingsPrefs.METHOD_AUTOMATIC, LegacySettingsPrefs.connectionMethod(ctx))
        assertEquals(LegacySettingsPrefs.PICTURE_AUTO, LegacySettingsPrefs.picture(ctx))
        assertEquals(LegacySettingsPrefs.SIZE_NORMAL, LegacySettingsPrefs.interfaceSize(ctx))
        assertEquals(LegacySettingsPrefs.DAY_NIGHT_AUTO, LegacySettingsPrefs.dayNight(ctx))
        assertFalse(LegacySettingsPrefs.soundThroughCarBluetooth(ctx))
        assertEquals(300, LegacySettingsPrefs.audioDelayMs(ctx))
        assertTrue(LegacySettingsPrefs.resumeMusic(ctx))
        assertEquals(0, LegacySettingsPrefs.mediaLevelDb(ctx))
        assertEquals(0, LegacySettingsPrefs.callLevelDb(ctx))
        assertEquals(0, LegacySettingsPrefs.micGainDb(ctx))
        assertTrue(LegacySettingsPrefs.sendCarLocation(ctx))
        assertFalse(LegacySettingsPrefs.rightHandDrive(ctx))
        assertTrue(LegacySettingsPrefs.androidAutoBack(ctx))
        assertFalse(LegacySettingsPrefs.liteRendering(ctx))
    }
}

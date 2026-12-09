package com.carlink.core.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class BluetoothAudioDefaultMigrationTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val prefs get() = ctx.getSharedPreferences(UnifiedSettingsStore.PREFS, Context.MODE_PRIVATE)

    @Before fun clear() {
        prefs.edit().clear().commit()
    }

    @Test fun missingKeyStaysThroughCarLink() {
        assertFalse(prefs.contains(UnifiedSettingsStore.KEY_SOUND_CAR_BLUETOOTH))
        BluetoothAudioDefaultMigration.apply(ctx)
        assertFalse(UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth)
        // The migration no longer writes the key, so an untouched install is not pinned to anything.
        assertFalse(prefs.contains(UnifiedSettingsStore.KEY_SOUND_CAR_BLUETOOTH))
        assertTrue(prefs.getBoolean(BluetoothAudioDefaultMigration.KEY_APPLIED, false))
        // A later explicit Bluetooth choice is kept.
        UnifiedSettingsStore(ctx).save(UnifiedSettingsStore(ctx).load().copy(soundThroughCarBluetooth = true))
        BluetoothAudioDefaultMigration.apply(ctx)
        assertTrue(UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth)
    }

    @Test fun explicitThroughCarLinkIsKept() {
        prefs.edit().putBoolean(UnifiedSettingsStore.KEY_SOUND_CAR_BLUETOOTH, false).commit()
        BluetoothAudioDefaultMigration.apply(ctx)
        assertFalse(UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth)
        assertTrue(prefs.getBoolean(BluetoothAudioDefaultMigration.KEY_APPLIED, false))
    }

    @Test fun storedBluetoothValueIsKept() {
        prefs.edit().putBoolean(UnifiedSettingsStore.KEY_SOUND_CAR_BLUETOOTH, true).commit()
        BluetoothAudioDefaultMigration.apply(ctx)
        assertTrue(UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth)
    }

    @Test fun freshLoadWithoutTheKeyDefaultsToThroughCarLink() {
        assertFalse(UnifiedSettings().soundThroughCarBluetooth)
        assertFalse(UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth)
    }
}

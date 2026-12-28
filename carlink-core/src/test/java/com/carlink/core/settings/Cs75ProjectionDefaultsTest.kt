package com.carlink.core.settings

import android.app.Application
import android.content.Context
import android.os.Bundle
import com.carlink.core.engine.AndroidAutoSettings
import com.carlink.core.engine.AndroidAutoSettingsProvider
import com.shilapi.xcertplay.AirPlayPersistence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class Cs75ProjectionDefaultsTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val air get() = ctx.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE)
    private val vehicle get() = ctx.getSharedPreferences(CarBrandStore.PREFS, Context.MODE_PRIVATE)

    @Before fun clear() {
        air.edit().clear().commit()
        vehicle.edit().clear().commit()
        ctx.getSharedPreferences("carlink_unified", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun firstCs75SelectionUsesAutomaticWidthAndKeepsHevcOn() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(0, AirPlayPersistence.loadWidthPhysicalMmSetting(ctx))
        assertTrue(air.getBoolean("hevc_enabled", false))
        assertEquals(InterfaceSize.CUSTOM, UnifiedSettingsStore(ctx).load().interfaceSize)
        assertEquals(InterfaceSize.CUSTOM, UnifiedSettingsStore(ctx).load().androidAutoSize)
        assertTrue(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_APPLIED, false))
    }

    @Test fun aLaterExplicitChangeIsNotOverwritten() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        AirPlayPersistence.saveWidthPhysicalMm(ctx, 250)
        HevcChoice.setByUser(ctx, false) // the driver's own Off is the only thing that keeps HEVC off on a CS75 Plus
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        Cs75ProjectionDefaults.applyIfUnset(ctx)
        assertEquals(250, air.getInt("display_width_physical_mm", 0))
        assertFalse(air.getBoolean("hevc_enabled", true))
    }

    @Test fun customInterfaceKeepsAnExistingWidth() {
        UnifiedSettingsStore(ctx).save(UnifiedSettingsStore(ctx).load().copy(interfaceSize = InterfaceSize.CUSTOM))
        AirPlayPersistence.saveWidthPhysicalMm(ctx, 180)
        Cs75ProjectionDefaults.applyIfUnset(ctx)
        assertEquals(180, air.getInt("display_width_physical_mm", 0))
        assertTrue(air.getBoolean("hevc_enabled", false))
        assertEquals(InterfaceSize.CUSTOM, UnifiedSettingsStore(ctx).load().interfaceSize)
    }

    @Test fun genericChanganDoesNotGetTheDefaults() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN)
        assertFalse(air.contains("display_width_physical_mm"))
        assertFalse(air.contains("hevc_enabled"))
        assertFalse(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_APPLIED, false))
    }

    @Test fun migratingASavedChanganAppliesTheDefaultsOnce() {
        vehicle.edit().putString(CarBrandStore.KEY_BRAND, CarBrand.CHANGAN.name).commit()
        assertEquals(CarBrand.CHANGAN_CS75_PLUS, CarBrandStore(ctx).chosen())
        assertEquals(0, AirPlayPersistence.loadWidthPhysicalMmSetting(ctx))
        assertTrue(air.getBoolean("hevc_enabled", false))
    }

    @Test fun anExistingDefaultWidthMigratesToAutomatic() {
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(interfaceSize = InterfaceSize.CUSTOM, androidAutoSize = InterfaceSize.CUSTOM))
        AirPlayPersistence.saveWidthPhysicalMm(ctx, 400)
        vehicle.edit().putBoolean(Cs75ProjectionDefaults.KEY_APPLIED, true).apply()
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(0, AirPlayPersistence.loadWidthPhysicalMmSetting(ctx))
    }

    @Test fun anExistingNonDefaultWidthDoesNotMigrate() {
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(interfaceSize = InterfaceSize.CUSTOM, androidAutoSize = InterfaceSize.CUSTOM))
        AirPlayPersistence.saveWidthPhysicalMm(ctx, 250)
        vehicle.edit().putBoolean(Cs75ProjectionDefaults.KEY_APPLIED, true).apply()
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(250, AirPlayPersistence.loadWidthPhysicalMmSetting(ctx))
    }

    @Test fun legacyDpiMigratesOnceAndSubsequentManualChoicesAreKept() {
        Robolectric.setupContentProvider(AndroidAutoSettingsProvider::class.java, AndroidAutoSettingsProvider.authority(ctx))
        val key = Cs75ProjectionDefaults.AA_DPI_KEY
        fun writeDpi(dpi: Int) = AndroidAutoSettings.write(ctx, Bundle().apply { putInt(key, dpi) })
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(interfaceSize = InterfaceSize.CUSTOM, androidAutoSize = InterfaceSize.CUSTOM))
        vehicle.edit().putBoolean(Cs75ProjectionDefaults.KEY_APPLIED, true).apply()
        writeDpi(200)
        assertEquals(200, AndroidAutoSettings.read(ctx, listOf(key)).getInt(key, -1))

        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(0, AndroidAutoSettings.read(ctx, listOf(key)).getInt(key, -1))
        writeDpi(200)
        CarBrandStore(ctx).chosen()
        assertEquals(200, AndroidAutoSettings.read(ctx, listOf(key)).getInt(key, -1))
    }

    // The status-bar hide default is tested with HideCarStatusBarMode (Phase 3).

    @Test fun cs75TurnsCarStatusBarHideOnOnceWhenUnset() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER, hideMode)
        assertTrue(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_HIDE_BAR_DEFAULT_APPLIED, false))
    }

    @Test fun anExplicitHideChoiceIsKept() {
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(hideCarStatusBarMode = HideCarStatusBarMode.OFF))
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertEquals(HideCarStatusBarMode.OFF, hideMode)
    }

    @Test fun aLaterOffIsNotTurnedBackOn() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(hideCarStatusBarMode = HideCarStatusBarMode.OFF))
        CarBrandStore(ctx).chosen()
        Cs75ProjectionDefaults.applyIfUnset(ctx)
        assertEquals(HideCarStatusBarMode.OFF, hideMode)
    }

    @Test fun anExistingCs75ChoiceWithNoStoredHideModeGetsTheDefaultOnce() {
        vehicle.edit().putString(CarBrandStore.KEY_BRAND, CarBrand.CHANGAN_CS75_PLUS.name)
            .putBoolean(CarBrandStore.KEY_CS75_MIGRATED, true)
            .putBoolean(Cs75ProjectionDefaults.KEY_APPLIED, true).commit()
        assertEquals(CarBrand.CHANGAN_CS75_PLUS, CarBrandStore(ctx).chosen())
        assertEquals(HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER, hideMode)
    }

    @Test fun otherBrandsDoNotGetTheHideDefault() {
        CarBrandStore(ctx).set(CarBrand.OTHER)
        CarBrandStore(ctx).set(CarBrand.CHANGAN)
        assertEquals(HideCarStatusBarMode.OFF, hideMode)
        assertFalse(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_HIDE_BAR_DEFAULT_APPLIED, false))
    }

    private val hideMode get() = UnifiedSettingsStore(ctx).load().hideCarStatusBarMode

    private val soundBluetooth get() = UnifiedSettingsStore(ctx).load().soundThroughCarBluetooth

    @Test fun firstCs75SelectionPlaysSoundThroughCarLink() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        assertFalse(soundBluetooth)
        assertTrue(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_SOUND_CARLINK_DEFAULT_APPLIED, false))
    }

    @Test fun anExistingCs75WithTheOldBluetoothDefaultSwitchesToCarLinkOnce() {
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(soundThroughCarBluetooth = true))
        vehicle.edit().putString(CarBrandStore.KEY_BRAND, CarBrand.CHANGAN_CS75_PLUS.name)
            .putBoolean(CarBrandStore.KEY_CS75_MIGRATED, true)
            .putBoolean(Cs75ProjectionDefaults.KEY_APPLIED, true)
            .putBoolean(Cs75ProjectionDefaults.KEY_HIDE_BAR_DEFAULT_APPLIED, true)
            .putBoolean("cs75_sound_bluetooth_default_applied", true).commit()
        CarBrandStore(ctx).chosen()
        assertFalse(soundBluetooth)
    }

    @Test fun aLaterBluetoothChoiceIsKept() {
        CarBrandStore(ctx).set(CarBrand.CHANGAN_CS75_PLUS)
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(soundThroughCarBluetooth = true))
        CarBrandStore(ctx).chosen()
        Cs75ProjectionDefaults.applyIfUnset(ctx)
        assertTrue(soundBluetooth)
    }

    @Test fun otherBrandsKeepTheirSoundChoice() {
        val store = UnifiedSettingsStore(ctx)
        store.save(store.load().copy(soundThroughCarBluetooth = true))
        CarBrandStore(ctx).set(CarBrand.OTHER)
        CarBrandStore(ctx).set(CarBrand.CHANGAN)
        assertTrue(soundBluetooth)
        assertFalse(vehicle.getBoolean(Cs75ProjectionDefaults.KEY_SOUND_CARLINK_DEFAULT_APPLIED, false))
    }
}

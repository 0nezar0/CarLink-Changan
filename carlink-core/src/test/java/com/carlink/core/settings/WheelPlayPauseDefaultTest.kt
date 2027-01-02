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
class WheelPlayPauseDefaultTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = ctx.getSharedPreferences(UnifiedSettingsStore.PREFS, Context.MODE_PRIVATE)
    private fun store() = UnifiedSettingsStore(ctx)
    private fun brand(brand: CarBrand) = CarBrandStore(ctx).set(brand)

    @Before
    fun clear() {
        prefs.edit().clear().commit()
        ctx.getSharedPreferences(CarBrandStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun unsetChoiceFollowsTheSelectedCarBrand() {
        assertFalse(store().load().wheelKeepsPlayPause)
        for (brand in CarBrand.entries) {
            brand(brand)
            val changan = brand == CarBrand.CHANGAN || brand == CarBrand.CHANGAN_CS75_PLUS
            assertEquals(brand.name, changan, store().load().wheelKeepsPlayPause)
            // Saving other settings must not turn the default into a driver's choice.
            store().save(store().load().copy(showAdvanced = !store().load().showAdvanced))
            assertFalse(brand.name, prefs.contains("wheel_keeps_play_pause"))
        }
        brand(CarBrand.CHANGAN_CS75_PLUS)
        assertTrue(store().load().wheelKeepsPlayPause)
        brand(CarBrand.OTHER)
        assertFalse(store().load().wheelKeepsPlayPause)
    }

    @Test
    fun driverChoiceWinsWhenTheCarBrandChanges() {
        for (choice in listOf(false, true)) {
            brand(CarBrand.CHANGAN_CS75_PLUS)
            store().saveWheelKeepsPlayPause(choice)
            val stale = store().load().copy(wheelKeepsPlayPause = !choice)
            for (brand in listOf(CarBrand.TOYOTA, CarBrand.CHANGAN, CarBrand.OTHER, CarBrand.CHANGAN_CS75_PLUS)) {
                brand(brand)
                store().save(stale)
                assertEquals(choice, store().load().wheelKeepsPlayPause)
            }
        }
    }
}

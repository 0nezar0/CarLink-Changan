package com.shilapi.xcertplay

import android.content.Context
import android.graphics.Bitmap
import com.carlink.legacy.car.CarLinkCarPlayIcon
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [CarLinkAutomaticCarPlayIconTest.Bootstrap::class])
class CarLinkAutomaticCarPlayIconTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun clean() {
        AirPlayPersistence.clearCustomAirPlayIcon(context)
        context.getSharedPreferences("carlink_legacy_settings", Context.MODE_PRIVATE).edit().remove("car_brand").commit()
    }

    @After fun finish() = clean()

    private fun asset(name: String) = context.assets.open("car_brands/$name.png").use { it.readBytes() }
    private fun logo(): ByteArray {
        val original = context.resources.openRawResource(com.shilapi.xcertplay.host.R.raw.carlink_changan_home).use { it.readBytes() }
        return CarLinkCarPlayIcon.fitEncoded(original)
    }

    @Test fun changanDefaultAndExplicitSelectionAdvertiseTheBundledSquareLogo() {
        val logo = logo()
        for (brand in listOf<String?>(null, LegacySettingsPrefs.BRAND_CHANGAN)) {
            if (brand != null) LegacySettingsPrefs.setCarBrand(context, brand)
            val icon = CarLinkCarPlayIcon.automatic(context)!!
            assertArrayEquals(logo, icon.data)
            assertEquals(192, icon.widthPixels)
            assertEquals(192, icon.heightPixels)
        }
        assertNull(AirPlayPersistence.loadCustomAirPlayIconFile(context))
    }

    @Test fun otherCarsAndSavedChoicesDoNotUseTheAutomaticLogo() {
        LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_OTHER)
        assertNull(CarLinkCarPlayIcon.automatic(context))
        LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_CHANGAN)
        val toyota = asset("toyota")
        AirPlayPersistence.saveCustomAirPlayIcon(context, toyota)
        assertNull(CarLinkCarPlayIcon.automatic(context))
        assertArrayEquals(toyota, AirPlayPersistence.loadCustomAirPlayIconBytes(context))
        AirPlayPersistence.clearCustomAirPlayIcon(context)
        assertArrayEquals(logo(), CarLinkCarPlayIcon.automatic(context)!!.data)
    }

    @Test fun nextConnectionAdvertisesTheEffectiveIcon() {
        val host = Robolectric.buildActivity(CarPlayHostActivity::class.java).setup()
        try {
            val activity = host.get()
            CarPlayHostActivity::class.java.getDeclaredField("airPlayIdentity").apply { isAccessible = true }
                .set(activity, AirPlayIdentity.generate())
            fun advertised() = activity.createAirPlayConfig(CarPlayHostActivity.DisplaySize(1920, 720)).icons.single().data
            assertArrayEquals(logo(), advertised())

            LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_OTHER)
            assertArrayEquals(activity.defaultAirPlayIconBytes(), advertised())
            val toyota = asset("toyota")
            AirPlayPersistence.saveCustomAirPlayIcon(context, toyota)
            assertArrayEquals(toyota, advertised())

            LegacySettingsPrefs.setCarBrand(context, LegacySettingsPrefs.BRAND_CHANGAN)
            assertArrayEquals(toyota, advertised())

            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val custom = java.io.ByteArrayOutputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                it.toByteArray()
            }
            bitmap.recycle()
            AirPlayPersistence.saveCustomAirPlayIcon(context, custom)
            assertArrayEquals(custom, advertised())
            AirPlayPersistence.clearCustomAirPlayIcon(context)
            assertArrayEquals(logo(), advertised())
        } finally {
            host.pause().stop().destroy()
        }
    }

    @Implements(DiPlayBootstrap::class, isInAndroidSdk = false)
    class Bootstrap {
        @Implementation fun ensure(context: Context) = Unit
        @Implementation fun deviceId(identity: AirPlayIdentity): String = "02:00:00:00:00:01"
    }
}

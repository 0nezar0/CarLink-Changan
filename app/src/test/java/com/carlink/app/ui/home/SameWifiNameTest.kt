package com.carlink.app.ui.home

import android.app.Application
import com.carlink.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Same Wi-Fi has one name: the picker's. Home's cell, headline sentence and "Usually" line read it too. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class SameWifiNameTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun englishName() = assertEquals("Same Wi-Fi", app.getString(R.string.carlink_settings_method_same_wifi))

    @Test @Config(qualifiers = "ar") fun arabicName() = assertEquals("نفس شبكة Wi-Fi", app.getString(R.string.carlink_settings_method_same_wifi))

    @Test fun theOtherNamesAreGone() {
        listOf("carlink_home_net_same_wifi", "carlink_home_net_same_wifi_named", "carlink_home_path_same_wifi").forEach {
            assertEquals(it, 0, app.resources.getIdentifier(it, "string", app.packageName))
        }
    }
}

package com.carlink.app.ui.home

import android.app.Application
import com.carlink.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The connection picker has one name: Home's Network cell, Home's sheet, the floating panel and
 * Settings › Connection all read carlink_home_network_sheet_title.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class ConnectionTypeNameTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun englishName() = assertEquals("Connection type", app.getString(R.string.carlink_home_network_sheet_title))

    @Test @Config(qualifiers = "ar") fun arabicName() = assertEquals("نوع الاتصال", app.getString(R.string.carlink_home_network_sheet_title))
}

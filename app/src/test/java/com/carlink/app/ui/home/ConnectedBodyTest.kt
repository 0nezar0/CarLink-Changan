package com.carlink.app.ui.home

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Connected Home says the phone once in its sentence: the path is the badge's and the time is the dial's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class ConnectedBodyTest {
    @Test fun thePhonePathTimeTemplateIsGone() {
        val app: Application = RuntimeEnvironment.getApplication()
        assertEquals(0, app.resources.getIdentifier("carlink_home_connected_body", "string", app.packageName))
    }
}

package com.carlink.core.entry

import android.app.Application
import android.content.Intent
import com.carlink.core.autokit.AutoKitRoute
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.settings.CarLinkPreferences
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * CarLink 10193: while the AutoKit screen holds its session, a wake broadcast must leave Home
 * behind the box picture. The receiver logs its decision before it opens Home, so the log shows it
 * without a host.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class SystemEventReceiverBoxSessionTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun setBoxSession(open: Boolean) {
        AutoKitRoute::class.java.getDeclaredField("open").apply { isAccessible = true }.setBoolean(AutoKitRoute, open)
    }

    private fun wake() {
        EventLog.clear()
        CarLinkPreferences(app).startOnBoot = true
        runCatching { SystemEventReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED)) }
    }

    private fun logged(text: String) = EventLog.entries.value.any { it.message.contains(text) }

    @After fun closeBoxSession() = setBoxSession(false)

    @Test fun wakeDuringABoxSessionLeavesHomeBehind() {
        setBoxSession(true)
        wake()
        assertTrue("a box session is running, Home stays behind", logged("a session is running, Home stays behind"))
        assertFalse("Home is not opened over the box picture", logged("on: opening Home"))
    }

    @Test fun wakeWithoutASessionStillOpensHome() {
        setBoxSession(false)
        wake()
        assertTrue("no session: opening Home", logged("on: opening Home"))
    }
}

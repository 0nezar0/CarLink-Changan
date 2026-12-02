package com.carlink.app.switcher

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Settings
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.contract.NavigationBarBackIntent
import com.carlink.app.R
import com.carlink.app.ui.HomeActivity
import com.carlink.core.core.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityService

/**
 * The navigation bar's CarLink icon opens CarLink's launcher screen (Home), as it did before
 * v1.7.15 briefly pointed it at CarLink's Settings. The Android settings button next to it is
 * unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class NavigationBarShortcutTest {
    private val service = Robolectric.buildService(FceBarAccessibilityService::class.java).create().get()

    private fun bar(): LinearLayout =
        LinearLayout(service).also { Cs75NavigationOverlay(service).addNavigationButtons(it) }

    private fun button(label: Int) = bar().let { bar ->
        (0 until bar.childCount).map(bar::getChildAt).single { it.contentDescription == service.getString(label) }
    }

    @Test fun theBarHasTheFiveButtonsInOrder() {
        val bar = bar()
        val labels = (0 until bar.childCount).map { bar.getChildAt(it).contentDescription.toString() }
        assertEquals(
            listOf(R.string.carlink_cs75_nav_back, R.string.carlink_cs75_nav_home, R.string.carlink_cs75_nav_apps,
                R.string.app_name, R.string.carlink_cs75_nav_settings).map(service::getString),
            labels,
        )
    }

    @Test fun backFallsBackWhileAndroidAutoConnectsAndStaysInAndroidAutoOnceReady() {
        // AndroidX's internal broadcast permission is granted by installation on a real device.
        shadowOf(service.application).grantPermissions(
            "${service.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        ProjectionVisibility.installInMainProcess(service.application)
        val mainLooper = shadowOf(Looper.getMainLooper())
        fun announceProjection(visible: Boolean) {
            service.sendBroadcast(Intent("com.carlink.app.action.SWITCHER_PROJECTION")
                .setPackage(service.packageName).putExtra("visible", visible))
            mainLooper.idle()
        }

        var transportReady = false
        var requests = 0
        val engine = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                requests++
                assertTrue("Back should expect a reply from the engine", isOrderedBroadcast)
                if (transportReady) resultCode = Activity.RESULT_OK
            }
        }
        ContextCompat.registerReceiver(
            service, engine, IntentFilter(NavigationBarBackIntent.action), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        try {
            announceProjection(true)
            assertTrue(Engine.ANDROID_AUTO in ProjectionVisibility.front.value.projections)
            val actions = Shadow.extract<ShadowAccessibilityService>(service)
            val back = button(R.string.carlink_cs75_nav_back)
            back.performClick()
            mainLooper.idle()
            assertEquals(1, requests)
            assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), actions.globalActionsPerformed)

            transportReady = true
            back.performClick()
            mainLooper.idle()
            assertEquals(2, requests)
            assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), actions.globalActionsPerformed)
        } finally {
            service.unregisterReceiver(engine)
            announceProjection(false)
        }
    }

    @Test fun theCarLinkIconOpensTheLauncherHome() {
        button(R.string.app_name).performClick()
        val intent = shadowOf(service).nextStartedActivity
        val expected = service.packageManager.getLaunchIntentForPackage(service.packageName)
        assertNotNull(expected)
        assertEquals(expected!!.component, intent.component)
        assertEquals(HomeActivity::class.java.name, intent.component?.className)
        assertNull("launcher Home, not the settings page", intent.getStringExtra("page"))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull("one click, one screen", shadowOf(service).nextStartedActivity)
    }

    @Test fun theAndroidSettingsButtonStillOpensAndroidSettings() {
        button(R.string.carlink_cs75_nav_settings).performClick()
        assertEquals(Settings.ACTION_SETTINGS, shadowOf(service).nextStartedActivity.action)
    }

    @Test fun theDestinationIsThePackageLauncher() {
        val intent = NavigationBarDestinations.carLinkHome(service)
        val expected = service.packageManager.getLaunchIntentForPackage(service.packageName)
        assertNotNull(intent)
        assertEquals(expected?.component, intent!!.component)
        assertNull(intent.getStringExtra("page"))
    }
}

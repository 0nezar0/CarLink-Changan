package com.shilapi.xcertplay

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.carlink.legacy.ui.CarLinkWaitingScreen
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.orchestration.CarPlayStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class CarLinkWaitingScreenTest {
    private fun shown(view: View): List<TextView> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { shown(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** The driver sees CarLink's Home while CarPlay starts, never the engine's own panel; its Cancel ends the attempt. */
    @Test fun theWaitIsCarLinksOwnScreen() {
        val activity = Robolectric.buildActivity(CarPlayHostActivity::class.java).get()
        val root = CarPlayHostActivity::class.java.getDeclaredMethod("buildContentView").apply { isAccessible = true }.invoke(activity) as ViewGroup
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val texts = shown(root)
        val said = texts.map { it.text.toString() }
        assertTrue("$said", activity.getString(R.string.carlink_home_connecting_title, "CarPlay") in said)
        assertTrue("$said", activity.getString(R.string.back_to_diplay) !in said)
        assertTrue("$said", activity.getString(R.string.settings_connect_wireless) !in said)
        // What the engine asks of the driver replaces the general sentence.
        val message = activity.getString(R.string.waiting_for_mfi_coprocessor)
        CarPlayHostActivity::class.java.getDeclaredMethod("setConnectionStage", String::class.java).apply { isAccessible = true }
            .invoke(activity, message)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(message in shown(root).map { it.text.toString() })
        texts.single { it.text.toString() == activity.getString(R.string.carlink_home_cancel) }.performClick()
        assertEquals("disconnect", shadowOf(activity).nextStartedActivity.getStringExtra("page"))
    }

    @Test fun theWaitingScreensConnectionTypeOpensThePicker() {
        val activity = Robolectric.buildActivity(CarPlayHostActivity::class.java).get()
        val root = CarPlayHostActivity::class.java.getDeclaredMethod("buildContentView").apply { isAccessible = true }.invoke(activity) as ViewGroup
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val id = com.shilapi.xcertplay.host.R.string.carlink_home_chip_network
        var tile: android.view.View = shown(root).single { it.text.toString() == activity.getString(id) }
        while (!tile.isClickable) tile = tile.parent as android.view.View
        assertTrue(tile.performClick())
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(dialog != null && dialog.isShowing)
        val content = shown(dialog.window!!.decorView)
        assertTrue(content.any { it.text.toString() == activity.getString(com.shilapi.xcertplay.host.R.string.carlink_home_network_sheet_title) })
        var option: android.view.View = content.single {
            it.text.toString() == activity.getString(com.shilapi.xcertplay.host.R.string.carlink_settings_method_hotspot)
        }
        while (!option.isClickable) option = option.parent as android.view.View
        assertTrue(option.performClick())
        assertEquals(com.carlink.legacy.ui.LegacySettingsPrefs.METHOD_CAR_HOTSPOT,
            com.carlink.legacy.ui.LegacySettingsPrefs.connectionMethod(activity))
        assertEquals(null, shadowOf(activity).nextStartedActivity)
    }

    @Test fun theDialFollowsThePhoneNotTheCarsOwnPreparation() {
        fun step(status: CarPlayStatus, wireless: Boolean = true) = CarLinkWaitingScreen.stepOf(status, wireless)
        assertEquals(listOf(0, 0, 0, 2, 3), listOf(CarPlayStatus.StartingHotspot, CarPlayStatus.AttachingNetwork,
            CarPlayStatus.ConnectingBluetooth, CarPlayStatus.RunningWireless, CarPlayStatus.WirelessActive).map { step(it) })
        assertEquals(2, step(CarPlayStatus.AttachingNetwork, wireless = false))
        assertEquals(null, step(CarPlayStatus.Failed("x")))
    }
}

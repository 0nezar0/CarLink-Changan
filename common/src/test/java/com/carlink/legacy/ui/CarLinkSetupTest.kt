package com.carlink.legacy.ui

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.host.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CarLinkSetupTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var controller: ActivityController<CarLinkLegacyActivity>? = null

    @After fun close() { controller?.pause()?.stop()?.destroy() }

    private fun open(): CarLinkLegacyActivity =
        Robolectric.buildActivity(CarLinkLegacyActivity::class.java, Intent()).also { controller = it }.setup().get()

    private fun screen() = controller!!.get().findViewById<ViewGroup>(android.R.id.content).let { it.getChildAt(it.childCount - 1) } // the one fading in
    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun tap(id: Int) = assertTrue(all(screen()).first {
        it.isClickable && ((it as? TextView)?.text?.toString() == app.getString(id) || it.contentDescription == app.getString(id))
    }.performClick())

    @Test fun aNewInstallBeginsWithTheSetupAndEndsAtHome() {
        open()
        assertTrue(screen() is CarLinkSetupLayout)
        tap(R.string.carlink_setup_welcome_start)
        repeat(4) { tap(R.string.carlink_setup_continue) }
        tap(R.string.carlink_setup_pair_skip)
        tap(R.string.carlink_setup_done_action)
        assertTrue(screen() is CarLinkHomeLayout)
        assertEquals(true, LegacySettingsPrefs.setupDone(app))
    }

    @Test fun skippingItIsRemembered() {
        open()
        tap(R.string.carlink_setup_close)
        assertTrue(screen() is CarLinkHomeLayout)
        close()
        open()
        assertTrue(screen() is CarLinkHomeLayout)
    }

    @Test fun backGoesOneStepBackAndNeverOutOfTheAppMidway() {
        val activity = open()
        tap(R.string.carlink_setup_welcome_start)
        @Suppress("DEPRECATION") activity.onBackPressed()
        assertTrue(all(screen()).any { (it as? TextView)?.text?.toString() == app.getString(R.string.carlink_setup_welcome_title) })
        assertFalse(activity.isFinishing)
    }

    @Test fun anUpdatedAppWithAPhoneIsNotSetUpAgain() {
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:51", "Sara's iPhone")
        open()
        assertTrue(screen() is CarLinkHomeLayout)
    }

    @Test fun allowAllAsksEachItemOnceAndSkipsWhatOldAndroidLacks() {
        val all = CarLinkSetup.items(33).map { (item, names) -> SetupPermission(item, names, false) }
        val asked = LinkedHashSet<SetupItem>()
        val order = generateSequence {
            CarLinkSetup.nextToAllow(all, asked).map { it.item }.takeIf { it.isNotEmpty() }?.also { asked += it }
        }.toList()
        assertEquals(listOf(5, 1, 1, 1), order.map { it.size })
        assertEquals(SetupItem.values().toSet(), asked)
        assertEquals("Android 4.4 allows the rest at installation", listOf(SetupItem.VPN), CarLinkSetup.items(19).map { it.first })
    }
}

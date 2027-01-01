package com.carlink.legacy.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.andrerinas.openheadunit.App
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAndroidBoxSeen
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Home recognises an AI Box in Android mode, and says an Android Auto session runs through it, as modern CarLink does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = App::class, qualifiers = "w1024dp-h600dp-land-mdpi")
class CarLinkAiBoxHomeTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()

    @Before fun reset() = LegacyAndroidBoxSeen.resetForTest()

    @Test fun homeLooksForTheBoxOnlyWhileAiBoxSupportIsOn() {
        LegacyAiBoxMode.setEnabled(c, false)
        assertFalse(LegacyAndroidBoxSeen.pluggedForHome(c))
        LegacyAiBoxMode.setEnabled(c, true)
        assertFalse(LegacyAndroidBoxSeen.pluggedForHome(c)) // nothing on USB
    }

    @Test fun connectingThroughTheBoxSaysSo() {
        val state = CarLinkHomeLayout.State(engineLabel = "Android Auto", connecting = true)
            .withAiBox(c, "AI Box", "0:00")
        assertEquals(c.getString(R.string.carlink_box_connecting_title), state.title)
        assertEquals(c.getString(R.string.carlink_box_body_reaching, "AI Box"), state.body)
    }

    @Test fun connectedThroughTheBoxSaysSoWithTheTime() {
        val state = CarLinkHomeLayout.State(engineLabel = "Android Auto", connected = true)
            .withAiBox(c, "AI Box", "3:07")
        assertEquals(c.getString(R.string.carlink_box_connected_title), state.title)
        assertEquals(c.getString(R.string.carlink_box_connected_body, "Android Auto", "AI Box", "3:07"), state.body)
    }

    @Test fun aPhoneSessionAndTheIdleBoxCardKeepTheirWords() {
        val phone = CarLinkHomeLayout.State(engineLabel = "Android Auto", connecting = true).withAiBox(c, null, "0:00")
        assertNull(phone.title)
        assertNull(phone.body)
        val idle = CarLinkHomeLayout.State(engineLabel = "Android Auto", boxAttachedName = "AI Box").withAiBox(c, "AI Box", "0:00")
        assertNull(idle.title)
        assertNull(idle.body)
    }

    @Test fun homeShowsTheBoxWordsWhileConnecting() {
        val noop = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() {}
            override fun onUsbConnect() {}
            override fun onStartSelf() {}
            override fun onOpenSettings() {}
            override fun onSelectPhoneOrMode() {}
            override fun onOpenNetwork() {}
            override fun onOpenBluetooth() {}
        }
        val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop)
        home.render(CarLinkHomeLayout.State(engineLabel = "Android Auto", connecting = true, boxAttachedName = "AI Box")
            .withAiBox(c, "AI Box", "0:00"))
        val texts = all(home).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.toString(), c.getString(R.string.carlink_box_connecting_title) in texts)
        assertTrue(texts.toString(), c.getString(R.string.carlink_box_body_reaching, "AI Box") in texts)
    }

    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
}

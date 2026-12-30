package com.carlink.legacy.connection

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import com.carlink.legacy.ui.CarLinkLegacyActivity
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.mirroring.PhoneKind
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class PhoneLinkTest {
    private val iap2 = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
    private val androidAuto = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
    private val app = RuntimeEnvironment.getApplication()

    @Test fun `services say which phone it is before its name does`() {
        assertEquals(PhoneKind.ANDROID, PhoneLink.kindOf("iPhone", setOf(androidAuto, iap2), false))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Nezar", setOf(iap2), false))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Nezar", emptySet(), savedIphone = true))
    }

    @Test fun `only a clear name counts`() {
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Sara's iPhone", emptySet(), false))
        assertEquals(PhoneKind.ANDROID, PhoneLink.kindOf("Galaxy S24", emptySet(), false))
        assertNull(PhoneLink.kindOf("Honor", emptySet(), false))
        assertNull(PhoneLink.kindOf(null, emptySet(), false))
    }

    @Test fun `the phone used last goes first`() {
        val a = LinkedPhone("AA", "a", PhoneKind.IPHONE)
        val b = LinkedPhone("BB", "b", PhoneKind.IPHONE)
        val c = LinkedPhone("CC", "c", PhoneKind.ANDROID)
        assertEquals(b, PhoneLink.choose(listOf(c, a, b), PhoneKind.IPHONE, "bb"))
        assertEquals(c, PhoneLink.choose(listOf(a, c), PhoneKind.ANDROID, null))
        assertEquals(c, PhoneLink.choose(listOf(c), PhoneKind.IPHONE, "AA"))
        assertNull(PhoneLink.choose(emptyList(), PhoneKind.IPHONE, "AA"))
    }

    @Test fun `asking a phone for its services does not answer itself`() {
        assertEquals(true, PhoneLinkReceiver.mayAsk("00:11:22:33:44:77", 100_000))
        assertEquals(false, PhoneLinkReceiver.mayAsk("00:11:22:33:44:77", 108_030))
        assertEquals(true, PhoneLinkReceiver.mayAsk("00:11:22:33:44:78", 108_030))
        assertEquals(true, PhoneLinkReceiver.mayAsk("00:11:22:33:44:77", 170_000))
    }

    private fun link(address: String): Intent? {
        val device: BluetoothDevice = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address)
        PhoneLinkReceiver().onReceive(app, Intent(BluetoothDevice.ACTION_ACL_CONNECTED).putExtra(BluetoothDevice.EXTRA_DEVICE, device))
        return shadowOf(app).nextStartedActivity
    }

    @Test fun `a phone that connects opens Home once with its kind`() {
        LegacySettingsPrefs.setAutoConnectBluetooth(app, true)
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:01", "Nezar")
        val opened = link("00:11:22:33:44:01")!!
        assertEquals(CarLinkLegacyActivity::class.java.name, opened.component?.className)
        assertEquals(PhoneKind.IPHONE, PhoneLinkReceiver.take(opened)?.kind)
        assertNull(PhoneLinkReceiver.take(opened))
        assertNull(link("00:11:22:33:44:01"))
    }

    @Test fun `nothing starts when switched off or after the driver disconnected`() {
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:02", "Nezar")
        LegacySettingsPrefs.setAutoConnectBluetooth(app, false)
        assertNull(link("00:11:22:33:44:02"))
        LegacySettingsPrefs.setAutoConnectBluetooth(app, true)
        LegacySettingsPrefs.setAutoConnectPaused(app, true)
        assertNull(link("00:11:22:33:44:02"))
        LegacySettingsPrefs.setAutoConnectPaused(app, false)
        assertEquals(PhoneKind.IPHONE, link("00:11:22:33:44:02")?.let(PhoneLinkReceiver::take)?.kind)
    }

    @Test fun `opening Home without a phone there starts nothing`() {
        LegacySettingsPrefs.setAutoConnectBluetooth(app, true)
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:03", "Nezar")
        val home = org.robolectric.Robolectric.buildActivity(CarLinkLegacyActivity::class.java).setup()
        Thread.sleep(300)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        val started = generateSequence { shadowOf(app).nextStartedActivity }.mapNotNull { it.component?.className }.toList()
        assertEquals(emptyList<String>(), started.filter { "CarPlayHost" in it || "AapProjection" in it })
        home.pause().stop().destroy()
    }
}

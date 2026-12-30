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

    private val objectPush = UUID.fromString("00001105-0000-1000-8000-00805f9b34fb")

    @Test fun `services say which phone it is before its name or memory does`() {
        assertEquals(PhoneKind.ANDROID, PhoneLink.kindOf("iPhone", setOf(androidAuto, iap2), null))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Nezar", setOf(iap2), PhoneKind.ANDROID))
        assertEquals("saved as an iPhone by mistake", PhoneKind.ANDROID, PhoneLink.kindOf("Nezar", setOf(androidAuto), PhoneKind.IPHONE))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Nezar", emptySet(), PhoneKind.IPHONE))
        assertEquals(PhoneKind.ANDROID, PhoneLink.kindOf("Nezar", emptySet(), PhoneKind.ANDROID))
        assertEquals(PhoneKind.ANDROID, PhoneLink.kindOf("Nezar", setOf(objectPush), null))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Nezar iPhone", setOf(objectPush), null))
    }

    @Test fun `only a clear name counts`() {
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("Sara's iPhone", emptySet(), null))
        assertEquals(PhoneKind.IPHONE, PhoneLink.kindOf("آيفون نزار", emptySet(), null))
        for (name in listOf("Galaxy S24", "Honor 90", "Pixel", "SM-G991B", "Redmi Note 13"))
            assertEquals(name, PhoneKind.ANDROID, PhoneLink.kindOf(name, emptySet(), null))
        for (name in listOf("Nezar", "Honorine", null)) assertNull(PhoneLink.kindOf(name, emptySet(), null))
    }

    @Test fun `a phone is remembered as one kind only`() {
        PhoneLink.remember(app, "00:11:22:33:44:51", "Nezar", PhoneKind.IPHONE)
        PhoneLink.remember(app, "00:11:22:33:44:51", "Nezar", PhoneKind.ANDROID)
        assertNull(DiPlayPreferences.phoneAddress(app))
        assertEquals("00:11:22:33:44:51", LegacySettingsPrefs.androidPhoneAddress(app))
        PhoneLink.remember(app, "00:11:22:33:44:51", "Nezar", PhoneKind.IPHONE)
        assertEquals("00:11:22:33:44:51", DiPlayPreferences.phoneAddress(app))
        assertEquals(0, LegacySettingsPrefs.androidPhones(app).size)
    }

    @Test fun `phones once saved as iPhones without any sign of it are asked about again`() {
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:61", "Nezar")
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:62", "Galaxy S24")
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:63", "Sara's iPhone")
        PhoneLink.dropUnprovenIphones(app)
        assertEquals(listOf("00:11:22:33:44:63"), DiPlayPreferences.knownPhones(app).map { it.address })
        DiPlayPreferences.savePhone(app, "00:11:22:33:44:61", "Nezar") // now it is the driver's answer
        PhoneLink.dropUnprovenIphones(app)
        assertEquals(2, DiPlayPreferences.knownPhones(app).size)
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

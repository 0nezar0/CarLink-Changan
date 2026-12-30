package com.carlink.legacy.connection

import android.app.Activity
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.app.UsbAttachedActivity
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.mirroring.PhoneKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What reaches the Android Auto receiver when CarLink starts and stops it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = App::class)
class CarLinkConnectorTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var activity: Activity
    private lateinit var connector: CarLinkConnector

    @Before fun open() {
        App.androidModeEnabled = false
        activity = Robolectric.buildActivity(Activity::class.java).get()
        connector = CarLinkConnector(activity) {}
        LegacySettingsPrefs.setConnectionMethod(app, LegacySettingsPrefs.METHOD_WIFI_DIRECT)
    }

    // The wait is kept for the whole process.
    @After fun close() {
        connector.disconnect()
        App.androidModeEnabled = false
    }

    private fun usb(vendor: Int, product: Int): UsbDevice {
        val files = mock(UsbInterface::class.java)
        `when`(files.interfaceClass).thenReturn(6)
        `when`(files.interfaceSubclass).thenReturn(1)
        `when`(files.interfaceProtocol).thenReturn(1)
        val device = mock(UsbDevice::class.java)
        `when`(device.vendorId).thenReturn(vendor)
        `when`(device.productId).thenReturn(product)
        `when`(device.deviceName).thenReturn("/dev/bus/usb/001/$product")
        `when`(device.interfaceCount).thenReturn(1)
        `when`(device.getInterface(0)).thenReturn(files)
        shadowOf(app.getSystemService(Context.USB_SERVICE) as UsbManager).addOrUpdateUsbDevice(device, true)
        return device
    }

    private fun service() = shadowOf(app).nextStartedService?.action
    private fun opened() = shadowOf(activity).nextStartedActivity

    @Test fun `wireless Android Auto turns the receiver on and waits`() {
        connector.connectAndroidAuto(wireless = true)
        assertTrue(App.androidModeEnabled)
        assertNotNull(App.provide(app))
        assertEquals(AapService.ACTION_START_WIRELESS, service())
        assertTrue(connector.androidAutoWaiting())
        assertTrue(CarLinkConnector.busy(app, PhoneKind.ANDROID))
        assertFalse(CarLinkConnector.busy(app, PhoneKind.IPHONE))
        assertEquals(LegacySettingsPrefs.ENGINE_ANDROID_AUTO, LegacySettingsPrefs.selectedEngine(app))
    }

    @Test fun `ending it on the phone ends the wait and the next start wakes the receiver`() {
        connector.connectAndroidAuto(wireless = true)
        service()
        CarLinkConnector.onEndedOnPhone(app)
        assertFalse(connector.androidAutoWaiting())
        assertFalse(CarLinkConnector.busy(app, PhoneKind.ANDROID))
        assertTrue(LegacySettingsPrefs.autoConnectPaused(app))

        connector.connectAndroidAuto(wireless = true)
        assertEquals(AapService.ACTION_BT_AUTO_START, service())
        assertTrue(connector.androidAutoWaiting())
        assertFalse(LegacySettingsPrefs.autoConnectPaused(app))
    }

    @Test fun `phone ByeBye clears the wait without pausing automatic starts`() {
        connector.connectAndroidAuto(wireless = true)
        service()
        CarLinkConnector.onAndroidAutoDisconnected(app, isUserExit = false, isClean = true)
        assertFalse(connector.androidAutoWaiting())
        assertFalse(CarLinkConnector.busy(app, PhoneKind.ANDROID))
        assertFalse(LegacySettingsPrefs.autoConnectPaused(app))

        connector.connectAndroidAuto(wireless = true)
        assertEquals(AapService.ACTION_START_WIRELESS, service())
        assertTrue(connector.androidAutoWaiting())
    }

    @Test fun `broken link or error clears the wait without pausing automatic starts`() {
        connector.connectAndroidAuto(wireless = true)
        service()
        CarLinkConnector.onAndroidAutoDisconnected(app, isUserExit = false, isClean = false)
        assertFalse(connector.androidAutoWaiting())
        assertFalse(LegacySettingsPrefs.autoConnectPaused(app))

        connector.connectAndroidAuto(wireless = true)
        service()
        CarLinkConnector.onAndroidAutoError()
        assertFalse(connector.androidAutoWaiting())
        assertFalse(LegacySettingsPrefs.autoConnectPaused(app))
    }

    @Test fun `CarLink's own stop is not taken for the phone's`() {
        connector.connectAndroidAuto(wireless = true)
        service()
        connector.disconnect()
        assertEquals(AapService.ACTION_STOP_SERVICE, service())
        LegacySettingsPrefs.setAutoConnectPaused(app, false)
        CarLinkConnector.onEndedOnPhone(app)
        assertFalse(LegacySettingsPrefs.autoConnectPaused(app))
        connector.connectAndroidAuto(wireless = true)
        assertEquals(AapService.ACTION_START_WIRELESS, service())
    }

    @Test fun `a phone on the cable goes to the receiver's USB start and is allowed there`() {
        val phone = usb(0x04e8, 0x6860)
        connector.connectAndroidAuto(wireless = false, device = phone)
        val started = opened()
        assertEquals(UsbAttachedActivity::class.java.name, started.component?.className)
        assertNotNull(started.extras?.get(UsbManager.EXTRA_DEVICE))
        assertEquals(1, Settings(app).allowedDevices.size)
        assertNull(service())
        assertFalse(connector.androidAutoWaiting())
    }

    @Test fun `without a phone on the cable nothing starts`() {
        connector.connectAndroidAuto(wireless = false, mayAsk = false)
        assertNull(opened())
        assertNull(service())
    }

    @Test fun `an AI Box starts over the cable with its own frame rate`() {
        usb(LegacyAiBoxMode.GOOGLE_VENDOR_ID, LegacyAiBoxMode.BOX_PRODUCT_ID)
        LegacyAiBoxMode.setEnabled(app, false)
        connector.connectAiBox()
        assertNull(opened())
        LegacyAiBoxMode.setEnabled(app, true)
        connector.connectAiBox()
        assertEquals(UsbAttachedActivity::class.java.name, opened().component?.className)
        assertEquals(LegacyAiBoxSettings.fps(app), Settings(app).fpsLimit)
    }

    @Test fun `without USB permission the service is told which box to ask for`() {
        connector.startSelf() // turns the receiver on
        service()
        val box = usb(LegacyAiBoxMode.GOOGLE_VENDOR_ID, LegacyAiBoxMode.BOX_PRODUCT_ID)
        shadowOf(app.getSystemService(Context.USB_SERVICE) as UsbManager).addOrUpdateUsbDevice(box, false)
        val screen = Robolectric.buildActivity(UsbAttachedActivity::class.java,
            android.content.Intent().putExtra(UsbManager.EXTRA_DEVICE, box)).create().get()
        val asked = shadowOf(app).nextStartedService
        assertEquals(AapService.ACTION_CHECK_USB, asked?.action)
        assertNotNull(asked?.extras?.get(UsbManager.EXTRA_DEVICE))
        assertTrue(screen.isFinishing)
    }

    @Test fun `Android Auto on this screen starts without a phone`() {
        connector.startSelf()
        assertTrue(App.androidModeEnabled)
        assertEquals(AapService.ACTION_START_SELF_MODE, service())
        assertFalse(connector.androidAutoWaiting())
    }

    @Test fun `a phone found on the cable starts once`() {
        val phone = usb(0x04e8, 0x6860)
        val found = CarLinkConnector.phonesOnCable(app)!!
        assertEquals(listOf(phone), found)
        connector.onCable(found)
        assertEquals(UsbAttachedActivity::class.java.name, opened().component?.className)
        connector.onCable(found)
        assertNull(opened())
    }

    @Test fun `a phone left on the cable does not start after Disconnect, one plugged in again does`() {
        val found = listOf(usb(0x04e8, 0x6860))
        LegacySettingsPrefs.setAutoConnectPaused(app, true)
        connector.onCable(found)
        assertNull(opened())
        connector.onCable(emptyList())
        connector.onCable(found)
        assertNotNull(opened())
    }

    @Test fun `a stale empty cable scan does not evict a phone just reported by USB attach`() {
        val phone = usb(0x04e8, 0x6860)
        val beforeAttach = android.os.SystemClock.elapsedRealtime()
        connector.onUsbAttached(phone)
        assertNotNull(opened())

        // Stale background scan that started before the attach arrives with emptyList().
        connector.onCable(emptyList(), scannedAt = beforeAttach - 1L)
        // Next scan sees the phone: it must still be known and must not start a second time.
        connector.onCable(listOf(phone))
        assertNull(opened())
    }

    @Test fun `an early USB attach does not bypass the first-scan pause guard`() {
        val firstPhone = usb(0x04e8, 0x6860)
        val secondPhone = usb(0x18d1, 0x4ee7)
        LegacySettingsPrefs.setAutoConnectPaused(app, true)
        LegacySettingsPrefs.setAutoConnectUsb(app, false)
        connector.onUsbAttached(firstPhone)
        LegacySettingsPrefs.setAutoConnectUsb(app, true)

        connector.onCable(listOf(firstPhone, secondPhone))
        assertNull(opened())
    }

    @Test fun `a receiver left up by a failed cable start is stopped`() {
        connector.disconnect()
        assertNull(service())
        AapService.running = true
        try {
            connector.disconnect()
            assertEquals(AapService.ACTION_STOP_SERVICE, service())
        } finally {
            AapService.running = false
        }
    }

    @Test fun `Android's own launch for a phone opens a closed CarLink once`() {
        val phone = usb(LegacyAiBoxMode.GOOGLE_VENDOR_ID, LegacyAiBoxMode.BOX_PRODUCT_ID)
        val attach = android.content.Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED).putExtra(UsbManager.EXTRA_DEVICE, phone)
        repeat(2) {
            assertTrue(Robolectric.buildActivity(UsbPhoneAttachedActivity::class.java, attach).create().get().isFinishing)
        }
        val home = shadowOf(app).nextStartedActivity
        assertEquals(com.carlink.legacy.ui.CarLinkLegacyActivity::class.java.name, home?.component?.className)
        assertNotNull(home?.extras?.get(UsbManager.EXTRA_DEVICE))
        assertNull(shadowOf(app).nextStartedActivity)
    }
}

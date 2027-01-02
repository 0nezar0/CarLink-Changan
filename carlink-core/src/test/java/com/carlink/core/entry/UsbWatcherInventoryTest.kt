package com.carlink.core.entry

import android.app.Application
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Looper
import com.carlink.core.connection.Connection
import com.carlink.core.connection.DeviceEnvironment
import com.carlink.core.settings.CarLinkPreferences
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

/** Regression coverage for the existing 10231 watcher; only the USB inventory changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class UsbWatcherInventoryTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val usb get() = shadowOf(app.getSystemService(UsbManager::class.java))
    private lateinit var watcher: UsbWatcher

    private fun device(vendor: Int, product: Int, name: String): UsbDevice =
        ReflectionHelpers.newInstance(UsbDevice::class.java).apply {
            ReflectionHelpers.setField(this, "mName", name)
            ReflectionHelpers.setField(this, "mVendorId", vendor)
            ReflectionHelpers.setField(this, "mProductId", product)
            ReflectionHelpers.setField(this, "mConfigurations", emptyArray<UsbConfiguration>())
            ReflectionHelpers.setField(this, "mInterfaces", emptyArray<UsbInterface>())
        }

    private fun advance(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)

    @Before fun fresh() {
        ReflectionHelpers.setStaticField(Connection::class.java, "instance", null)
        ReflectionHelpers.setStaticField(UsbWatcher::class.java, "instance", null)
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        CarLinkPreferences(app).autoConnectUsb = true
        watcher = UsbWatcher.get(app)
    }

    @After fun stop() = watcher.stop()

    @Test fun latePlugWithoutBroadcastIsRoutedByInventoryPoll() {
        watcher.start()
        advance(60)
        val late = device(0x1a86, 0x7523, "/dev/bus/usb/001/005")
        usb.addOrUpdateUsbDevice(late, true)
        advance(3)
        assertFalse("already routed by the watcher", watcher.claim(late))
    }

    @Test fun temporaryDisappearanceStillKeepsExistingUsbPriorityGrace() {
        val phone = device(0x18d1, 0x2d00, "/dev/bus/usb/001/006")
        usb.addOrUpdateUsbDevice(phone, true)
        watcher.claim(phone) // observe the inventory; do not start an engine
        watcher.start()
        advance(1) // snapshot the present device in the existing immediate boxScan
        assertTrue(DeviceEnvironment.observeUsbPriority(app, true))
        usb.removeUsbDevice(phone)
        advance(10)
        assertTrue("within the existing 20s grace", DeviceEnvironment.observeUsbPriority(app, true))
    }

    @Test fun wirelessIsNotHeldByAnUnplugLongAfterTheExistingGrace() {
        val phone = device(0x18d1, 0x2d00, "/dev/bus/usb/001/007")
        usb.addOrUpdateUsbDevice(phone, true)
        watcher.claim(phone)
        watcher.start()
        advance(1)
        assertTrue(DeviceEnvironment.observeUsbPriority(app, true))
        usb.removeUsbDevice(phone)
        advance(60)
        // No prior query since unplug: periodic inventory observation started the grace.
        assertFalse(DeviceEnvironment.observeUsbPriority(app, true))
    }

    @Test fun stoppedWatcherDoesNotRouteLateUsbInventory() {
        watcher.start()
        advance(1)
        watcher.stop()
        val late = device(0x1a86, 0x7523, "/dev/bus/usb/001/008")
        usb.addOrUpdateUsbDevice(late, true)
        advance(60)
        assertTrue(watcher.claim(late))
    }
}

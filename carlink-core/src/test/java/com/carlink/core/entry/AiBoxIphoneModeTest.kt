package com.carlink.core.entry

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.carlink.core.diagnostics.LogMasking
import com.carlink.core.entry.AiBoxIphoneMode.Evidence
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Telling an AI Box in iPhone mode from an iPhone, by what happened around it on the cable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AiBoxIphoneModeTest {
    /** The boxes exist only in CarLink's own packages ([AiBoxVideoProfile.boxSupport]). */
    private val app = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getPackageName() = "com.carlink.app.hudtest"
        override fun getApplicationContext(): Context = this
    }
    private val usb get() = shadowOf(app.getSystemService(UsbManager::class.java))
    private val android = device(0x18d1, 0x2d00, "/dev/bus/usb/007/008", null)
    private val apple = device(0x05ac, 0x12a8, "/dev/bus/usb/007/009", null)

    // The serial is read through a binder object on newer Android; without one it reads as missing here.
    private fun device(vendor: Int, product: Int, name: String, serial: String?): UsbDevice =
        ReflectionHelpers.newInstance(UsbDevice::class.java).apply {
            ReflectionHelpers.setField(this, "mName", name)
            ReflectionHelpers.setField(this, "mVendorId", vendor)
            ReflectionHelpers.setField(this, "mProductId", product)
            ReflectionHelpers.setField(this, "mSerialNumber", serial)
            ReflectionHelpers.setField(this, "mConfigurations", emptyArray<UsbConfiguration>())
            ReflectionHelpers.setField(this, "mInterfaces", emptyArray<UsbInterface>())
        }

    @Before fun fresh() {
        AiBoxAndroidMode.forgetRemembered(app)
        AiBoxVideoProfile.setEnabled(app, autoKit = false, enabled = true)
        usb.addOrUpdateUsbDevice(apple, true)
    }

    private fun evidence() = AiBoxIphoneMode.evidence(app)

    @Test fun anIphoneThatTookTheBoxsPlaceAtOnceIsTheBox() {
        AiBoxIphoneMode.seen(app, android, left = false, now = 10_000)
        AiBoxIphoneMode.seen(app, apple, left = false, now = 10_925)
        assertEquals(Evidence.KNOWN, evidence())
        AiBoxIphoneMode.seen(app, apple, left = true, now = 20_000)
        assertEquals("no serial: only until it is unplugged", Evidence.NONE, evidence())
    }

    @Test fun aSlowSwapIsTwoDevices() {
        AiBoxIphoneMode.seen(app, android, left = true, now = 10_000)
        AiBoxIphoneMode.seen(app, apple, left = false, now = 12_500)
        assertEquals(Evidence.NONE, evidence())
    }

    @Test fun anAndroidPhoneStillThereIsAnotherDevice() {
        usb.addOrUpdateUsbDevice(android, true)
        AiBoxIphoneMode.seen(app, android, left = false, now = 10_000)
        AiBoxIphoneMode.seen(app, apple, left = false, now = 10_500)
        assertEquals(Evidence.NONE, evidence())
    }

    @Test fun aBoxWithASerialIsRememberedUntilCarPlayWorksOnIt() {
        val boxed = device(0x05ac, 0x12a8, "/dev/bus/usb/007/010", "BOX-SERIAL-1")
        usb.removeUsbDevice(apple)
        usb.addOrUpdateUsbDevice(boxed, true)
        AiBoxIphoneMode.confirmed(app, boxed)
        AiBoxIphoneMode.seen(app, boxed, left = true)
        assertEquals("plugged in again", Evidence.KNOWN, evidence())
        AiBoxIphoneMode.carPlayWorked(app)
        assertEquals(Evidence.NONE, evidence())
    }

    @Test fun aBoxTheDriverNamedBeforeIsOnlyLikely() {
        AiBoxAndroidMode.remember(app, "hash", asBox = true)
        assertEquals(Evidence.LIKELY, evidence())
        AiBoxVideoProfile.setEnabled(app, autoKit = false, enabled = false)
        assertEquals("the switch is off", Evidence.NONE, evidence())
    }

    @Test fun aUsbDevicesOwnTextHidesItsSerialInTheLog() {
        val masked = LogMasking.mask("mProductName=Pixel,mVersion=1.0,mSerialNumber=abcDEF1234,mConfigurations=[")
        assertFalse(masked, "abcDEF1234" in masked)
    }
}

package com.andrerinas.openheadunit.connection

import android.app.Application
import android.hardware.usb.UsbDevice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.util.ReflectionHelpers

@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE)
class UsedAccessoryResetTest {
    private val used = device("/dev/bus/usb/007/003")
    private val plain = device("/dev/bus/usb/007/004")
    private val other = device("/dev/bus/usb/001/002")
    private var bus = listOf(used, other)
    private var resets = 0

    private fun device(name: String): UsbDevice = org.robolectric.shadow.api.Shadow.newInstanceOf(UsbDevice::class.java)
        .also { ReflectionHelpers.setField(it, "mName", name) }

    private fun free(reset: (UsbDevice) -> Boolean): UsbDevice? = runBlocking {
        UsedAccessoryReset({ bus }, { it.deviceName == used.deviceName }) { resets++; reset(it) }.free(used)
    }

    @Test fun aPhoneThatComesBackPlainIsReturnedNotTheOtherOneOnTheBus() {
        assertEquals(plain.deviceName, free { bus = listOf(other, plain); true }?.deviceName)
        assertEquals(1, resets)
    }

    @Test fun aPhoneThatStaysAnAccessoryIsUsedAsItIs() {
        assertEquals(used.deviceName, free { true }?.deviceName)
    }

    @Test fun aPortStillHeldByTheEndedSessionIsTriedAgain() {
        assertEquals(plain.deviceName, free { if (resets < 3) false else { bus = listOf(plain); true } }?.deviceName)
        assertEquals(3, resets)
    }

    @Test fun aPhoneThatIsUnpluggedMeanwhileEndsTheWait() {
        assertNull(free { bus = listOf(other); true })
    }
}

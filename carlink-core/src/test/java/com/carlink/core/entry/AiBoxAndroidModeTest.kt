package com.carlink.core.entry

import android.content.Context
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class AiBoxAndroidModeTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val box4ee1 = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Android", "BOXSERIAL12345")
    private val box2d01 = box4ee1.copy(productId = 0x2d01)
    private val pixel4ee1 = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Pixel 8", "PIXELSERIAL9999")
    private val samsungUsb = AiBoxAndroidMode.UsbDescriptor(0x04e8, 0x6860, "Samsung", "Galaxy", "SAMSERIAL123")
    /** Any Android phone looks like this once Android Auto switched it. */
    private val samsungAccessory = samsungUsb.copy(vendorId = 0x18d1, productId = 0x2d01)
    private val flashDrive = AiBoxAndroidMode.UsbDescriptor(0x0781, 0x5567, "SanDisk", "Cruzer", "FLASH123")
    private val noSerial = box4ee1.copy(serial = null)

    private fun resolve(vararg d: AiBoxAndroidMode.UsbDescriptor, confirmed: Boolean = false, enabled: Boolean = true) =
        AiBoxAndroidMode.resolve(context, d.toList(), aiBoxEnabled = enabled, confirmed = confirmed)
    private val prompt get() = AiBoxAndroidMode.pendingPrompt.value
    private val remembered get() = AiBoxAndroidMode.rememberedCount(context)

    @Before fun clear() {
        AiBoxAndroidMode.forgetRemembered(context)
    }

    @Test fun anUnknownGoogleDeviceIsDirectAndAsksOnce() {
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(box4ee1))
        assertNotNull(prompt)
        AiBoxAndroidMode.dismissPrompt()
        assertNull(prompt)
        assertEquals(0, remembered)
        resolve(box4ee1)
        assertNotNull(prompt)
    }

    @Test fun yesRemembersTheBoxInBothUsbModes() {
        resolve(box4ee1)
        assertTrue(AiBoxAndroidMode.answerPrompt(context, isBox = true))
        assertEquals(1, remembered)
        assertEquals(AiBoxAndroidMode.Identity.REMEMBERED, resolve(box4ee1))
        assertEquals(AiBoxAndroidMode.Identity.REMEMBERED, resolve(box2d01))
        assertNull(prompt)
        val stored = context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).all.toString()
        assertFalse(stored.contains("BOXSERIAL"))
    }

    @Test fun noRemembersThePhoneAndNeverAsksAgain() {
        resolve(pixel4ee1)
        AiBoxAndroidMode.answerPrompt(context, isBox = false)
        assertEquals(AiBoxAndroidMode.Identity.PHONE, resolve(pixel4ee1))
        assertNull(prompt)
        assertEquals(1, remembered)
    }

    @Test fun anAnswerWithoutAQuestionDoesNothing() {
        assertFalse(AiBoxAndroidMode.answerPrompt(context, isBox = true))
        assertEquals(0, remembered)
    }

    @Test fun aPhonePluggedInAfterTheBoxIsNotTheBox() {
        assertEquals(AiBoxAndroidMode.Identity.EXPLICIT, resolve(box4ee1, confirmed = true))
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(samsungAccessory))
        assertNull(prompt)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(pixel4ee1))
        assertEquals(1, remembered)
    }

    @Test fun onlyADeviceWithTheBoxsIdIsRemembered() {
        assertTrue(resolve(flashDrive, confirmed = true).isBox)
        assertTrue(resolve(samsungUsb, confirmed = true).isBox)
        assertEquals(0, remembered)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(samsungUsb))
        assertNull(prompt)
    }

    @Test fun twoPossibleBoxesAreNeitherRememberedNorAskedAbout() {
        AiBoxAndroidMode.remember(context, AiBoxAndroidMode.fingerprint(box4ee1)!!, asBox = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(box4ee1, pixel4ee1))
        assertNull(prompt)
        assertTrue(resolve(box4ee1, pixel4ee1, confirmed = true).isBox)
        assertEquals(1, remembered)
    }

    @Test fun aConfirmedBoxNeedsNoSerialOnAnyAttempt() {
        assertNull(AiBoxAndroidMode.fingerprint(noSerial))
        assertNull(AiBoxAndroidMode.fingerprint(noSerial.copy(serial = "   ")))
        repeat(2) { assertEquals(AiBoxAndroidMode.Identity.EXPLICIT, resolve(noSerial, confirmed = true)) }
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, resolve(noSerial))
        assertNull(prompt)
        assertEquals(0, remembered)
    }

    @Test fun theSessionsOwnDeviceDecidesNotOthersOnUsb() {
        val box = box4ee1.copy(name = "/dev/bus/usb/001/002")
        val phone = samsungUsb.copy(name = "/dev/bus/usb/001/003")
        val drive = flashDrive.copy(name = "/dev/bus/usb/001/004")
        val all = listOf(box, phone, drive)
        assertEquals(listOf(phone), AiBoxAndroidMode.sessionDevices(all, phone.name))
        assertEquals(listOf(box), AiBoxAndroidMode.sessionDevices(all, null))
        // The attach's device went away with the accessory switch.
        assertEquals(listOf(box), AiBoxAndroidMode.sessionDevices(all, "/dev/bus/usb/001/001"))
    }

    @Test fun forgettingAsksAgain() {
        AiBoxAndroidMode.remember(context, AiBoxAndroidMode.fingerprint(box4ee1)!!, asBox = true)
        AiBoxAndroidMode.remember(context, AiBoxAndroidMode.fingerprint(pixel4ee1)!!, asBox = false)
        assertEquals(2, remembered)
        AiBoxAndroidMode.forgetRemembered(context)
        assertEquals(0, remembered)
        resolve(box4ee1)
        assertNotNull(prompt)
    }

    @Test fun theKnownBoxListIsEmptyAndMatchesWhenConfigured() {
        assertTrue(AiBoxAndroidMode.KNOWN_BOX_DESCRIPTORS.isEmpty())
        val rules = listOf(AiBoxAndroidMode.BoxDescriptorRule(manufacturerContains = "Carlinkit"))
        val box = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Carlinkit", "TBox", null)
        assertEquals(AiBoxAndroidMode.Identity.MATCHED,
            AiBoxAndroidMode.resolve(context, listOf(box), aiBoxEnabled = true, rules = rules))
    }

    @Test fun theAiBoxSwitchOffIsAlwaysDirect() {
        AiBoxAndroidMode.remember(context, AiBoxAndroidMode.fingerprint(box4ee1)!!, asBox = true)
        assertFalse(resolve(box4ee1, enabled = false).isBox)
        assertFalse(resolve(box4ee1, enabled = false, confirmed = true).isBox)
        assertNull(prompt)
    }

    @Test fun serialMaskingKeepsAtMostLastFourChars() {
        assertEquals("unreadable", AiBoxAndroidMode.maskSerial(null))
        assertEquals("unreadable", AiBoxAndroidMode.maskSerial("  "))
        assertEquals("***(len=4)", AiBoxAndroidMode.maskSerial("1234"))
        assertEquals("***7889(len=10)", AiBoxAndroidMode.maskSerial("AB34567889"))
        assertTrue(AiBoxAndroidMode.formatUsbIdentity(noSerial, AiBoxAndroidMode.Identity.UNKNOWN).contains("serialEmpty=true"))
        assertTrue(AiBoxAndroidMode.formatUsbIdentity(box4ee1, AiBoxAndroidMode.Identity.REMEMBERED).contains("serialEmpty=false"))
    }
}

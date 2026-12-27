package com.carlink.core.entry

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val box4ee1 = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Android", "BOXSERIAL12345")
    private val box2d01 = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x2d01, "Google", "Android", "BOXSERIAL12345")
    private val pixel4ee1 = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Pixel 8", "PIXELSERIAL9999")
    private val samsungUsb = AiBoxAndroidMode.UsbDescriptor(0x04e8, 0x6860, "Samsung", "Galaxy", "SAMSERIAL123")
    private val noSerial = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Android", null)

    @Before fun clear() {
        AiBoxAndroidMode.forgetRemembered(context)
    }

    @Test fun unrememberedGoogleDevicePromptsAndUsesDirectForThisSession() {
        val id = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, id)
        assertFalse(id.isBox)
        assertNotNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun answeringYesRemembersAsBoxAndNeverPromptsAgain() {
        AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertNotNull(AiBoxAndroidMode.pendingPrompt.value)
        AiBoxAndroidMode.answerPrompt(context, isBox = true)
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
        assertEquals(1, AiBoxAndroidMode.rememberedCount(context))

        val next = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.REMEMBERED, next)
        assertTrue(next.isBox)
        assertNull(AiBoxAndroidMode.pendingPrompt.value)

        // Raw serial is never stored in SharedPreferences.
        val stored = context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE)
            .getStringSet("remembered_box_hashes", emptySet()).orEmpty()
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.none { it.contains("BOXSERIAL") })
    }

    @Test fun answeringNoRemembersAsPhoneStaysDirectAndNeverPromptsAgain() {
        AiBoxAndroidMode.resolve(context, listOf(pixel4ee1), aiBoxEnabled = true)
        assertNotNull(AiBoxAndroidMode.pendingPrompt.value)
        AiBoxAndroidMode.answerPrompt(context, isBox = false)
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
        assertEquals(1, AiBoxAndroidMode.rememberedCount(context))

        val next = AiBoxAndroidMode.resolve(context, listOf(pixel4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.PHONE, next)
        assertFalse(next.isBox)
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun dismissingPromptRemembersNothingAndAsksAgainNextTime() {
        AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        AiBoxAndroidMode.dismissPrompt()
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
        assertEquals(0, AiBoxAndroidMode.rememberedCount(context))

        val next = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, next)
        assertNotNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun forgetRememberedClearsBothBoxAndPhoneAndAsksAgain() {
        AiBoxAndroidMode.rememberDescriptors(context, listOf(box4ee1), asBox = true)
        AiBoxAndroidMode.rememberDescriptors(context, listOf(pixel4ee1), asBox = false)
        assertEquals(2, AiBoxAndroidMode.rememberedCount(context))
        AiBoxAndroidMode.forgetRemembered(context)
        assertEquals(0, AiBoxAndroidMode.rememberedCount(context))
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true))
        assertNotNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun missingSerialOrNonGoogleDeviceDoesNotPromptAndStaysDirect() {
        assertNull(AiBoxAndroidMode.fingerprint(noSerial))
        assertNull(AiBoxAndroidMode.fingerprint(noSerial.copy(serial = "   ")))

        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(noSerial), aiBoxEnabled = true))
        assertNull(AiBoxAndroidMode.pendingPrompt.value)

        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(samsungUsb), aiBoxEnabled = true))
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun explicitBoxButtonRemembersAsBoxWithoutPrompting() {
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit()
            .putBoolean("usb_explicit_box", true).commit()
        val first = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.EXPLICIT, first)
        assertTrue(first.isBox)
        assertNull(AiBoxAndroidMode.pendingPrompt.value)

        val second = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.REMEMBERED, second)
        assertTrue(second.isBox)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(box2d01), aiBoxEnabled = true))
    }

    @Test fun knownBoxListIsEmptyByDefaultAndMatchesWhenConfigured() {
        assertTrue(AiBoxAndroidMode.KNOWN_BOX_DESCRIPTORS.isEmpty())
        val rules = listOf(AiBoxAndroidMode.BoxDescriptorRule(manufacturerContains = "Carlinkit"))
        val box = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Carlinkit", "TBox", null)
        assertEquals(AiBoxAndroidMode.Identity.MATCHED, AiBoxAndroidMode.resolve(context, listOf(box), aiBoxEnabled = true, rules = rules))
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
    }

    @Test fun aiBoxSwitchOffAlwaysUsesDirectWithoutPrompting() {
        AiBoxAndroidMode.rememberDescriptors(context, listOf(box4ee1), asBox = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = false))
        assertNull(AiBoxAndroidMode.pendingPrompt.value)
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

package com.carlink.core.entry

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val noSerial = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Google", "Android", null)

    @Before fun clear() {
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun unknownDeviceOnAutoConnectUsesDirect() {
        val id = AiBoxAndroidMode.resolve(context, listOf(pixel4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, id)
        assertFalse(id.isBox)
    }

    @Test fun rememberThisBoxMatchesAutoConnectButNotADifferentPhone() {
        // First session started via Home box button: explicit, remembers box hash.
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit()
            .putBoolean("usb_explicit_box", true).commit()
        val first = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.EXPLICIT, first)
        assertTrue(first.isBox)

        // Next auto-connect of the same box (no explicit mark): matches remembered SHA-256 hash.
        val second = AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.REMEMBERED, second)
        assertTrue(second.isBox)

        // Raw serial is never stored in SharedPreferences.
        val stored = context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE)
            .getStringSet("remembered_box_hashes", emptySet()).orEmpty()
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.none { it.contains("BOXSERIAL") })

        // A real Pixel phone via USB does not match and stays direct.
        val phone = AiBoxAndroidMode.resolve(context, listOf(pixel4ee1), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, phone)
        assertFalse(phone.isBox)

        // Different PID not yet remembered does not match either unless remembered.
        val unrememberedPid = AiBoxAndroidMode.resolve(context, listOf(box2d01), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, unrememberedPid)
    }

    @Test fun missingSerialIsNeverHashedAndStaysDirectOnAutoConnect() {
        assertNull(AiBoxAndroidMode.fingerprint(noSerial))
        assertNull(AiBoxAndroidMode.fingerprint(noSerial.copy(serial = "   ")))

        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit()
            .putBoolean("usb_explicit_box", true).commit()
        assertEquals(AiBoxAndroidMode.Identity.EXPLICIT, AiBoxAndroidMode.resolve(context, listOf(noSerial), aiBoxEnabled = true))

        // Auto-connect with unreadable serial must stay direct.
        val next = AiBoxAndroidMode.resolve(context, listOf(noSerial), aiBoxEnabled = true)
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, next)
        assertFalse(next.isBox)
    }

    @Test fun knownBoxListIsEmptyByDefaultAndMatchesWhenConfigured() {
        assertTrue(AiBoxAndroidMode.KNOWN_BOX_DESCRIPTORS.isEmpty())
        val rules = listOf(AiBoxAndroidMode.BoxDescriptorRule(manufacturerContains = "Carlinkit"))
        val box = AiBoxAndroidMode.UsbDescriptor(0x18d1, 0x4ee1, "Carlinkit", "TBox", null)
        assertEquals(AiBoxAndroidMode.Identity.MATCHED, AiBoxAndroidMode.resolve(context, listOf(box), aiBoxEnabled = true, rules = rules))
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(pixel4ee1), aiBoxEnabled = true, rules = rules))
    }

    @Test fun aiBoxSwitchOffAlwaysUsesDirect() {
        AiBoxAndroidMode.rememberDescriptors(context, listOf(box4ee1))
        assertEquals(AiBoxAndroidMode.Identity.UNKNOWN, AiBoxAndroidMode.resolve(context, listOf(box4ee1), aiBoxEnabled = false))
    }

    @Test fun serialMaskingKeepsAtMostLastFourChars() {
        assertEquals("unreadable", AiBoxAndroidMode.maskSerial(null))
        assertEquals("unreadable", AiBoxAndroidMode.maskSerial("  "))
        assertEquals("***(len=4)", AiBoxAndroidMode.maskSerial("1234"))
        assertEquals("***7889(len=10)", AiBoxAndroidMode.maskSerial("AB34567889"))
    }
}

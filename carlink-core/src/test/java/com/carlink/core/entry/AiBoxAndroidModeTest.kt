package com.carlink.core.entry

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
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

    @Before fun clear() {
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun accessoryIsBox(): Boolean =
        context.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).getBoolean("usb_accessory_is_box", false)

    @Test fun anAccessoryThatFollowsTheBoxIdIsTheBox() {
        AiBoxAndroidMode.update(context, setOf(AiBoxAndroidMode.BOX), 1_000)
        AiBoxAndroidMode.update(context, setOf(0x2d01), 6_000)
        assertTrue(accessoryIsBox())
        // Still the box later in the same accessory session, e.g. a reconnect after a size change.
        AiBoxAndroidMode.update(context, setOf(0x2d01), 120_000)
        assertTrue(accessoryIsBox())
    }

    @Test fun aPhoneAccessoryWithoutTheBoxIdBeforeItIsNotTheBox() {
        AiBoxAndroidMode.update(context, setOf(0x2d00), 1_000)
        assertFalse(accessoryIsBox())
        AiBoxAndroidMode.update(context, setOf(AiBoxAndroidMode.BOX), 2_000)
        AiBoxAndroidMode.update(context, emptySet(), 3_000)
        AiBoxAndroidMode.update(context, setOf(0x2d00), 3_000 + AiBoxAndroidMode.FOLLOW_MS + 1_000 + 31_000)
        assertFalse(accessoryIsBox())
    }

    @Test fun unpluggingTheAccessoryClearsTheBox() {
        AiBoxAndroidMode.update(context, setOf(AiBoxAndroidMode.BOX), 1_000)
        AiBoxAndroidMode.update(context, setOf(0x2d01), 2_000)
        assertTrue(accessoryIsBox())
        AiBoxAndroidMode.update(context, emptySet(), 3_000)
        assertFalse(accessoryIsBox())
    }
}

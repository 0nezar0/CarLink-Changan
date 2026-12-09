package com.carlink.core.connection

import android.app.Application
import com.carlink.core.core.Engine
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class PathMemoryTest {
    private val memory = PathMemory(RuntimeEnvironment.getApplication())
    private val phone = "AA:BB:CC:DD:EE:FF"

    @Test fun theServerIsForgottenOnlyAfterTwoMissesInARow() {
        memory.remember(Engine.ANDROID_AUTO, phone, WirelessPath.HEADUNIT_SERVER)
        assertFalse(memory.headUnitServerMissed(Engine.ANDROID_AUTO, phone))
        assertEquals(WirelessPath.HEADUNIT_SERVER, memory.lastWorking(Engine.ANDROID_AUTO, phone))
        assertTrue(memory.headUnitServerMissed(Engine.ANDROID_AUTO, phone))
        assertNull(memory.lastWorking(Engine.ANDROID_AUTO, phone))
    }

    @Test fun aConnectionInBetweenStartsTheCountAgain() {
        memory.remember(Engine.ANDROID_AUTO, phone, WirelessPath.HEADUNIT_SERVER)
        assertFalse(memory.headUnitServerMissed(Engine.ANDROID_AUTO, phone))
        memory.remember(Engine.ANDROID_AUTO, phone, WirelessPath.HEADUNIT_SERVER)
        assertFalse(memory.headUnitServerMissed(Engine.ANDROID_AUTO, phone))
        assertEquals(WirelessPath.HEADUNIT_SERVER, memory.lastWorking(Engine.ANDROID_AUTO, phone))
    }

    @Test fun aMissNeverTouchesAnotherPathOrEngine() {
        memory.remember(Engine.ANDROID_AUTO, phone, WirelessPath.WIFI_DIRECT)
        memory.remember(Engine.CARPLAY, phone, WirelessPath.SAME_WIFI)
        repeat(3) { assertFalse(memory.headUnitServerMissed(Engine.ANDROID_AUTO, phone)) }
        assertEquals(WirelessPath.WIFI_DIRECT, memory.lastWorking(Engine.ANDROID_AUTO, phone))
        assertEquals(WirelessPath.SAME_WIFI, memory.lastWorking(Engine.CARPLAY, phone))
    }
}

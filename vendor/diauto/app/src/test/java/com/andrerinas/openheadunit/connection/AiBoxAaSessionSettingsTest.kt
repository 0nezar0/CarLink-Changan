package com.andrerinas.openheadunit.connection

import android.app.Application
import android.content.Context
import android.hardware.usb.UsbDevice
import com.andrerinas.openheadunit.HostIntegration
import com.andrerinas.openheadunit.decoder.AudioDecoder
import com.andrerinas.openheadunit.decoder.VideoDecoder
import com.andrerinas.openheadunit.utils.Settings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.util.ReflectionHelpers
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

// CarLink: exercise the real opened-device settings entry and a real socket replacement.
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE)
class AiBoxAaSessionSettingsTest {
    private fun link(open: Boolean = true) = object : AccessoryConnection {
        override val isSingleMessage = false
        override val isConnected = open
        override fun sendBlocking(buf: ByteArray, length: Int, timeout: Int) = length
        override fun recvBlocking(buf: ByteArray, length: Int, timeout: Int, readFully: Boolean) = 0
        override suspend fun connect() = open
        override fun disconnect() = Unit
    }
    @Suppress("UNCHECKED_CAST")
    private fun markOpened(manager: CommManager, link: AccessoryConnection) {
        ReflectionHelpers.setField(manager, "_connection", link)
        val state = ReflectionHelpers.getField<MutableStateFlow<CommManager.ConnectionState>>(manager, "_connectionState")
        state.value = CommManager.ConnectionState.Connected
    }

    @Test fun onlyExactConfirmedOpenedUsbUsesRuntimeOverridesAndSocketReplacementKeepsDirect() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val settings = Settings(app)
        settings.mediaVolumeOffset = -10
        settings.assistantVolumeOffset = -5
        settings.navigationVolumeOffset = -3
        settings.micInputSource = 2
        settings.micEchoCanceler = true
        settings.nightMode = Settings.NightMode.DAY
        val manager = CommManager(app, settings, AudioDecoder(), VideoDecoder(settings))
        val device = ReflectionHelpers.newInstance(UsbDevice::class.java)
        val otherDevice = ReflectionHelpers.newInstance(UsbDevice::class.java)
        val opened = link()
        val wrong = link()
        val failed = link(false)
        val oldCallback = HostIntegration.aiBoxSessionSettings
        val override = AiBoxAaSessionSettings.Values(mediaOffset = -30, navigationOffset = -15, micSource = 4,
            micEchoCanceler = false, nightMode = 2)
        try {
            HostIntegration.aiBoxSessionSettings = { if (it === device) override else null }
            markOpened(manager, failed)
            manager.applyOpenedAiBoxSettings(device, failed)
            assertNull(AiBoxAaSessionSettings.current)
            markOpened(manager, opened)
            manager.applyOpenedAiBoxSettings(device, wrong)
            manager.applyOpenedAiBoxSettings(otherDevice, opened)
            assertNull(AiBoxAaSessionSettings.current)
            manager.applyOpenedAiBoxSettings(device, opened)
            assertEquals(-30, settings.sessionMediaVolumeOffset)
            assertEquals(-15, settings.sessionAssistantVolumeOffset)
            assertEquals(-15, settings.sessionNavigationVolumeOffset)
            assertEquals(4, settings.sessionMicInputSource)
            assertFalse(settings.sessionMicEchoCanceler)
            assertEquals(Settings.NightMode.NIGHT, settings.sessionNightMode)
            assertEquals(-10, settings.mediaVolumeOffset)
            assertEquals(2, settings.micInputSource)
            assertTrue(settings.micEchoCanceler)
            assertEquals(Settings.NightMode.DAY, settings.nightMode)
            val loopback = InetAddress.getLoopbackAddress()
            ServerSocket(0, 1, loopback).use { server ->
                Socket(loopback, server.localPort).use { car ->
                    server.accept().use {
                        manager.connect(car)
                        assertNull(AiBoxAaSessionSettings.current)
                        assertEquals(-10, settings.sessionMediaVolumeOffset)
                        assertEquals(2, settings.sessionMicInputSource)
                        assertEquals(Settings.NightMode.DAY, settings.sessionNightMode)
                    }
                }
            }
        } finally {
            AiBoxAaSessionSettings.detach(opened)
            HostIntegration.aiBoxSessionSettings = oldCallback
            manager.destroy()
        }
    }

    @Test fun obsoleteCallbacksNeverActivateOrClearTheNewConnection() {
        val first = Any()
        val second = Any()
        var actual = first
        try {
            assertTrue(AiBoxAaSessionSettings.attach(first, AiBoxAaSessionSettings.Values(micSource = 1)) { actual === first })
            actual = second
            assertNull(AiBoxAaSessionSettings.current)
            assertTrue(AiBoxAaSessionSettings.attach(second, AiBoxAaSessionSettings.Values(micSource = 2)) { actual === second })
            assertFalse(AiBoxAaSessionSettings.attach(first, AiBoxAaSessionSettings.Values(micSource = 3)) { actual === first })
            AiBoxAaSessionSettings.detach(first)
            assertEquals(2, AiBoxAaSessionSettings.current?.micSource)
        } finally {
            AiBoxAaSessionSettings.detach(second)
        }
    }
}

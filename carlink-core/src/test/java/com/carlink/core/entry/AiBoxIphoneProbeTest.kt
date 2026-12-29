package com.carlink.core.entry

import android.app.Application
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.os.Parcelable
import com.carlink.core.entry.AiBoxIphoneProbe.Check
import com.carlink.core.entry.AiBoxIphoneProbe.Outcome
import com.carlink.core.entry.AiBoxIphoneProbe.Refusal
import com.carlink.core.entry.AiBoxIphoneProbe.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File

/**
 * When the AI Box check may start, when it stops, and that it only reads. The descriptors are built in
 * memory from the summary of build 10211; nothing here proves how the box behaves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AiBoxIphoneProbeTest {
    @get:Rule val folder = TemporaryFolder()

    // ---- Starting ----------------------------------------------------------------------------------

    @Test fun theRecordedBoxIsReady() {
        assertEquals(Check.Ready(BOX, "05ac:12a8"), decide(box()))
    }

    @Test fun aSessionOrAttemptRefusesFirst() {
        assertEquals(Check.Refused(Refusal.SESSION), decide(box(), busy = true))
    }

    @Test fun autoKitRefusesWhateverItsShape() {
        val autoKit = device("/dev/bus/usb/001/009", 0x1314, 0x1520, configuration(1, iface(0, 0xff, 0xf0, 0, bulk(0x01), bulk(0x81))))
        assertEquals(Check.Refused(Refusal.AUTOKIT), decide(autoKit))
        assertEquals(Check.Refused(Refusal.AUTOKIT), decide(box(), autoKit))
    }

    @Test fun theBoxInAndroidModeIsNotChecked() {
        for (pid in listOf(0x4ee1, 0x2d00, 0x2d01)) assertEquals(Check.Refused(Refusal.NO_DEVICE), decide(android(pid)))
        assertEquals(Check.Refused(Refusal.NO_DEVICE), decide())
    }

    @Test fun anIphoneWithCdcNcmIsNotChecked() {
        val iphone = device("/dev/bus/usb/001/006", 0x05ac, 0x12a8, *initialMode(), configuration(5, mux(), appleEthernet(), iface(3, 0x02, 0x0d, 0)))
        assertEquals(Check.Refused(Refusal.OTHER_SHAPE), decide(iphone))
    }

    @Test fun anotherAppleShapeIsNotChecked() {
        assertEquals(Check.Refused(Refusal.OTHER_SHAPE), decide(device(BOX, 0x05ac, 0x12a8, configuration(1, mux()))))
    }

    @Test fun severalPhonesRefuseAndOtherUsbDevicesDoNot() {
        assertEquals(Check.Refused(Refusal.SEVERAL_DEVICES), decide(box(), box("/dev/bus/usb/001/007")))
        assertEquals(Check.Refused(Refusal.SEVERAL_DEVICES), decide(box(), android(0x4ee1)))
        val serialAdapter = device("/dev/bus/usb/001/008", 0x1a86, 0x7523, configuration(1, iface(0, 0xff, 0x01, 0x02, bulk(0x02), bulk(0x82))))
        assertTrue(decide(box(), serialAdapter) is Check.Ready)
    }

    @Test fun withoutAccessItRefuses() {
        assertEquals(Check.Refused(Refusal.NO_PERMISSION), decide(box(), permission = false))
    }

    /** A real iPhone before its switch can look the same: only the driver's confirmation of this very device starts the check. */
    @Test fun aConfirmationForAnotherEnumerationStartsNothing() {
        val run = Run(listOf(box("/dev/bus/usb/001/011")))
        assertEquals(Outcome.Refused(Refusal.DEVICE_CHANGED), run.start(confirmed = BOX))
        run.assertUntouched()
    }

    @Test fun everyRefusalLeavesTheDeviceUntouched() {
        Run(listOf(box()), busyFrom = 0).let { assertEquals(Outcome.Refused(Refusal.SESSION), it.start()); it.assertUntouched() }
        Run(listOf(box()), permission = false).let { assertEquals(Outcome.Refused(Refusal.NO_PERMISSION), it.start()); it.assertUntouched() }
        Run(listOf(box(), android(0x4ee1))).let { assertEquals(Outcome.Refused(Refusal.SEVERAL_DEVICES), it.start()); it.assertUntouched() }
    }

    // ---- Running -----------------------------------------------------------------------------------

    @Test fun aFullRunReadsTwiceAndCloses() {
        val run = Run(listOf(box()))
        assertEquals(Outcome.Done, run.start())
        assertEquals(listOf("describe", "open", "config", "raw", "config", "close", "system"), run.calls)
        assertTrue(run.log.any { it == "PROVEN configuration 4 is active and stayed the same during the check" })
        assertTrue(run.log.any { it == "PROVEN in the active configuration: usbmux=true appleEthernet=true cdcNcm=false" })
        assertTrue(run.log.none { "PROVEN" in it && "role switch" in it })
        assertEquals("done", run.log.last())
    }

    @Test fun unpluggingStopsItAtEveryStepAndClosesOnlyWhatItOpened() {
        for (after in listOf("describe", "open", "raw", "close")) {
            val run = Run(listOf(box()), unplugAfter = after)
            assertEquals(after, Outcome.Stopped(Stop.UNPLUGGED), run.start())
            assertEquals(after, if ("open" in run.calls) 1 else 0, run.calls.count { it == "close" })
            assertFalse(after, "system" in run.calls)
        }
    }

    @Test fun aSessionStartingStopsIt() {
        for (from in 1..5) {
            val run = Run(listOf(box()), busyFrom = from)
            assertEquals("busy from look $from", Outcome.Stopped(Stop.SESSION_STARTED), run.start())
            assertEquals(run.calls.count { it == "open" }, run.calls.count { it == "close" })
        }
    }

    @Test fun leavingTheScreenStopsIt() {
        val run = Run(listOf(box()), left = true)
        assertEquals(Outcome.Stopped(Stop.LEFT_SCREEN), run.start())
        assertFalse("open" in run.calls)
    }

    @Test fun aDeviceThatDoesNotOpenIsReported() {
        val run = Run(listOf(box()), opens = false)
        assertEquals(Outcome.OpenFailed, run.start())
        assertEquals(listOf("describe", "open"), run.calls)
    }

    @Test fun aThrowingReadStillCloses() {
        val run = Run(listOf(box()), config = { error("gone") })
        assertEquals(Outcome.Done, run.start())
        assertEquals(1, run.calls.count { it == "close" })
        assertTrue(run.log.any { it.startsWith("NOT PROVEN active configuration") })
    }

    @Test fun aRefusalAndATimeoutAreToldApart() {
        assertTrue("at once" in AiBoxIphoneProbe.failure(3))
        assertTrue("time limit" in AiBoxIphoneProbe.failure(AiBoxIphoneProbe.REQUEST_TIMEOUT_MS.toLong()))
    }

    // ---- Read only ---------------------------------------------------------------------------------

    /** The only transfer in these files is GET_CONFIGURATION, and none of the calls that change something is there. */
    @Test fun theSourceHasNoCallThatChangesTheDevice() {
        val dir = File("src/main/java/com/carlink/core/entry")
        val code = listOf("AiBoxIphoneProbe.kt", "UsbRoleFacts.kt").joinToString("\n") { name ->
            File(dir, name).readText().replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("//.*"), "")
        }
        for (call in listOf("claimInterface", "releaseInterface", "setConfiguration", "setInterface", "bulkTransfer", "UsbRequest", "requestPermission",
            "UsbNative", "UsbReset", "IphoneUsbHost", "resetDevice", "writeText", "outputStream", "ProcessBuilder", "getRuntime", "startService", "sendBroadcast", "getMethod")) {
            assertFalse(call, call in code)
        }
        assertEquals(listOf("controlTransfer(0x80, 0x08, 0, 0, value, value.size, REQUEST_TIMEOUT_MS)"),
            Regex("controlTransfer\\([^)]*\\)").findAll(code).map { it.value }.toList())
    }

    // ---- The log -----------------------------------------------------------------------------------

    @Test fun longDescriptorsAreCut() {
        val lines = AiBoxIphoneProbe.hex(ByteArray(4_000) { 0x12 })
        assertEquals("raw descriptors: 4000 bytes, first 1500 shown", lines.first())
        assertEquals(16, lines.size)
        assertEquals(listOf("raw descriptors: unavailable"), AiBoxIphoneProbe.hex(null))
    }

    @Test fun theLogsPrivacyFiltersLeaveTheDescriptors() {
        val lines = AiBoxIphoneProbe.hex(ByteArray(385) { (it * 37).toByte() })
        for (line in lines) {
            assertEquals(line, com.carlink.core.diagnostics.LogcatRedaction.numbers(line))
            assertEquals(line, com.carlink.core.diagnostics.LogMasking.mask(line))
        }
        val shown = lines.drop(1).joinToString("") { it.substringAfter(": ").replace(" ", "") }
        assertEquals(385 * 2, shown.length)
    }

    @Test fun allwinnerFoldersAreNamedAndNeverRead() {
        val sys = folder.newFolder("sys")
        File(sys, "devices/soc/usbc0").mkdirs()
        File(sys, "devices/soc/usbc0/otg_role").writeText("SECRET_ROLE")
        File(sys, "devices/soc/usbc0/usb_device").writeText("SWITCHED")
        File(sys, "class/usb_role/port-role-switch").mkdirs()
        File(sys, "class/usb_role/port-role-switch/role").writeText("host\n")
        val text = UsbRoleFacts.roles(sys).joinToString("\n")
        assertTrue(text, "port-role-switch role=host" in text)
        assertTrue(text, "devices/soc/usbc0 otg_role=present, not read" in text)
        assertFalse(text, "SECRET_ROLE" in text || "SWITCHED" in text)
        assertTrue(text, "NOT CHECKABLE whether the port can keep powering" in text)
    }

    @Test fun theKernelsViewHasNoSerial() {
        val sys = folder.newFolder("sys2")
        val dir = File(sys, "bus/usb/devices/1-1").apply { mkdirs() }
        mapOf("busnum" to "1", "devnum" to "5", "bConfigurationValue" to "4", "speed" to "480", "serial" to "ABC123").forEach { (n, v) -> File(dir, n).writeText("$v\n") }
        File(sys, "bus/usb/devices/1-1:4.1").apply { mkdirs() }.let { File(it, "bAlternateSetting").writeText(" 0\n") }
        assertEquals(listOf("kernel's view of the device: configuration=4 speed=480 interfaces=[4.1 alt=0 driver=none]"), UsbRoleFacts.usbDevice(BOX, sys))
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    private inner class Run(
        private var devices: List<UsbDevice>,
        private val permission: Boolean = true,
        private val busyFrom: Int = Int.MAX_VALUE,
        private val left: Boolean = false,
        private val opens: Boolean = true,
        private val unplugAfter: String? = null,
        private val config: () -> Int? = { 4 },
    ) {
        val calls = mutableListOf<String>()
        val log = mutableListOf<String>()
        private var looks = 0

        private fun call(name: String) { calls += name; if (name == unplugAfter) devices = emptyList() }

        fun start(confirmed: String = BOX): Outcome = AiBoxIphoneProbe.run(
            confirmed,
            devices = { devices },
            busy = { looks++ >= busyFrom },
            permission = { permission },
            left = { left },
            open = { call("open"); if (opens) link else null },
            describe = { call("describe") },
            system = { call("system"); emptyList() },
            log = { log += it },
            clock = { 0L },
        )

        fun assertUntouched() = assertEquals(emptyList<String>(), calls)

        private val link = object : AiBoxIphoneProbe.Link {
            override fun activeConfiguration(): Int? { call("config"); return config() }
            override fun rawDescriptors(): ByteArray { call("raw"); return byteArrayOf(0x12, 0x01) }
            override fun close() { call("close") }
        }
    }

    private fun decide(vararg devices: UsbDevice, busy: Boolean = false, permission: Boolean = true) =
        AiBoxIphoneProbe.decide(devices.toList(), busy) { permission }

    private fun box(name: String = BOX) = device(name, 0x05ac, 0x12a8, *initialMode())
    private fun initialMode() = arrayOf(
        configuration(1, iface(0, 0x06, 0x01, 0x01, bulk(0x01), bulk(0x81))),
        configuration(2, iface(0, 0x01, 0x01, 0x00)),
        configuration(3, iface(0, 0x06, 0x01, 0x01, bulk(0x01), bulk(0x81)), mux()),
        configuration(4, iface(0, 0x06, 0x01, 0x01, bulk(0x01), bulk(0x81)), mux(), appleEthernet()),
    )
    private fun android(pid: Int) = device("/dev/bus/usb/001/010", 0x18d1, pid, configuration(1, iface(0, 0x06, 0x01, 0x01, bulk(0x01), bulk(0x81))))
    private fun mux() = iface(1, 0xff, 0xfe, 0x02, bulk(0x04), bulk(0x85))
    private fun appleEthernet() = iface(2, 0xff, 0xfd, 0x01)

    private fun int(v: Int) = ClassParameter.from(Int::class.javaPrimitiveType, v)
    private fun text(v: String?) = ClassParameter.from(String::class.java, v)

    private fun device(name: String, vendor: Int, product: Int, vararg configurations: UsbConfiguration): UsbDevice =
        ReflectionHelpers.newInstance(UsbDevice::class.java).apply {
            ReflectionHelpers.setField(this, "mName", name)
            ReflectionHelpers.setField(this, "mVendorId", vendor)
            ReflectionHelpers.setField(this, "mProductId", product)
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setConfigurations",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*configurations)))
        }

    private fun configuration(id: Int, vararg interfaces: UsbInterface): UsbConfiguration =
        ReflectionHelpers.callConstructor(UsbConfiguration::class.java, int(id), text(null), int(0), int(250)).apply {
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setInterfaces",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*interfaces)))
        }

    private fun iface(id: Int, cls: Int, subclass: Int, protocol: Int, vararg endpoints: UsbEndpoint): UsbInterface =
        ReflectionHelpers.callConstructor(UsbInterface::class.java, int(id), int(0), text(null), int(cls), int(subclass), int(protocol)).apply {
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setEndpoints",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*endpoints)))
        }

    private fun bulk(address: Int): UsbEndpoint =
        ReflectionHelpers.callConstructor(UsbEndpoint::class.java, int(address), int(2), int(512), int(0))

    private companion object { const val BOX = "/dev/bus/usb/001/005" }
}

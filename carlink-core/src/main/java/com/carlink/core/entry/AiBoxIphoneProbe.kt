package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.carlink.core.autokit.AutoKitIdentity
import com.carlink.core.autokit.AutoKitRoute
import com.carlink.core.autokit.BoxLink
import com.carlink.core.connection.Connection
import com.carlink.core.connection.SessionState
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.PhoneClassifier
import com.carlink.core.diagnostics.EventLog
import com.shilapi.xcertplay.transport.IphoneCarPlayConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Diagnostics › AI Box in iPhone mode: a read-only look at a box that shows itself as an iPhone (05ac),
 * written to [EventLog] so the shared log carries it. Runs only from the driver's button, after the
 * driver confirmed that this device is the box; nothing starts it by itself. The driver's word is remembered
 * ([AiBoxIphoneMode]), for the advice when CarPlay does not start.
 *
 * What reaches the device is the standard GET_CONFIGURATION request, twice. No vendor request is sent
 * (not 0x45, 0x51, 0x52 or 0x53), no interface is claimed, no configuration or alternate setting is
 * selected, nothing is reset, and USB access is used only when it was already granted, never asked for.
 * [Link] offers nothing else, and AiBoxIphoneProbeTest checks this file for the calls that would.
 */
object AiBoxIphoneProbe {
    const val TAG = "AIBox-Diag"
    const val REQUEST_TIMEOUT_MS = 500
    private const val SYSTEM_TIMEOUT_MS = 2_000L
    private const val HEX_BYTES_PER_LINE = 100
    /** The log's privacy filters take 24 hex digits or more in a row for an identifier and hide them. */
    private const val HEX_BYTES_PER_GROUP = 8
    private const val MAX_RAW_BYTES = 1_500

    /** Why the check did not start. */
    enum class Refusal { SESSION, AUTOKIT, NO_DEVICE, SEVERAL_DEVICES, OTHER_SHAPE, NO_PERMISSION, DEVICE_CHANGED }

    /** Why a started check ended early. */
    enum class Stop { UNPLUGGED, SESSION_STARTED, LEFT_SCREEN }

    sealed interface Check {
        /** [deviceName] is this enumeration of the device; the driver's confirmation holds for it alone. */
        data class Ready(val deviceName: String, val vidPid: String) : Check
        data class Refused(val reason: Refusal) : Check
    }

    sealed interface Outcome {
        data object Done : Outcome
        data class Refused(val reason: Refusal) : Outcome
        data class Stopped(val reason: Stop) : Outcome
        data object OpenFailed : Outcome
    }

    /** What the check may do with an opened device: read, and close what it opened. */
    internal interface Link {
        /** The one byte answer of GET_CONFIGURATION, or null when the transfer failed. */
        fun activeConfiguration(): Int?
        /** The descriptors the kernel already holds; no request to the device. */
        fun rawDescriptors(): ByteArray?
        fun close()
    }

    /** Whether the check could run now, before the driver is asked to confirm. */
    fun check(context: Context): Check = decide(devices(context), busy(context)) { hasPermission(context, it) }

    /** Runs the check on the device the driver confirmed ([Check.Ready.deviceName]). */
    suspend fun run(context: Context, confirmedDeviceName: String): Outcome {
        val app = context.applicationContext
        val job = currentCoroutineContext().job
        return withContext(Dispatchers.IO) {
            run(
                confirmedDeviceName,
                devices = { devices(app) },
                busy = { busy(app) },
                permission = { hasPermission(app, it) },
                left = { !job.isActive },
                open = { open(app, it) },
                describe = {
                    AiBoxIphoneMode.confirmed(app, it)
                    AiBoxUsbTrace.record(app, it, "iphone-diag", AiBoxUsbTrace.classify(app, it))
                },
                system = { device -> limited { UsbRoleFacts.usbDevice(device.deviceName) + UsbRoleFacts.report(app) } },
                log = { EventLog.add(TAG, it) },
            )
        }
    }

    /** The rules for starting, in the order the driver can act on them. */
    internal fun decide(devices: List<UsbDevice>, busy: Boolean, permission: (UsbDevice) -> Boolean): Check {
        if (busy) return Check.Refused(Refusal.SESSION)
        if (devices.any { runCatching { AutoKitIdentity.matches(it) }.getOrDefault(false) || it.vendorId == AUTOKIT_VENDOR_ID })
            return Check.Refused(Refusal.AUTOKIT)
        val phones = devices.filter { PhoneClassifier.classifyUsb(UsbRouterActivity.describe(it)) != PhoneKind.UNKNOWN }
        val apple = devices.filter { it.vendorId == PhoneClassifier.APPLE_VENDOR_ID }
        if (apple.isEmpty()) return Check.Refused(Refusal.NO_DEVICE)
        if ((phones + apple).distinctBy { it.deviceName }.size > 1) return Check.Refused(Refusal.SEVERAL_DEVICES)
        val device = apple.single()
        if (!Shape.of(device).isTheBoxAsRecorded) return Check.Refused(Refusal.OTHER_SHAPE)
        if (!permission(device)) return Check.Refused(Refusal.NO_PERMISSION)
        return Check.Ready(device.deviceName, vidPid(device))
    }

    /**
     * How the device describes itself. The box was recorded (build 10211) with USBMUX and Apple Ethernet
     * and without CDC NCM. An iPhone before its CarPlay switch can look the same, so this only rules
     * devices out; that it is the box is the driver's word.
     */
    internal data class Shape(val configurations: Int, val usbMuxBulk: Set<Int>, val appleEthernet: Set<Int>, val cdcNcm: Set<Int>) {
        val isTheBoxAsRecorded: Boolean get() = cdcNcm.isEmpty() && (usbMuxBulk intersect appleEthernet).isNotEmpty()

        companion object {
            fun of(device: UsbDevice): Shape = runCatching {
                val configs = (0 until device.configurationCount).map(device::getConfiguration)
                fun ids(test: (UsbConfiguration) -> Boolean) = configs.filter(test).map { it.id }.toSet()
                Shape(
                    configs.size,
                    ids { c -> IphoneCarPlayConfiguration.usbMuxInterface(c)?.let { IphoneCarPlayConfiguration.usbMuxEndpoints(it) != null } == true },
                    ids { c -> interfaces(c).any { it.interfaceClass == 0xff && it.interfaceSubclass == 0xfd && it.interfaceProtocol == 0x01 } },
                    ids { c -> interfaces(c).any { it.interfaceClass == 0x02 && it.interfaceSubclass == 0x0d } },
                )
            }.getOrDefault(Shape(0, emptySet(), emptySet(), emptySet()))

            private fun interfaces(c: UsbConfiguration): List<UsbInterface> = (0 until c.interfaceCount).map(c::getInterface)
        }
    }

    internal fun run(
        confirmedDeviceName: String,
        devices: () -> List<UsbDevice>,
        busy: () -> Boolean,
        permission: (UsbDevice) -> Boolean,
        left: () -> Boolean,
        open: (UsbDevice) -> Link?,
        describe: (UsbDevice) -> Unit,
        system: (UsbDevice) -> List<String>,
        log: (String) -> Unit,
        clock: () -> Long = SystemClock::elapsedRealtime,
    ): Outcome {
        val now = devices()
        val ready = when (val check = decide(now, busy(), permission)) {
            is Check.Refused -> { log("not started: ${check.reason}"); return Outcome.Refused(check.reason) }
            is Check.Ready -> check
        }
        // Plugged in again since the driver confirmed: that may be another device.
        if (ready.deviceName != confirmedDeviceName) {
            log("not started: ${Refusal.DEVICE_CHANGED}")
            return Outcome.Refused(Refusal.DEVICE_CHANGED)
        }
        val device = now.first { it.deviceName == ready.deviceName }
        fun stop(): Stop? = when {
            left() -> Stop.LEFT_SCREEN
            devices().none { it.deviceName == device.deviceName && it.vendorId == device.vendorId && it.productId == device.productId } -> Stop.UNPLUGGED
            busy() -> Stop.SESSION_STARTED
            else -> null
        }
        fun stopped(why: Stop): Outcome { log("stopped: $why"); return Outcome.Stopped(why) }

        log("start vidpid=${ready.vidPid} identity=confirmed-by-driver permission=already-granted (read only: no vendor request, no claim, no configuration change)")
        describe(device)
        val shape = Shape.of(device)
        log("PROVEN shape: configurations=${shape.configurations} usbmuxBulkIn=${shape.usbMuxBulk} appleEthernetIn=${shape.appleEthernet} cdcNcmIn=${shape.cdcNcm}")
        stop()?.let { return stopped(it) }

        val openedAt = clock()
        val link = open(device)
        if (link == null) {
            log("open failed after ${clock() - openedAt} ms although access is granted")
            return Outcome.OpenFailed
        }
        var first: Int? = null
        var second: Int? = null
        try {
            log("opened in ${clock() - openedAt} ms")
            stop()?.let { return stopped(it) }
            first = read(link, "GET_CONFIGURATION", clock, log)
            stop()?.let { return stopped(it) }
            runCatching { link.rawDescriptors() }.getOrNull().let { raw -> hex(raw).forEach(log) }
            stop()?.let { return stopped(it) }
            second = read(link, "GET_CONFIGURATION again", clock, log)
        } finally {
            runCatching { link.close() }
            log("closed what this check opened")
        }
        conclusions(shape, first, second).forEach(log)
        stop()?.let { return stopped(it) }
        system(device).forEach(log)
        stop()?.let { return stopped(it) }
        log("done")
        return Outcome.Done
    }

    private fun read(link: Link, name: String, clock: () -> Long, log: (String) -> Unit): Int? {
        val at = clock()
        val value = runCatching { link.activeConfiguration() }.getOrNull()
        val took = clock() - at
        log("$name: " + (value?.let { "active configuration $it" } ?: failure(took)) + " in $took ms")
        return value
    }

    /** Android gives -1 for every failed transfer; only the time says something about the cause. */
    internal fun failure(tookMs: Long): String =
        if (tookMs >= REQUEST_TIMEOUT_MS * 9 / 10) "FAILED, no answer within the time limit"
        else "FAILED at once (refused by the device, or the device or its access is gone; Android does not say which)"

    internal fun conclusions(shape: Shape, first: Int?, second: Int?): List<String> = buildList {
        if (first != null && first == second) {
            add("PROVEN configuration $first is active and stayed the same during the check")
            add("PROVEN in the active configuration: usbmux=${first in shape.usbMuxBulk} appleEthernet=${first in shape.appleEthernet} cdcNcm=${first in shape.cdcNcm}")
        } else add("NOT PROVEN active configuration: first=${first ?: "unreadable"} second=${second ?: "unreadable"}")
        if (shape.configurations in 2..4) {
            add("INFERRED ${shape.configurations} configurations match an iPhone's initial mode (usbmuxd); the box imitates one, so this is no proof")
        }
        add("NOT CHECKED Lockdown, CarKit and USBMUX answers: they need the interface claimed and a USBMUX session opened")
        add("NOT CHECKED Apple Ethernet framing: it needs the interface claimed and data sent")
        add("NOT CHECKED role switch support (C0/53) and role switch (40/51): no public Apple documentation of the query; the switch changes the device")
    }

    internal fun hex(raw: ByteArray?): List<String> {
        if (raw == null || raw.isEmpty()) return listOf("raw descriptors: unavailable")
        // Descriptors hold indexes of the serial and name texts, never the texts.
        val shown = raw.take(MAX_RAW_BYTES)
        return listOf("raw descriptors: ${raw.size} bytes" + if (shown.size < raw.size) ", first ${shown.size} shown" else "") +
            shown.chunked(HEX_BYTES_PER_LINE).mapIndexed { i, part ->
                "raw ${i * HEX_BYTES_PER_LINE}: " + part.chunked(HEX_BYTES_PER_GROUP).joinToString(" ") { group ->
                    group.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }
                }
            }
    }

    // ---- The stereo ----------------------------------------------------------------------------

    /** Any session, attempt or start that waits for something: the USB port may be in use or about to be. */
    private fun busy(context: Context): Boolean = runCatching {
        val state = Connection.get(context).state.value
        state is SessionState.Active || state is SessionState.Blocked || BoxLink.state.value.inSession ||
            AutoKitRoute.holdsSession() || AutoKitRoute.busy(context)
    }.getOrDefault(true)

    private fun usb(context: Context): UsbManager? = context.getSystemService(UsbManager::class.java)

    private fun devices(context: Context): List<UsbDevice> =
        runCatching { usb(context)?.deviceList?.values?.toList() }.getOrNull().orEmpty()

    private fun hasPermission(context: Context, device: UsbDevice): Boolean =
        runCatching { usb(context)?.hasPermission(device) }.getOrNull() == true

    private fun open(context: Context, device: UsbDevice): Link? {
        val connection = runCatching { usb(context)?.openDevice(device) }.getOrNull() ?: return null
        return ReadOnlyLink(connection)
    }

    private class ReadOnlyLink(private val connection: UsbDeviceConnection) : Link {
        override fun activeConfiguration(): Int? {
            val value = ByteArray(1)
            // Standard, device to host, recipient device (USB 2.0, 9.4.2).
            val read = connection.controlTransfer(0x80, 0x08, 0, 0, value, value.size, REQUEST_TIMEOUT_MS)
            return if (read == value.size) value[0].toInt() and 0xff else null
        }

        override fun rawDescriptors(): ByteArray? = connection.rawDescriptors
        override fun close() = connection.close()
    }

    /** [read], or a line saying that it did not answer in time. */
    private fun limited(read: () -> List<String>): List<String> {
        val task = FutureTask(read)
        return runCatching {
            Thread(task, "carlink-aibox-diag").apply { isDaemon = true }.start()
            task.get(SYSTEM_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }.getOrElse { listOf("USB role facts: not read (${it.javaClass.simpleName})") }
    }

    private fun vidPid(device: UsbDevice) = "%04x:%04x".format(Locale.US, device.vendorId, device.productId)

    private const val AUTOKIT_VENDOR_ID = 0x1314
}

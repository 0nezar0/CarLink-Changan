package com.carlink.legacy.aibox

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import com.carlink.legacy.autokit.LegacyBoxLog
import java.util.Locale

/**
 * Read-only USB inspection for an Apple-VID (05ac) device (iPhone or AI Box in iPhone mode).
 * API 19 safe: reads raw USB descriptors via GET_DESCRIPTOR instead of API 21+ getConfiguration().
 * Never sends 0x51 role-switch or changes configuration.
 */
object LegacyAiBoxIphoneProbe {
    const val APPLE_VID = 0x05AC
    private const val USB_DIR_IN = 0x80
    private const val GET_DESCRIPTOR = 6
    private const val CONFIG_DESC_BASE = 0x0200

    data class IfaceSummary(val id: Int, val alternate: Int, val clazz: Int, val subclass: Int, val protocol: Int)
    data class ConfigSummary(val id: Int, val interfaces: List<IfaceSummary>) {
        val hasAppleMux: Boolean get() = interfaces.any { it.clazz == 0xFF && it.subclass == 0xF0 }
        val hasNetwork: Boolean get() = interfaces.any { it.clazz == 0x02 && (it.subclass == 0x0D || it.subclass == 0x06) }
        val hasCarPlayShape: Boolean get() = hasAppleMux || hasNetwork
    }

    /** Pure parser for raw USB configuration descriptor blobs (same format as KitKatUsbDescriptors). */
    fun parseConfigurations(bytes: ByteArray): List<ConfigSummary> {
        val out = ArrayList<ConfigSummary>()
        var cursor = 0
        var end = 0
        var currentId = -1
        var currentIfaces: MutableList<IfaceSummary>? = null
        while (cursor + 2 <= bytes.size) {
            val len = bytes[cursor].toInt() and 0xFF
            if (len < 2 || cursor + len > bytes.size) return emptyList()
            if (currentIfaces != null && cursor < end && cursor + len > end) return emptyList()
            when (bytes[cursor + 1].toInt() and 0xFF) {
                2 -> {
                    if (len < 9) return emptyList()
                    if (currentIfaces != null && cursor < end) return emptyList()
                    val total = u16(bytes, cursor + 2)
                    if (total < len || cursor + total > bytes.size) return emptyList()
                    currentIfaces?.let { out += ConfigSummary(currentId, it) }
                    currentId = bytes[cursor + 5].toInt() and 0xFF
                    currentIfaces = ArrayList()
                    end = cursor + total
                }
                4 -> {
                    if (currentIfaces == null || cursor >= end || len < 9) return emptyList()
                    currentIfaces.add(
                        IfaceSummary(
                            id = bytes[cursor + 2].toInt() and 0xFF,
                            alternate = bytes[cursor + 3].toInt() and 0xFF,
                            clazz = bytes[cursor + 5].toInt() and 0xFF,
                            subclass = bytes[cursor + 6].toInt() and 0xFF,
                            protocol = bytes[cursor + 7].toInt() and 0xFF,
                        )
                    )
                }
            }
            cursor += len
        }
        currentIfaces?.let { out += ConfigSummary(currentId, it) }
        return if (cursor == bytes.size) out else emptyList()
    }

    /** Read-only descriptor read over an already-permitted [connection]. */
    fun readRawConfigurations(connection: UsbDeviceConnection): List<ConfigSummary> {
        val raw = runCatching { connection.rawDescriptors }.getOrNull() ?: return emptyList()
        var configs = parseConfigurations(raw)
        if (raw.size >= 18 && (raw[1].toInt() and 0xFF) == 1) {
            val expected = (raw[17].toInt() and 0xFF).coerceAtMost(8)
            if (configs.size < expected) {
                val read = ArrayList<ConfigSummary>()
                for (index in 0 until expected) {
                    val header = ByteArray(9)
                    val got = connection.controlTransfer(USB_DIR_IN, GET_DESCRIPTOR, CONFIG_DESC_BASE or index, 0, header, 9, 1000)
                    val total = if (got == 9) u16(header, 2) else 0
                    if (total !in 9..65535) continue
                    val blob = ByteArray(total)
                    val n = connection.controlTransfer(USB_DIR_IN, GET_DESCRIPTOR, CONFIG_DESC_BASE or index, 0, blob, total, 2000)
                    if (n == total) read += parseConfigurations(blob)
                }
                if (read.isNotEmpty()) configs = read
            }
        }
        return configs
    }

    /** Runs the read-only USB probe, logs a redacted summary to [LegacyBoxLog], and returns the report text. */
    fun probe(context: Context): String {
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return "USB service unavailable"
        val devices = runCatching { usb.deviceList.values.toList() }.getOrDefault(emptyList())
        val apple = devices.filter { it.vendorId == APPLE_VID }
        if (apple.isEmpty()) {
            val androidBox = devices.any { LegacyAiBoxMode.isCandidate(it.vendorId, it.productId) }
            val msg = if (androidBox) "No 05ac device on USB (AI Box in Android mode detected)."
            else "No 05ac USB device found (${devices.size} USB device(s) attached)."
            LegacyBoxLog.add("AiBox-Probe", msg)
            return msg
        }

        val report = buildString {
            for (device in apple) {
                val vidPid = String.format(Locale.US, "%04x:%04x", device.vendorId, device.productId)
                val ifaces = (0 until device.interfaceCount).map { i ->
                    val inf = device.getInterface(i)
                    String.format(Locale.US, "%02x/%02x/%02x", inf.interfaceClass, inf.interfaceSubclass, inf.interfaceProtocol)
                }
                append("Device ").append(vidPid).append(" (interfaces=").append(device.interfaceCount)
                if (ifaces.isNotEmpty()) append(": ").append(ifaces.joinToString(", "))
                appendLine(")")
                if (!usb.hasPermission(device)) {
                    appendLine("  USB permission not granted (read-only descriptor check skipped).")
                    continue
                }
                val conn = runCatching { usb.openDevice(device) }.getOrNull()
                if (conn == null) {
                    appendLine("  Could not open USB device read-only.")
                    continue
                }
                val configs = try {
                    readRawConfigurations(conn)
                } finally {
                    runCatching { conn.close() }
                }
                if (configs.isEmpty()) {
                    appendLine("  No raw USB configurations returned.")
                } else {
                    append("  Configurations (").append(configs.size).append("): ")
                    appendLine(configs.joinToString("; ") { c ->
                        val tag = when {
                            c.hasAppleMux && c.hasNetwork -> "CarPlay(mux+net)"
                            c.hasAppleMux -> "AppleMux"
                            c.hasNetwork -> "Net"
                            else -> "basic"
                        }
                        "cfg${c.id}[${c.interfaces.size}:$tag]"
                    })
                    val hasCarPlay = configs.any { it.hasCarPlayShape }
                    appendLine(
                        if (hasCarPlay) "  Result: CarPlay-capable configuration present."
                        else "  Result: No CarPlay configuration exposed (locked iPhone or AI Box in iPhone mode)."
                    )
                }
            }
        }.trim()
        LegacyBoxLog.add("AiBox-Probe", report.replace('\n', ' ').replace("  ", " "))
        return report
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}

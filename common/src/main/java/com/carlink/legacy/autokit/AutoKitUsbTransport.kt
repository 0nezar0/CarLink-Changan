package com.carlink.legacy.autokit

import android.hardware.usb.*
import android.os.Build
import com.carlink.legacy.autokit.LegacyBoxLog as EventLog

/** A dedicated bulk-pair protocol; never switches a phone to AOA or touches ADB. */
object AutoKitIdentity {
    fun matches(vendor: Int, product: Int, deviceClass: Int, ifaceClass: Int, subclass: Int, protocol: Int,
                bulkIn: Int, bulkOut: Int, extra: Int, manufacturer: String?, name: String?): Boolean {
        if (vendor != 0x1314 || product !in listOf(0x1520, 0x1521) ||
            bulkIn != 1 || bulkOut != 1 || extra != 0 || ifaceClass != 255 || protocol != 0) return false
        val stock = deviceClass == 0xef && subclass == 0xf0
        val magic = manufacturer.orEmpty().contains("Magic Communication", true) &&
            name.orEmpty().contains("Auto Box", true)
        val bare = deviceClass == 0 && subclass in listOf(0xff, 0xf0) && (product == 0x1520 || magic)
        return stock || bare
    }

    fun matches(d: UsbDevice): Boolean {
        if (d.interfaceCount != 1) return false
        val i = d.getInterface(0)
        val endpoints = (0 until i.endpointCount).map { i.getEndpoint(it) }
        val ins = endpoints.count { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_IN }
        val outs = endpoints.count { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_OUT }
        return matches(d.vendorId, d.productId, d.deviceClass, i.interfaceClass, i.interfaceSubclass,
            i.interfaceProtocol, ins, outs, endpoints.size - ins - outs,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) runCatching { d.manufacturerName }.getOrNull() else null, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) runCatching { d.productName }.getOrNull() else null)
    }
}

class AutoKitUsbTransport(private val usb: UsbManager, private val device: UsbDevice) {
    private val intf = device.getInterface(0)
    private val input = (0 until intf.endpointCount).map { intf.getEndpoint(it) }.single { it.direction == UsbConstants.USB_DIR_IN }
    private val output = (0 until intf.endpointCount).map { intf.getEndpoint(it) }.single { it.direction == UsbConstants.USB_DIR_OUT }
    @Volatile private var connection: UsbDeviceConnection? = null
    @Volatile private var closed = false
    val isConnected get() = !closed && connection != null && usb.deviceList.containsKey(device.deviceName)

    @Synchronized fun connect(): Boolean {
        if (closed || !AutoKitIdentity.matches(device) || !usb.hasPermission(device)) return false
        val c = usb.openDevice(device) ?: return false
        if (!c.claimInterface(intf, false)) { c.close(); return false }
        connection = c
        EventLog.add("AutoKit", "bulk interface claimed")
        return true
    }

    fun recvBlocking(buf: ByteArray, size: Int, timeout: Int, unused: Boolean): Int =
        connection?.bulkTransfer(input, buf, size, if (timeout == 0) 100 else timeout) ?: -1

    fun sendBlocking(buf: ByteArray, size: Int, timeout: Int): Int {
        val c = connection ?: return -1
        var pos = 0
        while (pos < size && !closed) {
            val count = c.bulkTransfer(output, buf, pos, size - pos, timeout)
            if (count <= 0) return -1
            pos += count
        }
        return if (pos == size) pos else -1
    }

    @Synchronized fun disconnect() {
        closed = true
        val c = connection ?: return
        connection = null
        runCatching { c.releaseInterface(intf) }
        runCatching { c.close() }
        EventLog.add("AutoKit", "bulk interface released")
    }
}

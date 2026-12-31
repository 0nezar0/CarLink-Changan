package com.shilapi.xcertplay.transport

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.util.Log

/** CarLink: a USB port reset for Android Auto; the phone sees an unplug and ends its old session. */
object UsbPortReset {
    fun reset(context: Context, device: UsbDevice): Boolean {
        val connection = runCatching { (context.getSystemService(Context.USB_SERVICE) as UsbManager).openDevice(device) }
            .getOrNull() ?: return false
        return try {
            LegacyUsbHostCompat.resetDevice(connection) == 0
        } catch (e: Exception) {
            Log.w("CarLink", "USB port reset failed", e)
            false
        } finally {
            connection.close()
        }
    }
}

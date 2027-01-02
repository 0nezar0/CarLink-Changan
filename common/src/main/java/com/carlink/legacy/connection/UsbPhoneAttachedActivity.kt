package com.carlink.legacy.connection

import android.app.Activity
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.core.content.IntentCompat
import com.carlink.legacy.autokit.LegacyBoxLog
import com.shilapi.xcertplay.UsbDeviceAutoLaunchReceiver

/**
 * Android opens this for a plugged-in Android phone or AI Box and gives CarLink the USB permission with it,
 * as modern CarLink's UsbRouterActivity gets it. Some head units never show the separate question
 * (car log 2026-12-30). It shows nothing: an open CarLink handles the phone, a closed one is opened.
 */
class UsbPhoneAttachedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)?.let { device ->
                val granted = (getSystemService(USB_SERVICE) as UsbManager).hasPermission(device)
                CarLinkConnector.noteUsbBoxSeen()
                LegacyBoxLog.add("Connect", "Android opened CarLink for a USB phone, permission=$granted")
                UsbDeviceAutoLaunchReceiver().openCarLinkForPhone(this, device)
            }
        }
        finish()
    }
}

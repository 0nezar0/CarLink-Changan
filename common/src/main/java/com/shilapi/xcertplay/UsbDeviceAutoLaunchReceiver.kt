package com.shilapi.xcertplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import com.shilapi.xcertplay.usbbt.UsbBtDongleDetector
import com.shilapi.xcertplay.usbbt.isUsbNetworkAdapter
import com.shilapi.xcertplay.usbbt.toSignature

/**
 * Opens DiPlay when a USB Bluetooth dongle or USB network sharing device is plugged in,
 * mirroring the wired path where inserting the iPhone brings the connection screen up
 * without tapping the launcher icon (IKUZ2R follow-up request).
 *
 * This is a manifest receiver with a bare USB_DEVICE_ATTACHED filter and NO device-filter
 * meta-data: it fires for every attach while the app is dead or alive, and it never takes
 * part in USB default-handler resolution, so the wired flow and the permission-persistence
 * trampoline are untouched. The device-kind filtering happens here in code, and the whole
 * behavior is gated by the opt-in "Open DiPlay when a USB device is plugged in" setting
 * (off by default). iPhones are excluded: the wired path owns them.
 *
 * On Android 10+ a background receiver may not start an activity; the launch is wrapped
 * and only logged when the platform refuses it. The head-unit fleet this targets predates
 * that restriction.
 */
class UsbDeviceAutoLaunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device = intent.attachedDevice() ?: return
        if (openCarLinkForPhone(context, device)) return
        if (!DiPlayPreferences.usbDeviceAutoLaunch(context)) return
        if (device.vendorId == APPLE_VENDOR_ID) return
        val viaDongle = runCatching {
            UsbBtDongleDetector(context.applicationContext).identify(device) != null
        }.getOrDefault(false)
        val viaNetwork = runCatching { isUsbNetworkAdapter(device.toSignature()) }.getOrDefault(false)
        if (!viaDongle && !viaNetwork) return
        Log.i(
            TAG,
            "USB device attached: vid=0x${device.vendorId.toString(16)} pid=0x${device.productId.toString(16)} " +
                "dongle=$viaDongle network=$viaNetwork, opening DiPlay",
        )
        val launch = Intent(context, com.carlink.legacy.ui.CarLinkLegacyActivity::class.java /* CarLink */).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        try {
            context.startActivity(launch)
        } catch (error: RuntimeException) {
            Log.w(TAG, "USB auto-launch could not open DiPlay", error)
        }
    }

    /**
     * CarLink: "Connect when plugged in" while CarLink is closed. An open CarLink screen or a running
     * session handles the phone itself. Returns true when the device is a phone, whether or not it opened.
     */
    internal fun openCarLinkForPhone(context: Context, device: UsbDevice): Boolean {
        val kind = com.shilapi.xcertplay.mirroring.PhoneClassifier.classify(MirrorUsbAttach.identity(device))
        if (!kind.isPhone) return false
        // A phone in accessory mode is one the running Android Auto receiver has just switched.
        if (com.andrerinas.openheadunit.connection.UsbDeviceCompat.isInAccessoryMode(device)) return true
        if (!com.carlink.legacy.ui.LegacySettingsPrefs.autoConnectUsb(context) ||
            com.carlink.legacy.ui.CarLinkLegacyActivity.alive || CarPlayBackgroundSession.hasSession()) return true
        // Android's broadcast and its own launch ([UsbPhoneAttachedActivity]) report one phone.
        val now = android.os.SystemClock.elapsedRealtime()
        if (openedFor != null && device.deviceName == openedFor && now - openedAt < 5_000) return true
        openedFor = device.deviceName
        openedAt = now
        runCatching {
            context.startActivity(Intent(context, com.carlink.legacy.ui.CarLinkLegacyActivity::class.java)
                .putExtra(UsbManager.EXTRA_DEVICE, device).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Log.w(TAG, "CarLink could not open for a plugged-in phone", it) }
        return true
    }

    private fun Intent.attachedDevice(): UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(UsbManager.EXTRA_DEVICE) as? UsbDevice
    }

    companion object {
        private var openedFor: String? = null
        private var openedAt = 0L
        const val TAG = "UsbDeviceAutoLaunch"
        const val APPLE_VENDOR_ID = 0x05AC

        /**
         * True when any currently attached USB device would trigger the
         * auto-launch (dongle or USB network adapter, iPhones excluded).
         * Same predicates as [onReceive]; used by the boot scan for devices
         * that were already plugged in when the head unit started (IKUZ2R).
         */
        fun scanForAutoLaunchDevice(context: Context): Boolean {
            val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
            val devices = runCatching { manager.deviceList.values.toList() }.getOrDefault(emptyList())
            if (devices.isEmpty()) return false
            val detector = UsbBtDongleDetector(context.applicationContext)
            return devices.any { device ->
                device.vendorId != APPLE_VENDOR_ID &&
                    (runCatching { detector.identify(device) != null }.getOrDefault(false) ||
                        runCatching { isUsbNetworkAdapter(device.toSignature()) }.getOrDefault(false))
            }
        }
    }
}

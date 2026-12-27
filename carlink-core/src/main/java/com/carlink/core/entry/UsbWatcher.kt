package com.carlink.core.entry

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.HeadUnitDetector
import com.carlink.core.detect.PhoneClassifier
import com.carlink.core.connection.Connection

/**
 * Finds phones on USB while CarLink is open, without relying on the system's attach dispatch.
 *
 * Android only launches UsbRouterActivity when CarLink wins the USB_DEVICE_ATTACHED resolution.
 * An iPhone also exposes a PTP (photo) interface, so Photos and the MTP host compete for it and
 * the system may show a chooser or pick another app. While CarLink runs, it therefore scans the
 * connected devices and listens for attach/detach itself; each engine then asks for USB access.
 * On FYT units the system sends an iPhone's attach broadcast only to FYT's own app, so there it
 * also re-scans for Apple devices every [APPLE_SCAN_MS].
 */
class UsbWatcher private constructor(context: Context) {
    private val app = context.applicationContext
    private val usb = app.getSystemService(UsbManager::class.java)
    private val handled = mutableSetOf<String>()
    private var registered = false
    private val handler = Handler(Looper.getMainLooper())
    private var lastUsbFingerprint = ""
    private val boxScan = object : Runnable {
        override fun run() {
            if (!registered) return
            runCatching {
                val present = usb?.deviceList?.values.orEmpty()
                val fingerprint = present.map { "${it.deviceName}:${it.vendorId}:${it.productId}:${usb?.hasPermission(it)}" }.sorted().joinToString("|")
                if (fingerprint != lastUsbFingerprint) {
                    lastUsbFingerprint = fingerprint
                    com.carlink.core.diagnostics.EventLog.add("AIBox-USB", "inventory changed count=${present.size}")
                    present.forEach { AiBoxUsbTrace.record(app, it, "inventory", AiBoxUsbTrace.classify(app, it)) }
                    AiBoxAndroidMode.update(app, present.filter { it.vendorId == 0x18d1 }.map { it.productId }.toSet(), android.os.SystemClock.elapsedRealtime())
                    // Some vendor head units omit attach broadcasts. Route newly discovered devices once.
                    handled.retainAll(present.map { it.deviceName }.toSet())
                    Connection.onUsbInventoryChanged(app)
                    present.forEach(::route)
                }
            }
            handler.postDelayed(this, 2_000L)
        }
    }
    private val appleScan = object : Runnable {
        override fun run() {
            usb?.deviceList?.values.orEmpty().filter { it.vendorId == PhoneClassifier.APPLE_VENDOR_ID }.forEach(::route)
            handler.postDelayed(this, APPLE_SCAN_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = UsbRouterActivity.usbDevice(intent) ?: return
            runCatching {
                val present = usb?.deviceList?.values.orEmpty()
                AiBoxAndroidMode.update(app, present.filter { it.vendorId == 0x18d1 }.map { it.productId }.toSet(), android.os.SystemClock.elapsedRealtime())
            }
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    Connection.onUsbInventoryChanged(app)
                    route(device)
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    AiBoxUsbTrace.record(app, device, "detach", AiBoxUsbTrace.classify(app, device))
                    handled -= device.deviceName
                    Connection.onUsbInventoryChanged(app)
                    if (aiBox(device)) com.carlink.core.autokit.BoxLink.detached(com.carlink.core.autokit.BoxKind.AI_BOX)
                    if (!com.carlink.core.autokit.AutoKitRoute.detached(app, device)) Connection.get(app).onUsbDetached()
                }
            }
        }
    }

    /**
     * Starts watching (once per process) and routes phones already plugged in. Called when the
     * main process starts and again whenever Home opens, so a phone plugged in while CarLink was
     * closed is still picked up.
     */
    fun start() {
        if (!registered) {
            registered = true
            val filter = IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            if (HeadUnitDetector.isFyt) handler.postDelayed(appleScan, APPLE_SCAN_MS)
            handler.post(boxScan)
        }
        val present = usb?.deviceList?.values.orEmpty()
        handled.retainAll(present.map { it.deviceName }.toSet())
        Connection.onUsbInventoryChanged(app)
        present.forEach(::route)
    }

    fun stop() {
        if (!registered) return
        registered = false
        handler.removeCallbacks(appleScan)
        handler.removeCallbacks(boxScan)
        runCatching { app.unregisterReceiver(receiver) }
    }

    /**
     * Marks this attach as routed; false when it already was. The system's attach dispatch
     * (UsbRouterActivity) and this watcher both see a plug-in while CarLink runs, and a later
     * scan (Home opening) must not start a second time for a phone that is still plugged in.
     */
    fun claim(device: UsbDevice): Boolean = handled.add(device.deviceName)

    private fun route(device: UsbDevice) {
        if (com.carlink.core.autokit.AutoKitRoute.known(app, device)) {
            val first = claim(device)
            com.carlink.core.autokit.AutoKitRoute.route(app, device)
            if (first) AiBoxUsbTrace.record(app, device, "autokit-route", PhoneKind.UNKNOWN)
            return
        }
        if (!claim(device)) return
        val info = UsbRouterActivity.describe(device)
        val kind = AiBoxUsbTrace.classify(app, device)
        AiBoxUsbTrace.record(app, device, "route", kind)
        // CarLink 10168: Home names the AI Box and offers its Connect button while it is plugged in.
        if (aiBox(device)) com.carlink.core.autokit.BoxLink.attached(com.carlink.core.autokit.BoxKind.AI_BOX)
        if (PhoneClassifier.isAppleNonPhone(info)) {
            android.widget.Toast.makeText(app, com.carlink.core.R.string.carlink_core_ipad_no_carplay, android.widget.Toast.LENGTH_LONG).show()
        }
        Log.i(TAG, "USB ${"%04x:%04x".format(device.vendorId, device.productId)} -> $kind")
        com.carlink.core.diagnostics.EventLog.add("USB", "${"%04x:%04x".format(device.vendorId, device.productId)} -> $kind")
        if (kind == PhoneKind.UNKNOWN) return
        val attach = Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED).putExtra(UsbManager.EXTRA_DEVICE, device)
        Connection.get(app).onUsbPhone(kind, com.carlink.core.detect.UsbPhoneNames.resolve(app, kind, device), attach)
    }

    /** A box in CarPlay mode (non-Apple hardware with the CarPlay signature), only while its switch is on. */
    private fun aiBox(device: UsbDevice): Boolean = runCatching {
        com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(app) &&
            com.shilapi.xcertplay.transport.IphoneUsbMatcher.isExperimentalAiBox(device)
    }.getOrDefault(false)

    companion object {
        private const val TAG = "CarLink-USB"
        private const val APPLE_SCAN_MS = 2_000L

        @Volatile private var instance: UsbWatcher? = null

        /** Lives as long as CarLink's main process, which also hosts the CarPlay picture. */
        fun get(context: Context): UsbWatcher =
            instance ?: synchronized(this) { instance ?: UsbWatcher(context).also { instance = it } }
    }
}

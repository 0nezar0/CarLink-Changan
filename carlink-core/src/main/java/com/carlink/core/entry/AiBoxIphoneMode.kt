package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.carlink.core.detect.PhoneClassifier
import com.carlink.core.diagnostics.EventLog
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile

/**
 * Whether the Apple device on the cable is an AI Box in iPhone mode. The box copies an iPhone's USB
 * identity (05ac:12a8) and refuses the CarPlay mode request at once (car log of 10220, 2026-12-29), so a
 * failed start needs other advice than a locked iPhone. Nothing on USB alone tells the two apart:
 *
 * - [Evidence.KNOWN]: it took the place of the box in Android mode within [SWAP_MILLIS] (nobody swaps
 *   cables that fast), or the driver confirmed it in Diagnostics. Remembered by the same hash as
 *   [AiBoxAndroidMode], never the serial; without a serial only until it is plugged in again.
 * - [Evidence.LIKELY]: the driver has told CarLink about an AI Box before. A real iPhone is still possible.
 *
 * Read only after CarPlay mode was refused, and only while the AI Box switch is on.
 */
object AiBoxIphoneMode {
    enum class Evidence { NONE, LIKELY, KNOWN }

    const val SWAP_MILLIS = 2_000L
    private const val PREFS = "carlink_aibox_iphone"
    private const val KEY_HASHES = "box_hashes"

    /** When a device with the box's Android id was last plugged in or unplugged. */
    private var androidSeenAt: Long? = null
    /** Confirmed devices without a readable serial, by their place on USB. */
    private val names = mutableSetOf<String>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun hashes(context: Context): Set<String> = prefs(context).getStringSet(KEY_HASHES, emptySet()).orEmpty()

    /** A USB device was plugged in, or unplugged when [left]. */
    @Synchronized fun seen(context: Context, device: UsbDevice, left: Boolean, now: Long = SystemClock.elapsedRealtime()) {
        if (AiBoxAndroidMode.isCandidate(device.vendorId, device.productId)) {
            androidSeenAt = now
            return
        }
        if (device.vendorId != PhoneClassifier.APPLE_VENDOR_ID) return
        if (left) {
            names -= device.deviceName
            return
        }
        val since = now - (androidSeenAt ?: return)
        // Still there beside it: two devices, not one that changed.
        if (since > SWAP_MILLIS || !AiBoxVideoProfile.aiBoxEnabled(context) ||
            devices(context).any { AiBoxAndroidMode.isCandidate(it.vendorId, it.productId) }) return
        confirm(context, device, "took the box's place after $since ms")
    }

    /** The driver said that [device] is the box (Diagnostics). */
    @Synchronized fun confirmed(context: Context, device: UsbDevice) = confirm(context, device, "confirmed by the driver")

    private fun confirm(context: Context, device: UsbDevice, why: String) {
        val hash = AiBoxAndroidMode.fingerprint(AiBoxAndroidMode.toDescriptor(device))
        val known = if (hash != null) hash in hashes(context) else device.deviceName in names
        if (known) return
        if (hash != null) prefs(context).edit().putStringSet(KEY_HASHES, hashes(context) + hash).apply() else names += device.deviceName
        EventLog.add("AIBox-USB", "iPhone-mode box: $why (${if (hash != null) "remembered" else "no serial: until unplugged"})")
    }

    @Synchronized fun evidence(context: Context): Evidence {
        if (!AiBoxVideoProfile.aiBoxEnabled(context)) return Evidence.NONE
        // Two Apple devices: which one refused is not known here.
        val device = devices(context).filter { it.vendorId == PhoneClassifier.APPLE_VENDOR_ID }.singleOrNull() ?: return Evidence.NONE
        val hash = AiBoxAndroidMode.fingerprint(AiBoxAndroidMode.toDescriptor(device))
        return when {
            device.deviceName in names || (hash != null && hash in hashes(context)) -> Evidence.KNOWN
            AiBoxAndroidMode.boxRemembered(context) -> Evidence.LIKELY
            else -> Evidence.NONE
        }
    }

    /** Wired CarPlay showed a picture: whatever is on the cable does take CarPlay mode. */
    @Synchronized fun carPlayWorked(context: Context) {
        devices(context).filter { it.vendorId == PhoneClassifier.APPLE_VENDOR_ID }.forEach { device ->
            names -= device.deviceName
            val hash = AiBoxAndroidMode.fingerprint(AiBoxAndroidMode.toDescriptor(device)) ?: return@forEach
            if (hash in hashes(context)) prefs(context).edit().putStringSet(KEY_HASHES, hashes(context) - hash).apply()
        }
    }

    @Synchronized fun forget(context: Context) {
        names.clear()
        androidSeenAt = null
        prefs(context).edit().clear().apply()
    }

    private fun devices(context: Context): List<UsbDevice> =
        runCatching { context.getSystemService(UsbManager::class.java)?.deviceList?.values?.toList() }.getOrNull().orEmpty()
}

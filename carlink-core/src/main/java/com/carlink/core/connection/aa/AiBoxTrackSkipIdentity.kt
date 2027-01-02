package com.carlink.core.connection.aa

import android.content.Context
import android.hardware.usb.UsbDevice
import android.os.Build
import com.carlink.core.entry.AiBoxIdentityConfirmation

/**
 * CarLink: the 10209-based engine does not have 10222's independent AI Box settings/session
 * classifier. Never guess the identity from a Google VID/PID or the enable switch. The only proof
 * consumed here is a user-confirmed descriptor hash from the shared identity store, for the actual
 * accessory that CommManager opens. Unknown/unreadable/different descriptors fail closed.
 * No permission requests, no connection or display setting changes.
 */
internal object AiBoxTrackSkipIdentity {
    fun confirmed(context: Context, device: UsbDevice): Boolean =
        affectedStereo(Build.VERSION.SDK_INT, Build.HARDWARE, Build.BOARD) &&
            accessoryCandidate(device.vendorId, device.productId) &&
            AiBoxIdentityConfirmation.confirmed(context, device)

    internal fun affectedStereo(sdk: Int, hardware: String, board: String): Boolean =
        sdk == 28 && hardware == "sun8iw17p1" && board == "exdroid"

    internal fun accessoryCandidate(vid: Int, pid: Int): Boolean =
        vid == 0x18d1 && (pid == 0x2d00 || pid == 0x2d01)

    internal fun matchesConfirmed(hash: String?, boxes: Set<String>, phones: Set<String>): Boolean =
        hash != null && hash in boxes && hash !in phones

    /** Same payload and lowercase SHA-256 as 10222's user-confirmation flow. Never logged. */
    internal fun fingerprint(serial: String?, manufacturer: String?, product: String?): String? =
        AiBoxIdentityConfirmation.fingerprint(serial, manufacturer, product)
}

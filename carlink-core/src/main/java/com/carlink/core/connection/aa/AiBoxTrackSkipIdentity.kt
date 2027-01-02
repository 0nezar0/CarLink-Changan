package com.carlink.core.connection.aa

import android.content.Context
import android.hardware.usb.UsbDevice
import android.os.Build
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import java.security.MessageDigest
import java.util.Locale

/**
 * CarLink: the 10209-based engine does not have 10222's independent AI Box settings/session
 * classifier. Never guess the identity from a Google VID/PID or the enable switch. The only proof
 * consumed here is a user-confirmed descriptor hash retained by 10222, for the *actual* accessory
 * that CommManager opens. Unknown/unreadable/re-enumerated-but-different descriptors fail closed.
 * Read-only: no permission requests, no identity writes, no connection or display setting changes.
 */
internal object AiBoxTrackSkipIdentity {
    private const val PREFS = "carlink_aibox_aa"
    private const val BOXES = "remembered_box_hashes"
    private const val PHONES = "remembered_phone_hashes"

    fun confirmed(context: Context, device: UsbDevice): Boolean = runCatching {
        if (!affectedStereo(Build.VERSION.SDK_INT, Build.HARDWARE, Build.BOARD) ||
            !AiBoxVideoProfile.aiBoxEnabled(context) ||
            !accessoryCandidate(device.vendorId, device.productId)) return@runCatching false
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val boxHashes = p.getStringSet(BOXES, emptySet()).orEmpty()
        val phoneHashes = p.getStringSet(PHONES, emptySet()).orEmpty()
        val hash = if (boxHashes.isNotEmpty()) fingerprint(device.serialNumber, device.manufacturerName, device.productName) else null
        matchesConfirmed(hash, boxHashes, phoneHashes)
    }.getOrDefault(false)

    internal fun affectedStereo(sdk: Int, hardware: String, board: String): Boolean =
        sdk == 28 && hardware == "sun8iw17p1" && board == "exdroid"

    internal fun accessoryCandidate(vid: Int, pid: Int): Boolean =
        vid == 0x18d1 && (pid == 0x2d00 || pid == 0x2d01)

    internal fun matchesConfirmed(hash: String?, boxes: Set<String>, phones: Set<String>): Boolean =
        hash != null && hash in boxes && hash !in phones

    /** Same payload and lowercase SHA-256 as 10222's user-confirmation flow. Never logged. */
    internal fun fingerprint(serial: String?, manufacturer: String?, product: String?): String? {
        val s = serial?.trim().orEmpty()
        if (s.isEmpty()) return null
        val payload = "$s|${manufacturer?.trim().orEmpty()}|${product?.trim().orEmpty()}"
        return MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.US, it) }
    }
}

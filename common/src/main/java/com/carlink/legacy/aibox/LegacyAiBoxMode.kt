package com.carlink.legacy.aibox

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.carlink.legacy.autokit.LegacyBoxLog
import java.security.MessageDigest
import java.util.Locale

/**
 * Identifies whether a USB Android Auto session is an AI Box in Android mode on API 19+.
 *
 * On Android 4.4.2 (API 19), UsbDevice does not expose serialNumber/manufacturerName/productName
 * (added in API 21), so explicit selection from Home ("AI Box") or the Settings toggle always
 * takes precedence, while API 21+ devices can also remember hashed descriptors (SHA-256 only,
 * never raw serials).
 */
object LegacyAiBoxMode {
    const val GOOGLE_VENDOR_ID = 0x18d1
    const val BOX_PRODUCT_ID = 0x4ee1
    val ACCESSORY_PRODUCT_IDS = setOf(0x2d00, 0x2d01)
    const val EXTRA_AI_BOX_SESSION = "com.carlink.legacy.EXTRA_AI_BOX_SESSION"

    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_ENABLED = "aibox_enabled"
    private const val KEY_REMEMBERED_BOX = "remembered_box_hashes"
    private const val KEY_REMEMBERED_PHONE = "remembered_phone_hashes"

    enum class Identity(val logLabel: String) {
        EXPLICIT("explicit"),
        REMEMBERED("remembered"),
        PHONE("phone"),
        UNKNOWN("unknown"),
        ;
        val isBox: Boolean get() = this == EXPLICIT || this == REMEMBERED
    }

    data class UsbDescriptor(
        val vendorId: Int,
        val productId: Int,
        val manufacturer: String?,
        val product: String?,
        val serial: String?,
        val name: String = "",
    ) {
        val vidPid: String get() = "%04x:%04x".format(Locale.US, vendorId, productId)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        LegacyBoxLog.add("AiBox", "support enabled=$enabled")
    }

    fun isCandidate(vendorId: Int, productId: Int): Boolean =
        vendorId == GOOGLE_VENDOR_ID && (productId == BOX_PRODUCT_ID || productId in ACCESSORY_PRODUCT_IDS)

    fun toDescriptor(device: UsbDevice): UsbDescriptor {
        val mfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            runCatching { device.manufacturerName }.getOrNull()
        } else null
        val prod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            runCatching { device.productName }.getOrNull()
        } else null
        val ser = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            runCatching { device.serialNumber }.getOrNull()
        } else null
        return UsbDescriptor(device.vendorId, device.productId, mfg, prod, ser, device.deviceName)
    }

    fun fingerprint(d: UsbDescriptor): String? {
        val serial = d.serial?.trim().orEmpty()
        if (serial.isEmpty()) return null
        val payload = "$serial|${d.manufacturer?.trim().orEmpty()}|${d.product?.trim().orEmpty()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    fun findCandidate(context: Context): UsbDevice? {
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
        return usb.deviceList.values.firstOrNull { isCandidate(it.vendorId, it.productId) }
    }

    fun resolve(
        context: Context,
        explicit: Boolean,
        descriptors: List<UsbDescriptor>,
    ): Identity {
        if (!isEnabled(context)) return Identity.PHONE
        if (explicit) return Identity.EXPLICIT
        val p = prefs(context)
        val boxes = p.getStringSet(KEY_REMEMBERED_BOX, emptySet()).orEmpty()
        val phones = p.getStringSet(KEY_REMEMBERED_PHONE, emptySet()).orEmpty()
        for (d in descriptors) {
            if (!isCandidate(d.vendorId, d.productId)) continue
            val fp = fingerprint(d) ?: continue
            if (fp in boxes) return Identity.REMEMBERED
            if (fp in phones) return Identity.PHONE
        }
        return Identity.UNKNOWN
    }

    fun rememberBox(context: Context, hash: String) {
        val p = prefs(context)
        val boxes = p.getStringSet(KEY_REMEMBERED_BOX, emptySet()).orEmpty().toMutableSet()
        val phones = p.getStringSet(KEY_REMEMBERED_PHONE, emptySet()).orEmpty().toMutableSet()
        boxes.add(hash)
        phones.remove(hash)
        p.edit().putStringSet(KEY_REMEMBERED_BOX, boxes).putStringSet(KEY_REMEMBERED_PHONE, phones).apply()
        LegacyBoxLog.add("AiBox", "remembered AI Box device hash")
    }

    fun rememberPhone(context: Context, hash: String) {
        val p = prefs(context)
        val boxes = p.getStringSet(KEY_REMEMBERED_BOX, emptySet()).orEmpty().toMutableSet()
        val phones = p.getStringSet(KEY_REMEMBERED_PHONE, emptySet()).orEmpty().toMutableSet()
        phones.add(hash)
        boxes.remove(hash)
        p.edit().putStringSet(KEY_REMEMBERED_BOX, boxes).putStringSet(KEY_REMEMBERED_PHONE, phones).apply()
    }

    fun rememberedCount(context: Context): Int {
        val p = prefs(context)
        return p.getStringSet(KEY_REMEMBERED_BOX, emptySet()).orEmpty().size +
            p.getStringSet(KEY_REMEMBERED_PHONE, emptySet()).orEmpty().size
    }

    fun forgetAll(context: Context) {
        prefs(context).edit().remove(KEY_REMEMBERED_BOX).remove(KEY_REMEMBERED_PHONE).apply()
        LegacyBoxLog.add("AiBox", "cleared remembered AI Box devices")
    }
}

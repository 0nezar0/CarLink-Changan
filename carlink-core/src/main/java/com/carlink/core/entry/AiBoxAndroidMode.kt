package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.carlink.core.diagnostics.EventLog
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import java.security.MessageDigest
import java.util.Locale

/**
 * Decides whether a USB Android Auto session is an AI Box in Android mode, so it gets the box's
 * own settings ([com.carlink.core.settings.AiBoxAndroidAutoSettings]).
 *
 * The AI Box in Android mode uses Google's USB VID:PID (18d1:4ee1, then accessory 18d1:2d00/2d01),
 * which real Google Pixel phones also use. Detection therefore never trusts VID:PID alone and uses
 * two layers (plus the Home box button as the sure path):
 * - Layer A ("remember this box"): when started from Home's box button ([markExplicit]), stores
 *   locally only a SHA-256 hash (never raw) of VID:PID + UsbDevice serial + manufacturer + product.
 *   On auto-connect, a matching hash gets the box settings. Missing/unreadable serial is never
 *   hashed or remembered.
 * - Layer B (known-box descriptor list): matches USB manufacturer/product strings against known
 *   box company identifiers. Left empty until a real car log confirms the box's strings.
 *
 * Any unknown device or unreadable serial on auto-connect gets direct settings.
 */
object AiBoxAndroidMode {
    const val BOX = 0x4ee1
    val ACCESSORY = setOf(0x2d00, 0x2d01)
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_EXPLICIT = "usb_explicit_box"
    private const val KEY_REMEMBER_ACCESSORY = "usb_remember_accessory"
    private const val KEY_REMEMBERED_HASHES = "remembered_box_hashes"

    enum class Identity(val logLabel: String) {
        EXPLICIT("explicit"),
        REMEMBERED("remembered"),
        MATCHED("matched"),
        UNKNOWN("unknown"),
        ;
        val isBox: Boolean get() = this != UNKNOWN
    }

    data class UsbDescriptor(
        val vendorId: Int,
        val productId: Int,
        val manufacturer: String?,
        val product: String?,
        val serial: String?,
    ) {
        val vidPid: String get() = "%04x:%04x".format(Locale.US, vendorId, productId)
    }

    data class BoxDescriptorRule(
        val manufacturerContains: String? = null,
        val productContains: String? = null,
    ) {
        fun matches(manufacturer: String?, product: String?): Boolean {
            val mfgOk = manufacturerContains == null ||
                (manufacturer?.contains(manufacturerContains, ignoreCase = true) == true)
            val prodOk = productContains == null ||
                (product?.contains(productContains, ignoreCase = true) == true)
            return (manufacturerContains != null || productContains != null) && mfgOk && prodOk
        }
    }

    /**
     * Layer B known-box descriptor list. Intentionally empty until a car log confirms the real
     * USB manufacturer/product strings the AI Box reports in Android mode.
     */
    val KNOWN_BOX_DESCRIPTORS: List<BoxDescriptorRule> = emptyList()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readDescriptors(context: Context): List<UsbDescriptor> = runCatching {
        context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty().map { d ->
            toDescriptor(d)
        }
    }.getOrDefault(emptyList())

    internal fun toDescriptor(device: UsbDevice): UsbDescriptor = UsbDescriptor(
        vendorId = device.vendorId,
        productId = device.productId,
        manufacturer = runCatching { device.manufacturerName }.getOrNull(),
        product = runCatching { device.productName }.getOrNull(),
        serial = runCatching { device.serialNumber }.getOrNull(),
    )

    /**
     * SHA-256 hex digest of VID:PID + serial + manufacturer + product.
     * Returns null when serial is missing or blank so we never match a device without a serial.
     */
    internal fun fingerprint(d: UsbDescriptor): String? {
        val serial = d.serial?.trim().orEmpty()
        if (serial.isEmpty()) return null
        val mfg = d.manufacturer?.trim().orEmpty()
        val prod = d.product?.trim().orEmpty()
        val payload = "${d.vidPid}|$serial|$mfg|$prod"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    internal fun matchesKnownBox(
        d: UsbDescriptor,
        rules: List<BoxDescriptorRule> = KNOWN_BOX_DESCRIPTORS,
    ): Boolean = rules.any { it.matches(d.manufacturer, d.product) }

    internal fun rememberDescriptors(context: Context, descriptors: List<UsbDescriptor>) {
        val newHashes = descriptors.mapNotNull { fingerprint(it) }
        if (newHashes.isEmpty()) return
        val p = prefs(context)
        val existing = p.getStringSet(KEY_REMEMBERED_HASHES, emptySet()).orEmpty().toMutableSet()
        if (existing.addAll(newHashes)) {
            p.edit().putStringSet(KEY_REMEMBERED_HASHES, existing).commit()
        }
    }

    /** Home's box button started the Android-mode box: sure path and remembers this box's hash. */
    fun markExplicit(context: Context) {
        val descriptors = readDescriptors(context)
        rememberDescriptors(context, descriptors)
        prefs(context).edit()
            .putBoolean(KEY_EXPLICIT, true)
            .putBoolean(KEY_REMEMBER_ACCESSORY, true)
            .commit()
    }

    /** Called by [UsbWatcher] on USB inventory/attach/detach updates. */
    @Synchronized fun onUsbDevicesChanged(context: Context, devices: Collection<UsbDevice>) {
        val descriptors = devices.map { toDescriptor(it) }
        val p = prefs(context)
        if (descriptors.isEmpty()) {
            p.edit().putBoolean(KEY_EXPLICIT, false).putBoolean(KEY_REMEMBER_ACCESSORY, false).commit()
            return
        }
        if (p.getBoolean(KEY_REMEMBER_ACCESSORY, false)) {
            rememberDescriptors(context, descriptors.filter { it.vendorId == 0x18d1 && (it.productId == BOX || it.productId in ACCESSORY) })
        }
    }

    /**
     * Resolves whether the USB Android Auto session starting now is the AI Box and logs the
     * privacy-safe identity line ("box identity: remembered/matched/explicit/unknown").
     */
    fun resolveSession(context: Context): Identity {
        val descriptors = readDescriptors(context)
        val identity = resolve(context, descriptors, aiBoxEnabled = AiBoxVideoProfile.aiBoxEnabled(context))
        logUsbIdentity(descriptors, identity)
        return identity
    }

    internal fun resolve(
        context: Context,
        descriptors: List<UsbDescriptor>,
        aiBoxEnabled: Boolean,
        rules: List<BoxDescriptorRule> = KNOWN_BOX_DESCRIPTORS,
    ): Identity {
        if (!aiBoxEnabled) return Identity.UNKNOWN
        val p = prefs(context)
        if (p.getBoolean(KEY_EXPLICIT, false)) {
            rememberDescriptors(context, descriptors)
            p.edit().putBoolean(KEY_EXPLICIT, false).commit()
            return Identity.EXPLICIT
        }
        val remembered = p.getStringSet(KEY_REMEMBERED_HASHES, emptySet()).orEmpty()
        if (remembered.isNotEmpty() && descriptors.any { d -> fingerprint(d)?.let { it in remembered } == true }) {
            return Identity.REMEMBERED
        }
        if (descriptors.any { matchesKnownBox(it, rules) }) {
            return Identity.MATCHED
        }
        return Identity.UNKNOWN
    }

    private fun logUsbIdentity(descriptors: List<UsbDescriptor>, identity: Identity) {
        val settingsSet = if (identity.isBox) "box" else "direct"
        EventLog.add("AIBox-USB", "box identity: ${identity.logLabel} settings=$settingsSet")
        if (descriptors.isEmpty()) {
            EventLog.add("AA-USB-ID", "box identity: ${identity.logLabel} settings=$settingsSet devices=none")
            return
        }
        descriptors.forEach { d ->
            EventLog.add("AA-USB-ID", formatUsbIdentity(d, identity))
        }
    }

    internal fun formatUsbIdentity(d: UsbDescriptor, identity: Identity): String {
        val settingsSet = if (identity.isBox) "box" else "direct"
        val mfg = sanitizeDescriptor(d.manufacturer)
        val prod = sanitizeDescriptor(d.product)
        val serial = maskSerial(d.serial)
        return "box identity: ${identity.logLabel} settings=$settingsSet vidpid=${d.vidPid} manufacturer=$mfg product=$prod serial=$serial"
    }

    internal fun sanitizeDescriptor(raw: String?): String {
        val cleaned = raw?.trim()?.replace(Regex("[\r\n\t]+"), " ")?.take(64).orEmpty()
        return if (cleaned.isEmpty()) "?" else cleaned
    }

    /** Never logs a raw serial number: keeps at most the last 4 characters. */
    internal fun maskSerial(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return "unreadable"
        return if (s.length > 4) "***${s.takeLast(4)}(len=${s.length})"
        else "***(len=${s.length})"
    }
}

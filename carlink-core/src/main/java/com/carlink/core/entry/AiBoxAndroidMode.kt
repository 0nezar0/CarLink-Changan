package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.carlink.core.diagnostics.EventLog
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Locale

/**
 * Decides whether a USB Android Auto session is an AI Box in Android mode, so it gets the box's
 * own settings ([com.carlink.core.settings.AiBoxAndroidAutoSettings]).
 *
 * The AI Box in Android mode uses Google's USB id (18d1:4ee1, then accessory 18d1:2d00/2d01). A Pixel
 * has the same 4ee1, and every Android phone has 2d00/2d01 in accessory mode, so the id alone never
 * decides. What does:
 * - The driver said so for this session: Home's box button, or "Yes, AI Box". That travels with the
 *   session ([com.carlink.core.connection.SessionRequest.aiBox]), so it holds for its retries, needs no
 *   readable serial, and cannot reach a phone plugged in later.
 * - The device was remembered: a SHA-256 hash of serial + manufacturer + product (never the serial
 *   itself). The product id is left out, because the same device changes it in accessory mode.
 * - Its descriptor strings are in [KNOWN_BOX_DESCRIPTORS] (empty until a car log confirms them).
 *
 * Only the session's own device is looked at. Anything else gets direct's settings.
 */
object AiBoxAndroidMode {
    const val GOOGLE_VENDOR_ID = 0x18d1
    const val BOX = 0x4ee1
    val ACCESSORY = setOf(0x2d00, 0x2d01)
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_REMEMBERED_BOX_HASHES = "remembered_box_hashes"
    private const val KEY_REMEMBERED_PHONE_HASHES = "remembered_phone_hashes"

    enum class Identity(val logLabel: String) {
        EXPLICIT("explicit"),
        REMEMBERED("remembered"),
        MATCHED("matched"),
        PHONE("phone"),
        UNKNOWN("unknown"),
        ;
        val isBox: Boolean get() = this == EXPLICIT || this == REMEMBERED || this == MATCHED
    }

    data class UsbDescriptor(
        val vendorId: Int,
        val productId: Int,
        val manufacturer: String?,
        val product: String?,
        val serial: String?,
        /** The device's place on USB, which changes when it re-enumerates. */
        val name: String = "",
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

    data class PendingPrompt(val hash: String)

    private val _pendingPrompt = MutableStateFlow<PendingPrompt?>(null)
    val pendingPrompt: StateFlow<PendingPrompt?> = _pendingPrompt.asStateFlow()

    /**
     * Layer B known-box descriptor list. Intentionally empty until a car log confirms the real
     * USB manufacturer/product strings the AI Box reports in Android mode.
     */
    val KNOWN_BOX_DESCRIPTORS: List<BoxDescriptorRule> = emptyList()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun toDescriptor(device: UsbDevice): UsbDescriptor = UsbDescriptor(
        vendorId = device.vendorId,
        productId = device.productId,
        manufacturer = runCatching { device.manufacturerName }.getOrNull(),
        product = runCatching { device.productName }.getOrNull(),
        serial = runCatching { device.serialNumber }.getOrNull(),
        name = device.deviceName,
    )

    /** Google's id as the AI Box shows it, before or after the accessory switch. */
    internal fun isCandidate(vendorId: Int, productId: Int): Boolean =
        vendorId == GOOGLE_VENDOR_ID && (productId == BOX || productId in ACCESSORY)

    /**
     * The devices this session can be on: the attached one while it is still there, otherwise (started
     * from Home, or re-enumerated since) every device with the box's id.
     */
    internal fun sessionDevices(devices: List<UsbDescriptor>, attachedName: String?): List<UsbDescriptor> =
        attachedName?.let { a -> devices.firstOrNull { it.name == a } }?.let(::listOf)
            ?: devices.filter { isCandidate(it.vendorId, it.productId) }

    /**
     * SHA-256 hex digest of serial + manufacturer + product.
     * Null when the serial is missing or blank, so a device without one is never matched.
     */
    internal fun fingerprint(d: UsbDescriptor): String? {
        val serial = d.serial?.trim().orEmpty()
        if (serial.isEmpty()) return null
        val payload = "$serial|${d.manufacturer?.trim().orEmpty()}|${d.product?.trim().orEmpty()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    internal fun matchesKnownBox(
        d: UsbDescriptor,
        rules: List<BoxDescriptorRule> = KNOWN_BOX_DESCRIPTORS,
    ): Boolean = rules.any { it.matches(d.manufacturer, d.product) }

    internal fun remember(context: Context, hash: String, asBox: Boolean) {
        val p = prefs(context)
        val boxes = p.getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty()
        val phones = p.getStringSet(KEY_REMEMBERED_PHONE_HASHES, emptySet()).orEmpty()
        p.edit()
            .putStringSet(KEY_REMEMBERED_BOX_HASHES, if (asBox) boxes + hash else boxes - hash)
            .putStringSet(KEY_REMEMBERED_PHONE_HASHES, if (asBox) phones - hash else phones + hash)
            .commit()
    }

    /**
     * The driver answered the prompt: "Yes, AI Box" (true) or "No, phone" (false). Remembers the device
     * the question was about, whatever is plugged in now. True when there was a question to answer.
     */
    fun answerPrompt(context: Context, isBox: Boolean): Boolean {
        val prompt = _pendingPrompt.value ?: return false
        _pendingPrompt.value = null
        remember(context, prompt.hash, isBox)
        EventLog.add("AIBox-USB", "box identity: prompt=${if (isBox) "box" else "phone"} (remembered)")
        return true
    }

    /** User dismissed the prompt: direct for this session, ask again next time. */
    fun dismissPrompt() {
        if (_pendingPrompt.value != null) {
            _pendingPrompt.value = null
            EventLog.add("AIBox-USB", "box identity: prompt=dismissed")
        }
    }

    /** The driver has said of some device that it is an AI Box. */
    internal fun boxRemembered(context: Context): Boolean =
        prefs(context).getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty().isNotEmpty()

    /** Number of remembered USB device hashes (both box and phone). */
    fun rememberedCount(context: Context): Int {
        val p = prefs(context)
        val boxes = p.getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty()
        val phones = p.getStringSet(KEY_REMEMBERED_PHONE_HASHES, emptySet()).orEmpty()
        return boxes.size + phones.size
    }

    /** Clears all remembered USB devices so CarLink asks again on the next USB connection. */
    fun forgetRemembered(context: Context) {
        prefs(context).edit()
            .remove(KEY_REMEMBERED_BOX_HASHES)
            .remove(KEY_REMEMBERED_PHONE_HASHES)
            .commit()
        AiBoxIphoneMode.forget(context)
        _pendingPrompt.value = null
        EventLog.add("AIBox-USB", "box identity: forgotten")
    }

    /**
     * Resolves whether the USB Android Auto session starting now is the AI Box and logs the
     * privacy-safe identity line ("box identity: remembered/matched/explicit/phone/unknown").
     * [confirmed]: the driver started or confirmed this session as the box. [attached]: its device, when known.
     */
    fun resolveSession(context: Context, confirmed: Boolean, attached: UsbDevice?): Identity {
        val devices = runCatching {
            context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty().map(::toDescriptor)
        }.getOrDefault(emptyList())
        val descriptors = sessionDevices(devices, attached?.deviceName)
        val identity = resolve(context, descriptors, AiBoxVideoProfile.aiBoxEnabled(context), confirmed)
        logUsbIdentity(descriptors, identity)
        return identity
    }

    internal fun resolve(
        context: Context,
        descriptors: List<UsbDescriptor>,
        aiBoxEnabled: Boolean,
        confirmed: Boolean = false,
        rules: List<BoxDescriptorRule> = KNOWN_BOX_DESCRIPTORS,
    ): Identity {
        // A question left from an earlier session is about another start.
        _pendingPrompt.value = null
        if (!aiBoxEnabled) return Identity.UNKNOWN
        // Two devices that could be the box: which one the session gets is not known here.
        val device = descriptors.singleOrNull()?.takeIf { isCandidate(it.vendorId, it.productId) }
        val hash = device?.let(::fingerprint)
        if (confirmed) {
            hash?.let { remember(context, it, asBox = true) }
            return Identity.EXPLICIT
        }
        if (device == null) return Identity.UNKNOWN
        val p = prefs(context)
        return when {
            hash != null && hash in p.getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty() -> Identity.REMEMBERED
            hash != null && hash in p.getStringSet(KEY_REMEMBERED_PHONE_HASHES, emptySet()).orEmpty() -> Identity.PHONE
            matchesKnownBox(device, rules) -> Identity.MATCHED
            else -> {
                // Asked only for 4ee1 (any Android phone looks like the box in accessory mode) and only
                // with a readable serial, so the answer can be remembered.
                if (hash != null && device.productId == BOX) _pendingPrompt.value = PendingPrompt(hash)
                Identity.UNKNOWN
            }
        }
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
        val serialEmpty = d.serial.isNullOrBlank()
        val serial = maskSerial(d.serial)
        return "box identity: ${identity.logLabel} settings=$settingsSet vidpid=${d.vidPid} manufacturer=$mfg product=$prod serialEmpty=$serialEmpty serial=$serial"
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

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
 * The AI Box in Android mode uses Google's USB VID:PID (18d1:4ee1, then accessory 18d1:2d00/2d01),
 * which real Google Pixel phones also use. Detection therefore never trusts VID:PID alone and uses
 * two layers (plus the Home box button as the sure path):
 * - Layer A ("remember this box" + user prompt): stores locally only a SHA-256 hash (never raw) of
 *   VID:PID + UsbDevice serial + manufacturer + product. Starting from Home's box button remembers
 *   the device as a box. On auto-connect of an unremembered Google (18d1) USB device with a
 *   readable serial, CarLink asks once ("Yes, AI Box" / "No, phone"); "Yes" remembers it as a box,
 *   "No" remembers it as a phone (direct, never asked again), and dismissing leaves it direct for
 *   this session and asks again next time.
 * - Layer B (known-box descriptor list): matches USB manufacturer/product strings against known
 *   box company identifiers. Left empty until a real car log confirms the box's strings.
 *
 * Any unknown device or unreadable serial on auto-connect gets direct settings.
 */
object AiBoxAndroidMode {
    const val GOOGLE_VENDOR_ID = 0x18d1
    const val BOX = 0x4ee1
    val ACCESSORY = setOf(0x2d00, 0x2d01)
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_EXPLICIT = "usb_explicit_box"
    private const val KEY_REMEMBER_ACCESSORY = "usb_remember_accessory"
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

    data class PendingPrompt(val hashes: Set<String>)

    private val _pendingPrompt = MutableStateFlow<PendingPrompt?>(null)
    val pendingPrompt: StateFlow<PendingPrompt?> = _pendingPrompt.asStateFlow()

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

    internal fun rememberHashes(context: Context, hashes: Collection<String>, asBox: Boolean) {
        if (hashes.isEmpty()) return
        val p = prefs(context)
        val boxSet = p.getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty().toMutableSet()
        val phoneSet = p.getStringSet(KEY_REMEMBERED_PHONE_HASHES, emptySet()).orEmpty().toMutableSet()
        if (asBox) {
            boxSet.addAll(hashes)
            phoneSet.removeAll(hashes.toSet())
        } else {
            phoneSet.addAll(hashes)
            boxSet.removeAll(hashes.toSet())
        }
        p.edit()
            .putStringSet(KEY_REMEMBERED_BOX_HASHES, boxSet)
            .putStringSet(KEY_REMEMBERED_PHONE_HASHES, phoneSet)
            .commit()
    }

    internal fun rememberDescriptors(context: Context, descriptors: List<UsbDescriptor>, asBox: Boolean = true) {
        rememberHashes(context, descriptors.mapNotNull { fingerprint(it) }, asBox)
    }

    /** Home's box button started the Android-mode box: sure path and remembers this box's hash. */
    fun markExplicit(context: Context) {
        val descriptors = readDescriptors(context)
        rememberDescriptors(context, descriptors, asBox = true)
        _pendingPrompt.value = null
        prefs(context).edit()
            .putBoolean(KEY_EXPLICIT, true)
            .putBoolean(KEY_REMEMBER_ACCESSORY, true)
            .commit()
    }

    /** User answered the head-unit prompt: "Yes, AI Box" (true) or "No, phone" (false). Returns true once. */
    fun answerPrompt(context: Context, isBox: Boolean): Boolean {
        val prompt = _pendingPrompt.value ?: return false
        _pendingPrompt.value = null
        val currentHashes = readDescriptors(context)
            .filter { it.vendorId == GOOGLE_VENDOR_ID }
            .mapNotNull { fingerprint(it) }
        rememberHashes(context, prompt.hashes + currentHashes, asBox = isBox)
        if (isBox) {
            prefs(context).edit().putBoolean(KEY_REMEMBER_ACCESSORY, true).commit()
        }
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
            .putBoolean(KEY_EXPLICIT, false)
            .putBoolean(KEY_REMEMBER_ACCESSORY, false)
            .commit()
        _pendingPrompt.value = null
        EventLog.add("AIBox-USB", "box identity: forgotten")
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
            rememberDescriptors(
                context,
                descriptors.filter { it.vendorId == GOOGLE_VENDOR_ID && (it.productId == BOX || it.productId in ACCESSORY) },
                asBox = true,
            )
        }
    }

    /**
     * Resolves whether the USB Android Auto session starting now is the AI Box and logs the
     * privacy-safe identity line ("box identity: remembered/matched/explicit/phone/unknown").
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
        if (!aiBoxEnabled) {
            _pendingPrompt.value = null
            return Identity.UNKNOWN
        }
        val p = prefs(context)
        if (p.getBoolean(KEY_EXPLICIT, false)) {
            rememberDescriptors(context, descriptors, asBox = true)
            p.edit().putBoolean(KEY_EXPLICIT, false).commit()
            _pendingPrompt.value = null
            return Identity.EXPLICIT
        }
        val rememberedBoxes = p.getStringSet(KEY_REMEMBERED_BOX_HASHES, emptySet()).orEmpty()
        if (rememberedBoxes.isNotEmpty() && descriptors.any { d -> fingerprint(d)?.let { it in rememberedBoxes } == true }) {
            _pendingPrompt.value = null
            return Identity.REMEMBERED
        }
        val rememberedPhones = p.getStringSet(KEY_REMEMBERED_PHONE_HASHES, emptySet()).orEmpty()
        if (rememberedPhones.isNotEmpty() && descriptors.any { d -> fingerprint(d)?.let { it in rememberedPhones } == true }) {
            _pendingPrompt.value = null
            return Identity.PHONE
        }
        if (descriptors.any { matchesKnownBox(it, rules) }) {
            _pendingPrompt.value = null
            return Identity.MATCHED
        }
        // Only ask for Google-ID (18d1) USB devices with a readable serial so we can remember the answer.
        val candidateHashes = descriptors
            .filter { it.vendorId == GOOGLE_VENDOR_ID }
            .mapNotNull { fingerprint(it) }
            .toSet()
        if (candidateHashes.isNotEmpty()) {
            _pendingPrompt.value = PendingPrompt(candidateHashes)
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

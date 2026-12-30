package com.carlink.legacy.connection

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Context
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.compat.BluetoothCompat
import com.shilapi.xcertplay.fetchSystemBluetoothDevices
import com.shilapi.xcertplay.isBluetoothDeviceConnected
import com.shilapi.xcertplay.mirroring.PhoneKind
import java.util.Locale
import java.util.UUID

/** A phone whose Bluetooth is connected to this screen. */
data class LinkedPhone(val address: String, val name: String?, val kind: PhoneKind)

/**
 * Which phone is there and whether it is an iPhone or an Android phone, as modern CarLink decides it: the
 * services only one kind publishes, what ran here before, then weaker signs and the name. The rules follow
 * F-e-n-y-x's CarLink (KindEvidence, 35d55841 and 287be846).
 */
object PhoneLink {
    private val IAP2: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
    private val ANDROID_AUTO: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
    /** "Bluetooth share": every Android phone publishes it, iOS never has. */
    private val OBJECT_PUSH: UUID = UUID.fromString("00001105-0000-1000-8000-00805f9b34fb")
    private val IPHONE_NAME = Regex("iphone|آيفون|ايفون", RegexOption.IGNORE_CASE)

    /** Words and model numbers of Android phones' own default names, as official CarLink Box knows them. */
    private val ANDROID_WORDS = setOf(
        "android", "xiaomi", "redmi", "poco", "galaxy", "samsung", "pixel", "oneplus", "huawei", "honor",
        "oppo", "vivo", "iqoo", "realme", "motorola", "moto", "nokia", "xperia", "infinix", "tecno",
        "zte", "nubia", "lenovo", "zenfone", "meizu", "fairphone",
    )
    private val ANDROID_MODEL = Regex("""^(sm-[a-z]\d|gt-[a-z]\d|cph\d{4}|rmx\d{4})""")
    private val WORD_BREAK = Regex("""[^\p{L}\p{N}]+""")

    private fun androidName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return ANDROID_MODEL.containsMatchIn(lower) || lower.split(WORD_BREAK).any { it in ANDROID_WORDS }
    }

    /**
     * Null when nothing says which kind it is; the driver is asked then. [remembered]: the driver said so,
     * or it ran here before. Same evidence as official CarLink Box's PhoneClassifier.
     */
    fun kindOf(name: String?, services: Set<UUID>, remembered: PhoneKind?): PhoneKind? = when {
        // Only Android phones publish this one; an Android app may publish iAP2's as well.
        ANDROID_AUTO in services -> PhoneKind.ANDROID
        IAP2 in services -> PhoneKind.IPHONE
        remembered != null -> remembered
        name != null && IPHONE_NAME.containsMatchIn(name) -> PhoneKind.IPHONE
        OBJECT_PUSH in services -> PhoneKind.ANDROID
        name != null && androidName(name) -> PhoneKind.ANDROID
        else -> null
    }

    /** Keeps [kind] for this phone, and takes it out of the other kind's list. */
    fun remember(context: Context, address: String, name: String?, kind: PhoneKind) {
        if (kind == PhoneKind.IPHONE) {
            LegacySettingsPrefs.androidPhones(context).filter { it.address.equals(address, ignoreCase = true) }
                .forEach { LegacySettingsPrefs.forgetAndroidPhone(context, it) }
            DiPlayPreferences.savePhone(context, address, name.orEmpty())
        } else {
            DiPlayPreferences.removeKnownPhone(context, address)
            LegacySettingsPrefs.setAndroidPhone(context, address, name)
        }
    }

    private fun remembered(context: Context, address: String): PhoneKind? = when {
        DiPlayPreferences.knownPhones(context).any { it.address.equals(address, ignoreCase = true) } -> PhoneKind.IPHONE
        LegacySettingsPrefs.androidPhones(context).any { it.address.equals(address, ignoreCase = true) } -> PhoneKind.ANDROID
        else -> null
    }

    /**
     * Once: up to 19009 "Pair a phone" saved every phone as an iPhone, an Android one too, and it stayed one.
     * Those that nothing shows to be an iPhone are forgotten here; the driver is asked when they are used.
     */
    fun dropUnprovenIphones(context: Context) {
        if (LegacySettingsPrefs.iphonesChecked(context)) return
        for (phone in DiPlayPreferences.knownPhones(context)) {
            val device = runCatching { BluetoothCompat.getAdapter(context)?.getRemoteDevice(phone.address) }.getOrNull()
            val proven = kindOf(phone.name, device?.let(::servicesOf).orEmpty(), null) == PhoneKind.IPHONE
            if (!proven) DiPlayPreferences.removeKnownPhone(context, phone.address)
        }
        LegacySettingsPrefs.setIphonesChecked(context)
    }

    /** With several phones there: the kind used last, and of those the phone used last. */
    fun choose(phones: List<LinkedPhone>, lastKind: PhoneKind, lastAddress: String?): LinkedPhone? =
        phones.sortedWith(compareByDescending<LinkedPhone> { it.kind == lastKind }
            .thenByDescending { it.address.equals(lastAddress, ignoreCase = true) }).firstOrNull()

    fun choose(context: Context, phones: List<LinkedPhone>): LinkedPhone? {
        val android = LegacySettingsPrefs.selectedEngine(context) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO
        return choose(phones, if (android) PhoneKind.ANDROID else PhoneKind.IPHONE,
            if (android) LegacySettingsPrefs.androidPhoneAddress(context) else DiPlayPreferences.phoneAddress(context))
    }

    @SuppressLint("MissingPermission") // Callers check; a refusal reads as "not known".
    fun kindOf(context: Context, device: BluetoothDevice, services: Set<UUID> = servicesOf(device)): PhoneKind? {
        if (!maybePhone(device)) return null
        return kindOf(nameOf(device), services, remembered(context, device.address))
    }

    /** False only when Android says it is something else, such as a headset. */
    @SuppressLint("MissingPermission")
    fun maybePhone(device: BluetoothDevice): Boolean = when (runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()) {
        null, BluetoothClass.Device.Major.PHONE, BluetoothClass.Device.Major.UNCATEGORIZED -> true
        else -> false
    }

    /** True when Android says it is a phone. */
    @SuppressLint("MissingPermission")
    fun isPhone(device: BluetoothDevice): Boolean =
        runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull() == BluetoothClass.Device.Major.PHONE

    @SuppressLint("MissingPermission")
    fun nameOf(device: BluetoothDevice): String? = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }

    @SuppressLint("MissingPermission")
    private fun servicesOf(device: BluetoothDevice): Set<UUID> =
        runCatching { device.uuids?.map { it.uuid }?.toSet() }.getOrNull().orEmpty()

    /** What the phone itself shows, whatever was remembered for it. */
    fun evidence(context: Context, address: String, name: String?): PhoneKind? {
        val device = runCatching { BluetoothCompat.getAdapter(context)?.getRemoteDevice(address) }.getOrNull()
        return kindOf(name, device?.let(::servicesOf).orEmpty(), null)
    }

    /** A phone connected over Bluetooth now; [kind] is null when only the driver can say it. */
    class Present(val address: String, val name: String, val kind: PhoneKind?)

    /** The phones connected over Bluetooth now. Slow: it waits for the system's Bluetooth profiles. */
    fun present(context: Context): List<Present> {
        val adapter = BluetoothCompat.getAdapter(context)
        return context.fetchSystemBluetoothDevices(adapter).filter { it.isConnected }.mapNotNull { found ->
            val device = runCatching { adapter?.getRemoteDevice(found.address) }.getOrNull()
            if (device != null && !maybePhone(device)) return@mapNotNull null
            // A USB Bluetooth stick has its own list; Android knows neither services nor type of its phones.
            Present(found.address, found.name, device?.let { kindOf(context, it) }
                ?: if (device?.bluetoothClassUnknown() != false) kindOf(found.name, emptySet(), remembered(context, found.address)) else null)
        }
    }

    /** Those of [present] whose kind is known. */
    fun linked(context: Context): List<LinkedPhone> =
        present(context).mapNotNull { p -> p.kind?.let { LinkedPhone(p.address, p.name, it) } }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.bluetoothClassUnknown() = runCatching { bluetoothClass }.getOrNull() == null

    /** The one Android phone connected now, when Android can say so at once. */
    @SuppressLint("MissingPermission")
    fun linkedAndroid(context: Context): LinkedPhone? = runCatching {
        BluetoothCompat.getAdapter(context)?.bondedDevices.orEmpty()
            .filter { context.isBluetoothDeviceConnected(it) && kindOf(context, it) == PhoneKind.ANDROID }
            .singleOrNull()?.let { LinkedPhone(it.address, nameOf(it), PhoneKind.ANDROID) }
    }.getOrNull()
}

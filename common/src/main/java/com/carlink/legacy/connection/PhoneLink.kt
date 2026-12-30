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
import java.util.UUID

/** A phone whose Bluetooth is connected to this screen. */
data class LinkedPhone(val address: String, val name: String?, val kind: PhoneKind)

/**
 * Which phone is there and whether it is an iPhone or an Android phone, as modern CarLink decides it: what
 * ran here before, then the services the phone publishes, then a clear name. The rules follow
 * F-e-n-y-x's CarLink (KindEvidence, 35d55841 and 287be846).
 */
object PhoneLink {
    private val IAP2: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
    private val ANDROID_AUTO: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
    private val IPHONE_NAME = Regex("iphone", RegexOption.IGNORE_CASE)

    /** Whole model names only: a brand word can be anybody's phone name. */
    private val ANDROID_NAME = Regex(
        """\bsm-[a-z]\d{3}|\bgalaxy (([samfj]|note ?)\d{1,2}|z ?(fold|flip) ?\d|note \d{1,2})|\bpixel \d|\bs2\d (ultra|fe)\b""",
        RegexOption.IGNORE_CASE)

    /** Null when nothing says which kind it is. [savedIphone]: the driver chose it, or it ran CarPlay here. */
    fun kindOf(name: String?, services: Set<UUID>, savedIphone: Boolean): PhoneKind? {
        val iphoneName = name != null && IPHONE_NAME.containsMatchIn(name)
        val androidName = name != null && ANDROID_NAME.containsMatchIn(name)
        return when {
            savedIphone -> PhoneKind.IPHONE
            // Only Android phones publish this one; an Android app may publish iAP2's as well.
            ANDROID_AUTO in services -> PhoneKind.ANDROID
            IAP2 in services -> PhoneKind.IPHONE
            iphoneName != androidName -> if (iphoneName) PhoneKind.IPHONE else PhoneKind.ANDROID
            else -> null
        }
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
        return kindOf(nameOf(device), services, isSavedIphone(context, device.address))
    }

    /** False only when Android says it is something else, such as a headset. */
    @SuppressLint("MissingPermission")
    fun maybePhone(device: BluetoothDevice): Boolean = when (runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()) {
        null, BluetoothClass.Device.Major.PHONE, BluetoothClass.Device.Major.UNCATEGORIZED -> true
        else -> false
    }

    @SuppressLint("MissingPermission")
    fun nameOf(device: BluetoothDevice): String? = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }

    @SuppressLint("MissingPermission")
    private fun servicesOf(device: BluetoothDevice): Set<UUID> =
        runCatching { device.uuids?.map { it.uuid }?.toSet() }.getOrNull().orEmpty()

    private fun isSavedIphone(context: Context, address: String) =
        DiPlayPreferences.knownPhones(context).any { it.address.equals(address, ignoreCase = true) }

    /** The phones connected over Bluetooth now. Slow: it waits for the system's Bluetooth profiles. */
    fun linked(context: Context): List<LinkedPhone> {
        val adapter = BluetoothCompat.getAdapter(context)
        return context.fetchSystemBluetoothDevices(adapter).filter { it.isConnected }.mapNotNull { found ->
            val device = runCatching { adapter?.getRemoteDevice(found.address) }.getOrNull()
            // A USB Bluetooth stick has its own list; Android knows neither services nor type of its phones.
            val kind = device?.let { kindOf(context, it) }
                ?: if (device?.bluetoothClassUnknown() != false) kindOf(found.name, emptySet(), isSavedIphone(context, found.address)) else null
            kind?.let { LinkedPhone(found.address, found.name, it) }
        }
    }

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

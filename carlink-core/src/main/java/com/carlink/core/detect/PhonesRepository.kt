package com.carlink.core.detect

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.carlink.core.core.PhoneKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A phone paired with the car, as Home lists it (DESIGN_SPEC §4.3). */
data class PairedPhone(
    val address: String,
    val name: String,
    val kind: PhoneKind,
    /** Its Bluetooth is connected to the car right now (hands-free or media). */
    val connected: Boolean,
)

/** Whether CarLink can list phones at all. */
enum class BluetoothAvailability { READY, OFF, NO_PERMISSION, UNSUPPORTED }

/**
 * Bonded phones with their kind and presence, refreshed on Bluetooth broadcasts while
 * [start]ed. Main process only.
 *
 * On a stereo whose Bluetooth is an external module ([viaModule]), phones pair with the module,
 * not with Android, so the list also holds every phone CarLink knows ([KnownPhones]) and is
 * available with Android's Bluetooth off.
 */
class PhonesRepository(
    context: Context,
    private val viaModule: () -> Boolean = { com.carlink.core.connection.DeviceEnvironment.moduleCarriesBluetooth(context) },
) {
    private val app = context.applicationContext
    private val knownPhones = KnownPhones(app)
    private val paths = com.carlink.core.connection.PathMemory(app)
    private val adapter: BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    private val _phones = MutableStateFlow<List<PairedPhone>>(emptyList())
    val phones: StateFlow<List<PairedPhone>> = _phones.asStateFlow()

    private val _availability = MutableStateFlow(BluetoothAvailability.READY)
    val availability: StateFlow<BluetoothAvailability> = _availability.asStateFlow()

    private val connected = mutableSetOf<String>()
    private val proxies = mutableMapOf<Int, BluetoothProfile>()
    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> address(intent)?.let { connected += KnownPhones.normalize(it) }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> address(intent)?.let { connected -= KnownPhones.normalize(it) }
                BluetoothAdapter.ACTION_STATE_CHANGED -> if (adapter?.isEnabled == true) queryConnected() else connected.clear()
                BluetoothDevice.ACTION_UUID -> rememberFromRecords(intent) // CarLink: a phone paired outside the setup
            }
            refresh()
        }
    }

    /** Identity token for BluetoothProfileSupport; avoids holding this repository and the this/this@ trap. */
    private val btOwner = Any()

    /** The listener of the running start(); a callback from any other one is late and dropped. */
    private var currentListener: BluetoothProfile.ServiceListener? = null

    /** Every proxy close goes through here; the test swaps it to record what was closed. */
    @VisibleForTesting
    internal var closeProxy: (Int, BluetoothProfile) -> Unit =
        { profile, proxy -> adapter?.closeProfileProxy(profile, proxy) }

    @VisibleForTesting
    internal val listenerForTest: BluetoothProfile.ServiceListener? get() = currentListener

    @VisibleForTesting
    internal fun proxiesForTest(): Map<Int, BluetoothProfile> = proxies.toMap()

    private fun newProfileListener() = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (this !== currentListener) { // a callback from an old session or after stop()
                runCatching { closeProxy(profile, proxy) }
                return
            }
            BluetoothProfileSupport.onProxyConnected(profile, btOwner)
            val old = proxies.put(profile, proxy)
            if (old != null && old !== proxy) { // Android hands back the same object on a rebind: not closed
                runCatching { closeProxy(profile, old) }
            }
            queryConnected()
            refresh()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (this !== currentListener) return
            BluetoothProfileSupport.onProxyDisconnected(profile, btOwner)
            proxies.remove(profile)
        }
    }

    fun start() {
        if (started) return
        started = true
        BluetoothProfileSupport.onStarted(btOwner)
        val listener = newProfileListener()
        currentListener = listener
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        // Before any proxy request, on this thread: requestProxy reads its verdicts.
        BluetoothProfileSupport.ensure(app)
        if (hasPermission()) {
            runCatching {
                requestProxy(BluetoothProfile.HEADSET, listener)
                requestProxy(BluetoothProfile.A2DP, listener)
            }
        }
        refresh()
        runCatching { BluetoothDiagnostics.onRepositoryStarted(app) }
    }

    fun stop() {
        if (!started) return
        currentListener = null // first: any callback after this is closed or dropped
        started = false
        runCatching { app.unregisterReceiver(receiver) }
        // closeProfileProxy can call onServiceDisconnected straight away, which removes from
        // proxies; closing a copy keeps that from throwing ConcurrentModificationException.
        val open = proxies.toMap()
        proxies.clear()
        open.forEach { (profile, proxy) -> runCatching { closeProxy(profile, proxy) } }
        BluetoothProfileSupport.onStopped(btOwner)
        runCatching { BluetoothDiagnostics.onRepositoryStopped() }
    }

    /** Asks for a profile proxy unless this OS cannot serve the profile (no futile bind). */
    private fun requestProxy(profile: Int, listener: BluetoothProfile.ServiceListener) {
        if (!BluetoothProfileSupport.shouldRequestProxy(profile)) return
        val bt = adapter ?: return
        val asked = runCatching { bt.getProfileProxy(app, listener, profile) }.getOrNull()
        BluetoothProfileSupport.afterRequest(profile, asked, btOwner)
    }

    /**
     * The driver forgot this phone: CarLink drops its type, name and connection history and asks
     * Android to unpair it (hidden `removeBond`, allowed on most head units). Returns whether
     * Android's pairing is gone (true when there was none).
     */
    @SuppressLint("MissingPermission")
    fun forget(address: String): Boolean {
        knownPhones.forget(address)
        paths.forget(address)
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
        val bonded = hasPermission() && device != null &&
            runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
        val unpaired = !bonded || runCatching {
            BluetoothDevice::class.java.getMethod("removeBond").invoke(device) as? Boolean == true
        }.getOrDefault(false)
        refresh()
        return unpaired
    }

    /**
     * CarLink: a fresh SDP answer for a paired phone. When its records decide the kind
     * ([PhoneClassifier.classifyBluetooth]), it is remembered, so the list does not fall back to
     * "unknown" when Android's cache is thinner later.
     */
    @SuppressLint("MissingPermission")
    private fun rememberFromRecords(intent: Intent) {
        if (!hasPermission()) return
        val device = runCatching {
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        }.getOrNull() ?: return
        if (runCatching { device.bondState }.getOrNull() != BluetoothDevice.BOND_BONDED || !isPhone(device)) return
        val records = runCatching {
            @Suppress("DEPRECATION") intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                ?.filterIsInstance<android.os.ParcelUuid>()?.map { it.uuid }
        }.getOrNull().orEmpty().toSet()
        val address = KnownPhones.normalize(device.address)
        val info = PhoneClassifier.BluetoothDeviceInfo(address, runCatching { device.name }.getOrNull(), records,
            runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull())
        val kind = PhoneClassifier.classifyBluetooth(info, knownPhones.kindOf(address))
        if (PhoneClassifier.isProof(info, kind) && knownPhones.kindOf(address) != kind) knownPhones.remember(address, kind)
    }

    /** The driver corrected the detected type (Phone detail). */
    fun setKind(address: String, kind: PhoneKind) {
        knownPhones.remember(address, kind)
        refresh()
    }

    @SuppressLint("MissingPermission") // hasPermission() checked first.
    fun refresh() {
        _availability.value = when {
            adapter == null -> BluetoothAvailability.UNSUPPORTED
            !hasPermission() -> BluetoothAvailability.NO_PERMISSION
            !adapter.isEnabled -> BluetoothAvailability.OFF
            else -> BluetoothAvailability.READY
        }
        val module = runCatching(viaModule).getOrDefault(false)
        val androidReady = _availability.value == BluetoothAvailability.READY
        if (module) _availability.value = BluetoothAvailability.READY
        if (!androidReady && !module) {
            _phones.value = emptyList()
            return
        }
        val bonded = if (androidReady) runCatching { adapter!!.bondedDevices }.getOrNull().orEmpty() else emptySet()
        val listed = bonded
            .filter { device -> isPhone(device) }
            .map { device ->
                val address = KnownPhones.normalize(device.address)
                val info = PhoneClassifier.BluetoothDeviceInfo(
                    address = address,
                    name = runCatching { device.name }.getOrNull(),
                    uuids = runCatching { device.uuids?.map { it.uuid }?.toSet() }.getOrNull().orEmpty(),
                    majorClass = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull(),
                )
                knownPhones.rememberName(address, info.name)
                PairedPhone(
                    address = address,
                    name = info.name?.takeIf { it.isNotBlank() } ?: knownPhones.nameOf(address) ?: address,
                    kind = PhoneClassifier.classifyBluetooth(info, knownPhones.kindOf(address)),
                    connected = address in connected,
                )
            }
        _phones.value = distinguishSameNames(if (module) listed + modulePhones(listed.map { it.address }.toSet()) else listed)
            .sortedWith(compareByDescending<PairedPhone> { it.connected }.thenBy { it.name.lowercase() })
    }

    /**
     * Phones CarLink knows that Android's paired list lacks (they paired with the stereo's module):
     * only those that connected wirelessly here before, or the last phone. Every phone ever seen
     * listed stale entries with the same name ("iPhone" twice, one that could not connect).
     */
    private fun modulePhones(listed: Set<String>): List<PairedPhone> = knownPhones.all()
        .filterKeys { it !in listed }
        .filterValues { it != PhoneKind.UNKNOWN }
        .filter { (address, kind) ->
            address.equals(com.carlink.core.connection.DeviceEnvironment.lastPhoneAddress(app), ignoreCase = true) ||
                kind.engine?.let { paths.lastWorking(it, address) } != null
        }
        .map { (address, kind) ->
            PairedPhone(address, knownPhones.nameOf(address) ?: if (kind == PhoneKind.IPHONE) "iPhone" else "Android phone",
                kind, connected = false)
        }

    companion object {
        /** Phones sharing a name ("iPhone") get the end of their address, so the driver can tell them apart. */
        fun distinguishSameNames(phones: List<PairedPhone>): List<PairedPhone> {
            val counts = phones.groupingBy { it.name.trim().lowercase() }.eachCount()
            return phones.map { phone ->
                if ((counts[phone.name.trim().lowercase()] ?: 0) < 2) phone
                else phone.copy(name = "${phone.name} · …${phone.address.takeLast(5)}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryConnected() {
        if (!hasPermission()) return
        proxies.values.forEach { proxy ->
            runCatching { proxy.connectedDevices }.getOrNull()?.forEach { connected += KnownPhones.normalize(it.address) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun isPhone(device: BluetoothDevice): Boolean {
        // A Bluetooth Low Energy-only device (a car's "CAR-BT BLE" key, a tag) has no hands-free or
        // RFCOMM: it was listed and woken as the Android phone (issue #18).
        if (runCatching { device.type }.getOrNull() == BluetoothDevice.DEVICE_TYPE_LE) return false
        val major = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()
        return major == null || major == BluetoothClass.Device.Major.PHONE || major == BluetoothClass.Device.Major.UNCATEGORIZED
    }

    private fun hasPermission() = Build.VERSION.SDK_INT < 31 ||
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun address(intent: Intent): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)?.address
        else @Suppress("DEPRECATION") intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.address
    }.getOrNull()
}

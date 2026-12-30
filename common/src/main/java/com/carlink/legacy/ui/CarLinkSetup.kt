package com.carlink.legacy.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.PhoneLink
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.compat.BluetoothCompat
import com.shilapi.xcertplay.mirroring.PhoneKind

/**
 * Drives the first-time setup, as official CarLink Box's SetupScreen and PairingSession do: "Allow all"
 * walks through every missing item, one system screen after the other, and a phone that pairs while the
 * pairing step is open is recognised and connected.
 */
internal class CarLinkSetup(
    private val activity: Activity,
    palette: CarLinkPalette,
    start: SetupStep,
    private val host: Host,
) : CarLinkSetupLayout.Callbacks {
    interface Host {
        fun finished()
        fun editNetwork(sameWifi: Boolean)
        /** Remembers the phone and connects it; a null kind is asked first. */
        fun onPhone(phone: SetupPhone)
        /** Android shows no question any more; only the app's page in its settings helps. */
        fun openAppSettings()
    }

    var step = start
        private set
    val view = CarLinkSetupLayout(activity, palette, this) // its activity already has CarLink's size

    private val main = Handler(Looper.getMainLooper())
    private var cable = false
    private var pairing: String? = null
    private var phoneName: String? = null
    private var askedVisible = false
    /** "Allow all" is under way: the items already asked, so that a refusal is not asked again. */
    private var chain: Set<SetupItem>? = null
    private var listening = false
    /** The phone that has just paired, until its kind is known. */
    private var paired: BluetoothDevice? = null

    private val bluetooth = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            when (intent.action) {
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (device != null && PhoneLink.maybePhone(device)) {
                    when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                        BluetoothDevice.BOND_BONDING -> pairing = PhoneLink.nameOf(device).orEmpty()
                        BluetoothDevice.BOND_BONDED -> {
                            pairing = null
                            paired = device
                            // Its services say which kind it is; they may take a moment.
                            if (!use(device, last = false)) {
                                runCatching { device.fetchUuidsWithSdp() }
                                main.postDelayed({ if (paired === device) use(device, last = true) }, KIND_WAIT_MILLIS)
                            }
                        }
                        else -> pairing = null
                    }
                }
                BluetoothDevice.ACTION_UUID -> paired?.let { if (it.address == device?.address) use(it, last = false) }
            }
            refresh()
        }
    }

    init { listen(); refresh() }

    private fun use(device: BluetoothDevice, last: Boolean): Boolean {
        val name = PhoneLink.nameOf(device) ?: device.address
        val kind = PhoneLink.evidence(activity, device.address, name)
        if (kind == null && !last) return false
        paired = null
        if (step == SetupStep.PAIR) host.onPhone(SetupPhone(device.address, name, kind))
        return true
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
        if (listening) runCatching { activity.unregisterReceiver(bluetooth) }
        listening = false
    }

    private fun listen() {
        if (listening) return
        listening = true
        ContextCompat.registerReceiver(activity, bluetooth, IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
        }, ContextCompat.RECEIVER_EXPORTED)
    }

    /** Back from one of Android's questions or screens. */
    fun onResume() {
        refresh()
        if (chain != null) main.post(::askNext)
    }

    /** A phone's session began: what is left is the summary. */
    fun onSession(phone: String?) {
        phoneName = phone
        if (step == SetupStep.PAIR) go(SetupStep.DONE)
    }

    fun onPermissionResult(names: Array<out String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || chain != null || names.isEmpty()) return refresh()
        val refused = names.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (refused.isNotEmpty() && refused.none(activity::shouldShowRequestPermissionRationale)) host.openAppSettings()
        refresh()
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val adapter = BluetoothCompat.getAdapter(activity)
        view.render(SetupState(
            step = step,
            permissions = permissions(activity),
            brand = LegacySettingsPrefs.carBrand(activity),
            size = LegacySettingsPrefs.interfaceSize(activity),
            hotspot = AirPlayPersistence.loadManualHotspotSsid(activity).takeIf { it.isNotEmpty() && LegacySessionSettings.hotspotValid(activity) },
            sameWifi = AirPlayPersistence.loadExistingWifiSsid(activity).takeIf { it.isNotEmpty() && LegacySessionSettings.wifiValid(activity) },
            bluetoothOn = bluetoothOn() == true,
            carName = runCatching { adapter?.takeIf { it.isEnabled }?.name }.getOrNull()?.takeIf { it.isNotBlank() },
            visible = runCatching { adapter?.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE }.getOrDefault(false),
            pairing = pairing,
            known = if (step != SetupStep.PAIR) emptyList() else
                SavedPhones.list(activity).mapNotNull { p -> p.address?.let { SetupPhone(it, p.name, p.kind) } }.take(4),
            cable = cable,
            phoneName = phoneName,
        ))
    }

    private fun go(to: SetupStep) {
        step = to
        chain = null
        refresh()
        if (to == SetupStep.PAIR && !askedVisible && bluetoothOn() == true) makeVisible()
    }

    override fun next() = if (step == SetupStep.DONE) exit() else go(SetupStep.values()[step.ordinal + 1])
    override fun back() = if (step == SetupStep.WELCOME || step == SetupStep.DONE) exit() else go(SetupStep.values()[step.ordinal - 1])

    override fun exit() {
        LegacySettingsPrefs.setSetupDone(activity, true)
        host.finished()
    }

    override fun allowAll() { chain = emptySet(); askNext() }

    private fun askNext() {
        val asked = chain ?: return
        val next = nextToAllow(permissions(activity), asked)
        if (step != SetupStep.PERMISSIONS || next.isEmpty()) { chain = null; return refresh() }
        chain = asked + next.map { it.item }
        // A screen this head unit lacks is passed over.
        if (!ask(next)) main.post(::askNext)
    }

    override fun allow(item: SetupItem) {
        chain = null
        ask(permissions(activity).filter { it.item == item })
    }

    /** Opens Android's question for [items]; false when there is none to open. */
    private fun ask(items: List<SetupPermission>): Boolean {
        val item = items.firstOrNull()?.item ?: return false
        return when (item.grant) {
            SetupGrant.RUNTIME -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && runCatching {
                activity.requestPermissions(items.flatMap { it.names }.toTypedArray(), PERMISSIONS)
            }.isSuccess
            SetupGrant.OVERLAY -> open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app()), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            SetupGrant.BATTERY -> open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app()), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            SetupGrant.VPN -> runCatching { android.net.VpnService.prepare(activity) }.getOrNull()?.let { open(it) } ?: false
        }
    }

    private fun app() = Uri.fromParts("package", activity.packageName, null)

    @Suppress("DEPRECATION")
    private fun open(vararg intents: Intent): Boolean = intents.any { intent -> runCatching { activity.startActivityForResult(intent, SCREEN) }.isSuccess }

    override fun editNetwork(sameWifi: Boolean) = host.editNetwork(sameWifi)
    override fun brand(brand: String) { LegacySettingsPrefs.setCarBrand(activity, brand); refresh() }
    override fun size(size: String) {
        LegacySettingsPrefs.setInterfaceSize(activity, size)
        LegacySettingsPrefs.setAndroidAutoSize(activity, size)
        refresh()
    }

    override fun turnOnBluetooth() { open(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    override fun makeVisible() {
        askedVisible = true
        open(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }
    override fun cable(on: Boolean) { cable = on; refresh() }
    override fun connect(phone: SetupPhone) = host.onPhone(phone)

    companion object {
        const val PERMISSIONS = 4405
        private const val SCREEN = 4406
        private const val KIND_WAIT_MILLIS = 6_000L

        /** What a session needs on this Android version. Before Android 6 the installation itself allows nearly all of it. */
        fun items(sdk: Int): List<Pair<SetupItem, List<String>>> = buildList {
            if (sdk >= 31) add(SetupItem.BLUETOOTH to listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
            if (sdk >= 33) add(SetupItem.NEARBY_WIFI to listOf(Manifest.permission.NEARBY_WIFI_DEVICES))
            if (sdk >= 23) {
                add(SetupItem.LOCATION to listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                add(SetupItem.MICROPHONE to listOf(Manifest.permission.RECORD_AUDIO))
            }
            if (sdk >= 33) add(SetupItem.NOTIFICATIONS to listOf(Manifest.permission.POST_NOTIFICATIONS))
            if (sdk >= 23) add(SetupItem.OVERLAY to emptyList())
            add(SetupItem.VPN to emptyList())
            if (sdk >= 23) add(SetupItem.BATTERY to emptyList())
        }

        fun permissions(c: Context): List<SetupPermission> = items(Build.VERSION.SDK_INT).map { (item, names) ->
            SetupPermission(item, names, when (item.grant) {
                SetupGrant.RUNTIME -> Build.VERSION.SDK_INT < 23 || names.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                SetupGrant.OVERLAY -> Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c)
                SetupGrant.BATTERY -> Build.VERSION.SDK_INT < 23 || runCatching {
                    (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
                }.getOrDefault(false)
                SetupGrant.VPN -> runCatching { android.net.VpnService.prepare(c) == null }.getOrDefault(false)
            })
        }

        /** Every missing runtime item in one question, then the system screens one by one; nothing twice. */
        fun nextToAllow(all: List<SetupPermission>, asked: Set<SetupItem>): List<SetupPermission> {
            val missing = all.filter { !it.granted && it.item !in asked }
            return missing.filter { it.item.grant == SetupGrant.RUNTIME }.ifEmpty { missing.take(1) }
        }
    }
}

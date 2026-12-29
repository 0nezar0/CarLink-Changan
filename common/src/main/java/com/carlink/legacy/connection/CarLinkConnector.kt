package com.carlink.legacy.connection

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.connection.UsbDeviceCompat
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.CarPlayHostActivity
import com.shilapi.xcertplay.DiPlayBootstrap
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.MirrorUsbAttach
import com.shilapi.xcertplay.autoreceiver.AutoReceiver
import com.shilapi.xcertplay.autoreceiver.DiAutoReceiver
import com.shilapi.xcertplay.compat.BluetoothCompat
import com.shilapi.xcertplay.fetchSystemBluetoothDevices
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.hotspotError
import com.shilapi.xcertplay.mirroring.PhoneClassifier
import com.shilapi.xcertplay.mirroring.PhoneKind
import com.shilapi.xcertplay.saveHotspotCredentials
import com.shilapi.xcertplay.settings.SettingsTheme
import java.util.Locale

/**
 * Starts and stops CarPlay and Android Auto from CarLink's own screens: asks for what a connection
 * still needs (the iPhone, the hotspot's or the Wi-Fi's details), writes the session's settings and
 * hands the screen to the engine. One phone at a time: the other engine is stopped first.
 */
class CarLinkConnector(private val activity: Activity, private val onChanged: () -> Unit) {
    private var usbStartedAt = 0L
    private var disconnectedAt = 0L

    // ------------------------------------------------------------------ CarPlay

    /** [mayAsk] false is an automatic start: it gives up quietly instead of opening a dialog. */
    fun connectCarPlay(wireless: Boolean, mayAsk: Boolean = true) {
        val setup = runCatching { DiPlayBootstrap.ensure(activity, AirPlayPersistence.loadMfiTarget(activity)) }
        if (setup.isFailure) {
            Log.e(TAG, "CarPlay authentication could not be loaded", setup.exceptionOrNull())
            if (mayAsk) message(R.string.carlink_home_error_auth_title, R.string.carlink_home_error_auth_body)
            return
        }
        var path: LegacyWirelessPath? = null
        if (wireless) {
            if (DiPlayPreferences.phoneAddress(activity) == null) {
                if (mayAsk) pickIphone { connectCarPlay(wireless = true) }
                return
            }
            path = readyPath(mayAsk) { connectCarPlay(wireless = true) } ?: return
        }
        LegacySettingsPrefs.setSelectedEngine(activity, LegacySettingsPrefs.ENGINE_CARPLAY)
        LegacySessionSettings.applyCarPlay(activity, wireless, path)
        if (androidAutoRunning()) DiAutoReceiver.stop(activity)
        stopCarPlay { openCarPlay() }
    }

    fun openCarPlay() {
        activity.startActivity(Intent(activity, CarPlayHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun stopCarPlay(then: () -> Unit) {
        if (!CarPlayBackgroundSession.hasSession()) { then(); return }
        CarPlayBackgroundSession.stop { activity.runOnUiThread { if (!activity.isFinishing) then() } }
    }

    // ------------------------------------------------------------------ Android Auto

    fun connectAndroidAuto(wireless: Boolean, device: UsbDevice? = null, aiBox: Boolean = false, mayAsk: Boolean = true) {
        val target = if (wireless) null else device ?: attachedAndroidPhone(activity)
        if (!wireless && target == null) {
            if (mayAsk) message(R.string.carlink_home_cable_title, R.string.carlink_home_cable_body)
            return
        }
        if (target != null && !aiBox) {
            val fingerprint = LegacyAiBoxMode.toDescriptor(target)
            when (LegacyAiBoxMode.resolve(activity, false, listOf(fingerprint))) {
                LegacyAiBoxMode.Identity.REMEMBERED, LegacyAiBoxMode.Identity.EXPLICIT -> {
                    connectAndroidAuto(false, target, aiBox = true, mayAsk = mayAsk)
                    return
                }
                LegacyAiBoxMode.Identity.UNKNOWN -> if (mayAsk &&
                    LegacyAiBoxMode.isCandidate(target.vendorId, target.productId)) {
                    askAiBox(target, LegacyAiBoxMode.fingerprint(fingerprint))
                    return
                }
                LegacyAiBoxMode.Identity.PHONE -> Unit
            }
        }
        startAndroidAuto(wireless, target, aiBox, mayAsk)
    }

    private fun startAndroidAuto(wireless: Boolean, target: UsbDevice?, aiBox: Boolean, mayAsk: Boolean) {
        val path = if (wireless) {
            readyPath(mayAsk) { startAndroidAuto(true, null, aiBox, mayAsk) } ?: return
        } else {
            LegacyWirelessPath.WIFI_DIRECT
        }
        DiPlayPreferences.saveAndroidModeEnabled(activity, true)
        App.ensureReceiver(activity)
        LegacySettingsPrefs.setSelectedEngine(activity, LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
        LegacySettingsPrefs.setLastAndroidAutoWireless(activity, wireless)
        LegacySessionSettings.applyAndroidAuto(activity, wireless, path, aiBox)
        if (target != null) {
            // The receiver switches only phones the driver allowed; connecting one is that permission.
            val settings = Settings(activity.applicationContext)
            settings.allowedDevices = settings.allowedDevices + UsbDeviceCompat(target).uniqueName
        }
        LegacyBoxLog.add("Connect", "android auto start wireless=$wireless path=$path usb=${target != null} aiBox=$aiBox")
        if (target != null) usbStartedAt = SystemClock.elapsedRealtime()
        stopCarPlay {
            val started = DiAutoReceiver.start(activity, target)
            LegacyBoxLog.add("Connect", "android auto receiver started=$started")
            if (started && wireless) {
                Toast.makeText(activity, activity.getString(R.string.carlink_home_connecting_connect_bluetooth,
                    activity.getString(R.string.carlink_home_error_pairing_lost_phone)), Toast.LENGTH_LONG).show()
            } else if (!started && mayAsk) {
                Toast.makeText(activity, R.string.carlink_home_error_engine_title, Toast.LENGTH_LONG).show()
            }
            onChanged()
        }
    }

    fun connectAiBox() {
        if (!LegacyAiBoxMode.isEnabled(activity)) {
            Toast.makeText(activity, R.string.carlink_box_aibox_enable_detail, Toast.LENGTH_LONG).show()
            return
        }
        val box = LegacyAiBoxMode.findCandidate(activity) ?: attachedAndroidPhone(activity)
        if (box == null) {
            Toast.makeText(activity, R.string.carlink_aibox_no_box, Toast.LENGTH_LONG).show()
            return
        }
        connectAndroidAuto(wireless = false, device = box, aiBox = true)
    }

    private fun askAiBox(device: UsbDevice, fingerprint: String?) {
        theme().alertDialogBuilder(activity)
            .setTitle(R.string.carlink_aibox_prompt_title)
            .setMessage(R.string.carlink_aibox_prompt_body)
            .setPositiveButton(R.string.carlink_aibox_yes) { _, _ ->
                fingerprint?.let { LegacyAiBoxMode.rememberBox(activity, it) }
                startAndroidAuto(false, device, aiBox = true, mayAsk = true)
            }
            .setNegativeButton(R.string.carlink_aibox_no) { _, _ ->
                fingerprint?.let { LegacyAiBoxMode.rememberPhone(activity, it) }
                startAndroidAuto(false, device, aiBox = false, mayAsk = true)
            }
            .show()
    }

    // ------------------------------------------------------------------ both

    /** A phone was plugged in: the kind of phone decides the engine. */
    fun connectUsb(device: UsbDevice, mayAsk: Boolean) {
        when (PhoneClassifier.classify(MirrorUsbAttach.identity(device))) {
            PhoneKind.IPHONE -> connectCarPlay(wireless = false, mayAsk = mayAsk)
            PhoneKind.ANDROID -> connectAndroidAuto(wireless = false, device = device, mayAsk = mayAsk)
            else -> Unit
        }
    }

    /**
     * USB attach while CarLink is open. An Android phone leaves the bus and comes back in accessory mode
     * once the receiver has switched it; that second attach finishes the start that is already under way.
     */
    fun onUsbAttached(device: UsbDevice) {
        if (CarPlayBackgroundSession.hasSession() || androidAutoRunning()) return
        if (UsbDeviceCompat.isInAccessoryMode(device) && usbStartedAt != 0L &&
            SystemClock.elapsedRealtime() - usbStartedAt < ACCESSORY_WAIT_MILLIS) {
            DiAutoReceiver.start(activity, device)
            onChanged()
            return
        }
        // A phone leaves accessory mode by attaching again; that is not the driver plugging it in.
        if (disconnectedAt != 0L && SystemClock.elapsedRealtime() - disconnectedAt < DISCONNECT_QUIET_MILLIS) return
        if (LegacySettingsPrefs.autoConnectUsb(activity)) connectUsb(device, mayAsk = false)
    }

    /** At app start, with nobody asking: the phone on the cable, else the last wireless phone. */
    fun connectAutomatically() {
        if (CarPlayBackgroundSession.hasSession() || androidAutoRunning()) return
        val plugged = attachedPhone(activity, PhoneKind.IPHONE) ?: attachedAndroidPhone(activity)
        if (plugged != null && LegacySettingsPrefs.autoConnectUsb(activity)) {
            connectUsb(plugged, mayAsk = false)
            return
        }
        if (!LegacySettingsPrefs.autoConnectBluetooth(activity)) return
        if (LegacySettingsPrefs.selectedEngine(activity) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO) {
            if (LegacySettingsPrefs.lastAndroidAutoWireless(activity)) connectAndroidAuto(wireless = true, mayAsk = false)
        } else {
            connectCarPlay(wireless = true, mayAsk = false)
        }
    }

    fun disconnect() {
        disconnectedAt = SystemClock.elapsedRealtime()
        if (androidAutoRunning()) DiAutoReceiver.stop(activity)
        CarPlayBackgroundSession.stop { activity.runOnUiThread(onChanged) }
    }

    fun openRunningSession() {
        if (CarPlayBackgroundSession.hasSession()) openCarPlay()
        else if (androidAutoRunning()) activity.startActivity(AapProjectionActivity.intent(activity))
    }

    fun androidAutoState(): AutoReceiver.State =
        if (App.androidModeEnabled) DiAutoReceiver.state(activity) else AutoReceiver.State.IDLE

    fun androidAutoRunning(): Boolean = androidAutoState().let {
        it == AutoReceiver.State.STARTING || it == AutoReceiver.State.PROJECTING
    }

    /** The Wi-Fi way this start uses once its details are known, or null after asking for them. */
    private fun readyPath(mayAsk: Boolean, retry: () -> Unit): LegacyWirelessPath? {
        val path = LegacySessionSettings.path(activity)
        val ready = when (path) {
            LegacyWirelessPath.WIFI_DIRECT -> true
            LegacyWirelessPath.CAR_HOTSPOT -> LegacySessionSettings.hotspotValid(activity)
            LegacyWirelessPath.SAME_WIFI -> LegacySessionSettings.wifiValid(activity)
        }
        if (ready) return path
        if (mayAsk) editNetwork(sameWifi = path == LegacyWirelessPath.SAME_WIFI, then = retry)
        return null
    }

    // ------------------------------------------------------------------ dialogs

    /** Name and password of the car's hotspot, or of the router both devices join. */
    fun editNetwork(sameWifi: Boolean, then: () -> Unit = {}) {
        val theme = theme()
        val dialogContext = theme.dialogContext(activity)
        val name = EditText(dialogContext).apply {
            setSingleLine()
            hint = activity.getString(R.string.carlink_settings_wifi_name)
            setText(if (sameWifi) AirPlayPersistence.loadExistingWifiSsid(activity)
                .ifEmpty { LegacySessionSettings.joinedWifi(activity)?.ssid.orEmpty() }
                else AirPlayPersistence.loadManualHotspotSsid(activity))
        }
        // Shown as typed: nobody else is in the car, and a hidden typo is what breaks the connection.
        val password = EditText(dialogContext).apply {
            setSingleLine()
            hint = activity.getString(R.string.carlink_settings_wifi_password)
            setText(if (sameWifi) AirPlayPersistence.loadExistingWifiPassphrase(activity)
                else AirPlayPersistence.loadManualHotspotPassphrase(activity))
        }
        val error = TextView(dialogContext).apply { gravity = Gravity.START }
        val form = form(dialogContext, name, password, error)
        val dialog = theme.alertDialogBuilder(activity)
            .setTitle(if (sameWifi) R.string.carlink_settings_same_wifi else R.string.carlink_settings_hotspot)
            .setMessage(if (sameWifi) R.string.carlink_settings_same_wifi_sheet_body else R.string.carlink_home_error_hotspot_details_body)
            .setView(form)
            .setPositiveButton(R.string.carlink_settings_wifi_save, null)
            .setNegativeButton(R.string.carlink_home_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val ssid = name.text.toString()
                val secret = password.text.toString()
                val problem = activity.hotspotError(ssid, secret)
                if (problem != null) { error.text = problem; return@setOnClickListener }
                if (sameWifi) AirPlayPersistence.saveExistingWifiCredentials(activity, ssid, secret)
                else activity.saveHotspotCredentials(ssid, secret)
                dialog.dismiss()
                onChanged()
                then()
            }
        }
        dialog.show()
    }

    /** The iPhone wireless CarPlay calls over Bluetooth: saved ones first, then this screen's paired devices. */
    fun pickIphone(then: () -> Unit = {}) {
        val adapter = BluetoothCompat.getAdapter(activity)
        Thread({
            val found = runCatching { activity.fetchSystemBluetoothDevices(adapter) }.getOrDefault(emptyList())
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                val known = DiPlayPreferences.knownPhones(activity)
                val knownAddresses = known.map { it.address.uppercase(Locale.US) }.toSet()
                val fresh = found.filterNot { it.address.uppercase(Locale.US) in knownAddresses }
                val labels = known.map { it.displayName() } + fresh.map { it.name }
                val builder = theme().alertDialogBuilder(activity)
                    .setTitle(R.string.choose_your_iphone)
                    .setNeutralButton(R.string.carlink_home_bluetooth_settings) { _, _ ->
                        runCatching { activity.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    }
                    .setPositiveButton(R.string.manual_input_mac) { _, _ -> enterAddress(then) }
                    .setNegativeButton(R.string.carlink_home_cancel, null)
                if (labels.isEmpty()) {
                    builder.setMessage(R.string.carlink_home_error_iphone_body)
                } else {
                    builder.setItems(labels.toTypedArray()) { _, index ->
                        if (index < known.size) DiPlayPreferences.selectPrimaryPhone(activity, known[index].address)
                        else fresh[index - known.size].let { DiPlayPreferences.savePhone(activity, it.address, it.name) }
                        onChanged()
                        then()
                    }
                }
                builder.show()
            }
        }, "carlink-phones").start()
    }

    private fun enterAddress(then: () -> Unit) {
        val theme = theme()
        val dialogContext = theme.dialogContext(activity)
        val input = EditText(dialogContext).apply { setSingleLine(); hint = "00:11:22:33:44:55" }
        val error = TextView(dialogContext)
        val dialog = theme.alertDialogBuilder(activity)
            .setTitle(R.string.manual_input_mac)
            .setView(form(dialogContext, input, error))
            .setPositiveButton(R.string.carlink_settings_wifi_save, null)
            .setNegativeButton(R.string.carlink_home_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val address = input.text.toString().trim().uppercase(Locale.US)
                if (!BluetoothAdapter.checkBluetoothAddress(address)) {
                    error.setText(R.string.manual_bluetooth_input_invalid_mac)
                    return@setOnClickListener
                }
                DiPlayPreferences.savePhone(activity, address, "iPhone")
                dialog.dismiss()
                onChanged()
                then()
            }
        }
        dialog.show()
    }

    private fun form(context: Context, vararg views: android.view.View) = ScrollView(context).apply {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            views.forEach { addView(it) }
        })
    }

    private fun message(title: Int, body: Int) {
        if (activity.isFinishing) return
        theme().alertDialogBuilder(activity).setTitle(title).setMessage(body)
            .setPositiveButton(R.string.carlink_home_cable_ok, null).show()
    }

    private fun theme() = SettingsTheme.resolveForApp(activity)

    companion object {
        private const val TAG = "CarLinkConnector"
        private const val ACCESSORY_WAIT_MILLIS = 30_000L
        private const val DISCONNECT_QUIET_MILLIS = 10_000L

        /** The phone on USB, if one is plugged in; accessory mode belongs to the running receiver. */
        fun attachedPhone(context: Context, kind: PhoneKind): UsbDevice? = runCatching {
            (context.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values.firstOrNull {
                PhoneClassifier.classify(MirrorUsbAttach.identity(it)) == kind
            }
        }.getOrNull()

        fun attachedAndroidPhone(context: Context): UsbDevice? = attachedPhone(context, PhoneKind.ANDROID)
    }
}

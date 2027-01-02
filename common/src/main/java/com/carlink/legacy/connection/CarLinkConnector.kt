package com.carlink.legacy.connection

import android.app.Activity
import android.os.Looper
import android.os.Handler
import android.os.Build
import android.net.wifi.p2p.WifiP2pManager
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.connection.UsbDeviceCompat
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAndroidBoxSeen
import com.carlink.legacy.autokit.AutoKitLink
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.ui.CarLinkSheet
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.carlink.legacy.diagnostics.AdvancedDiagnostics
import com.carlink.legacy.diagnostics.LinkClock
import com.carlink.legacy.diagnostics.PhoneHistory
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.CarPlayHostActivity
import com.shilapi.xcertplay.DiPlayBootstrap
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.MirrorUsbAttach
import com.shilapi.xcertplay.autoreceiver.DiAutoReceiver
import com.shilapi.xcertplay.compat.BluetoothCompat
import com.shilapi.xcertplay.fetchSystemBluetoothDevices
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.hotspotError
import com.shilapi.xcertplay.mirroring.PhoneClassifier
import com.shilapi.xcertplay.mirroring.PhoneKind
import com.shilapi.xcertplay.saveHotspotCredentials
import java.util.Locale

/**
 * Starts and stops CarPlay and Android Auto from CarLink's own screens: asks for what a connection
 * still needs (the iPhone, the hotspot's or the Wi-Fi's details), writes the session's settings and
 * hands the screen to the engine. One phone at a time: the other engine is stopped first.
 */
class CarLinkConnector(
    private val activity: Activity,
    /** The driver chose this phone; its kind is null when it must be asked. */
    private val onPhonePicked: (address: String, name: String, kind: PhoneKind?) -> Unit = { _, _, _ -> },
    private val onChanged: () -> Unit,
) {
    private var usbStartedAt = 0L
    private var disconnectedAt = 0L

    /** Phones on the cable this screen has dealt with, and when; null before the first look. */
    private var cable: MutableMap<String, Long>? = null
    private var cableScanned = false
    private var lookingForPhone = false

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
                if (mayAsk) pickPhone()
                return
            }
            path = readyPath(mayAsk) { connectCarPlay(wireless = true) } ?: return
        }
        if (AutoKitLink.inSession) {
            if (!mayAsk) return
            AutoKitLink.cancelSession()
        }
        if (mayAsk) LegacySettingsPrefs.setAutoConnectPaused(activity, false)
        LegacySettingsPrefs.setSelectedEngine(activity, LegacySettingsPrefs.ENGINE_CARPLAY)
        LegacySessionSettings.applyCarPlay(activity, wireless, path)
        stopAndroidAuto()
        stopCarPlay {
            val phone = if (wireless) DiPlayPreferences.phoneAddress(activity) else null
            PhoneHistory.begin(activity, androidAuto = false, id = phone, name = if (phone == null) "iPhone" else DiPlayPreferences.phoneName(activity),
                path = path?.name ?: PhoneHistory.USB, byDriver = mayAsk)
            AdvancedDiagnostics.logStart(activity)
            openCarPlay()
        }
    }

    /** CarPlay found the Wi-Fi Direct link taken: ends the old one after asking, then connects again. */
    fun askWifiDirectReset() {
        CarLinkSheet(activity, activity.getString(R.string.reset_carplay_wi_fi_2),
            activity.getString(R.string.this_ends_the_existing_wi_fi_direct_connection_including_o))
            .button(activity.getString(R.string.reset_and_connect)) { stopCarPlay { resetWifiDirect() }; true }
            .button(activity.getString(R.string.cancel))
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun resetWifiDirect() {
        val manager = activity.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        val channel = manager?.initialize(activity, activity.mainLooper, null)
        if (manager == null || channel == null) {
            Toast.makeText(activity, R.string.this_head_unit_does_not_support_wi_fi_direct, Toast.LENGTH_LONG).show()
            return
        }
        val deadline = SystemClock.elapsedRealtime() + 4_000
        fun close() { if (Build.VERSION.SDK_INT >= 27) channel.close() }
        fun waitUntilGone() {
            manager.requestGroupInfo(channel) { group ->
                when {
                    activity.isFinishing -> close()
                    group == null -> { close(); connectCarPlay(wireless = true) }
                    SystemClock.elapsedRealtime() >= deadline -> {
                        close()
                        Toast.makeText(activity, R.string.wi_fi_direct_is_still_busy_close_the_other_projection_app, Toast.LENGTH_LONG).show()
                    }
                    else -> Handler(Looper.getMainLooper()).postDelayed({ waitUntilGone() }, 200)
                }
            }
        }
        // The wait below also settles the answer when nothing was there to remove.
        runCatching { manager.removeGroup(channel, null); waitUntilGone() }.onFailure {
            close()
            Toast.makeText(activity, R.string.could_not_reset_wi_fi_direct_close_the_other_projection_ap, Toast.LENGTH_LONG).show()
        }
    }

    fun openCarPlay() {
        activity.startActivity(Intent(activity, CarPlayHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun stopCarPlay(then: () -> Unit) {
        PhoneHistory.leave()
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
                LegacyAiBoxMode.Identity.UNKNOWN -> if (LegacyAiBoxMode.isCandidate(target.vendorId, target.productId)) {
                    // The box tells itself from a phone by its accessory switch (4.4 has no serial to remember).
                    if (LegacyAndroidBoxSeen.scan(activity) && UsbDeviceCompat.isInAccessoryMode(target)) {
                        connectAndroidAuto(false, target, aiBox = true, mayAsk = mayAsk)
                        return
                    }
                    if (mayAsk) {
                        askAiBox(target, LegacyAiBoxMode.fingerprint(fingerprint))
                        return
                    }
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
        if (AutoKitLink.inSession) {
            if (!mayAsk) return
            AutoKitLink.cancelSession()
        }
        if (mayAsk) LegacySettingsPrefs.setAutoConnectPaused(activity, false)
        if (target == null) {
            PhoneLink.linkedAndroid(activity)?.let { LegacySettingsPrefs.setAndroidPhone(activity, it.address, it.name) }
        } else if (Build.VERSION.SDK_INT >= 21 && !UsbDeviceCompat.isInAccessoryMode(target)) {
            target.productName?.takeIf { it.isNotBlank() }?.let { LegacySettingsPrefs.setAndroidPhone(activity, null, it) }
        }
        DiPlayPreferences.saveAndroidModeEnabled(activity, true)
        App.ensureReceiver(activity)
        LinkClock.watchAndroidAuto(activity)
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
            PhoneHistory.begin(activity, androidAuto = true, id = null, name = if (wireless) LegacySettingsPrefs.androidPhoneName(activity) else if (Build.VERSION.SDK_INT >= 21) target?.productName else null,
                path = if (wireless) path.name else PhoneHistory.USB, byDriver = mayAsk)
            AdvancedDiagnostics.logStart(activity)
            AapService.selfMode = false // a failed start on this screen leaves it set
            val started = if (wireless && phoneEnded) DiAutoReceiver.startAgain(activity) else DiAutoReceiver.start(activity, target)
            if (wireless) phoneEnded = false
            waitingForAndroidPhone = started && wireless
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

    /** Android Auto on this screen itself. It has no phone, so the remembered phone and its way stay as they are. */
    fun startSelf() {
        DiPlayPreferences.saveAndroidModeEnabled(activity, true)
        App.ensureReceiver(activity)
        LinkClock.watchAndroidAuto(activity)
        LegacySessionSettings.applyAndroidAuto(activity, wireless = false, path = LegacyWirelessPath.WIFI_DIRECT, aiBox = false)
        stopCarPlay {
            waitingForAndroidPhone = false
            val started = DiAutoReceiver.startSelf(activity)
            LegacyBoxLog.add("Connect", "android auto on this screen started=$started")
            if (!started) Toast.makeText(activity, R.string.carlink_home_error_engine_title, Toast.LENGTH_LONG).show()
            onChanged()
        }
    }

    /** The running Android Auto session again, with the saved settings: on this screen, by cable or wireless. */
    fun reconnectAndroidAuto() {
        val self = AapService.selfMode
        val box = !self && LegacySessionSettings.aiBoxSession
        val wireless = !self && !box && LegacySettingsPrefs.lastAndroidAutoWireless(activity)
        val main = Handler(Looper.getMainLooper())
        disconnectedAt = SystemClock.elapsedRealtime()
        val deadline = disconnectedAt + RECONNECT_WAIT_MILLIS
        stopAndroidAuto()
        LegacyBoxLog.add("Connect", "android auto reconnect self=$self wireless=$wireless")
        fun startWhenGone() {
            val waited = SystemClock.elapsedRealtime() - disconnectedAt
            // The receiver needs a moment to let its links go, and a phone on the cable to come back from accessory mode.
            val ready = waited >= RECONNECT_REST_MILLIS && !androidAutoRunning() &&
                (self || wireless || attachedAndroidPhone(activity) != null || box && LegacyAiBoxMode.findCandidate(activity) != null)
            when {
                activity.isFinishing -> Unit
                ready && self -> startSelf()
                box -> if (ready || SystemClock.elapsedRealtime() >= deadline) connectAiBox() else main.postDelayed({ startWhenGone() }, 250)
                ready || SystemClock.elapsedRealtime() >= deadline -> connectAndroidAuto(wireless)
                else -> main.postDelayed({ startWhenGone() }, 250)
            }
        }
        startWhenGone()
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
        CarLinkSheet(activity, activity.getString(R.string.carlink_aibox_prompt_title), activity.getString(R.string.carlink_aibox_prompt_body))
            .button(activity.getString(R.string.carlink_aibox_yes)) {
                fingerprint?.let { LegacyAiBoxMode.rememberBox(activity, it) }
                startAndroidAuto(false, device, aiBox = true, mayAsk = true)
                true
            }
            .button(activity.getString(R.string.carlink_aibox_no)) {
                fingerprint?.let { LegacyAiBoxMode.rememberPhone(activity, it) }
                startAndroidAuto(false, device, aiBox = false, mayAsk = true)
                true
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
        val now = SystemClock.elapsedRealtime()
        val seen = cable ?: HashMap<String, Long>().also { cable = it }
        // [onCable] and the system's broadcast can both report one phone.
        if (now - (seen.put(device.deviceName, now) ?: Long.MIN_VALUE / 2) < SAME_ATTACH_MILLIS) return
        LegacyAndroidBoxSeen.scan(activity)
        if (CarPlayBackgroundSession.hasSession() || androidAutoRunning()) return
        // The receiver sent this phone off the bus itself and connects it; a second switch would race with it.
        if (DiAutoReceiver.resettingUsb) return
        if (UsbDeviceCompat.isInAccessoryMode(device) && usbStartedAt != 0L && now - usbStartedAt < ACCESSORY_WAIT_MILLIS) {
            DiAutoReceiver.start(activity, device)
            onChanged()
            return
        }
        // A phone leaves accessory mode by attaching again; that is not the driver plugging it in.
        if (disconnectedAt != 0L && now - disconnectedAt < DISCONNECT_QUIET_MILLIS) return
        if (LegacySettingsPrefs.autoConnectUsb(activity)) connectUsb(device, mayAsk = false)
    }

    /**
     * The phone on the cable, looked for every second while CarLink's own screens show: many stereos send
     * no attach broadcast, or list a phone only seconds after they start. [phones] come from [phonesOnCable].
     */
    fun onCable(phones: List<UsbDevice>, scannedAt: Long = SystemClock.elapsedRealtime()) {
        val first = !cableScanned
        cableScanned = true
        // Each scan, so the box's 4ee1 identity is recorded before it re-enumerates in accessory mode.
        LegacyAndroidBoxSeen.scan(activity)
        val seen = cable ?: HashMap<String, Long>().also { cable = it }
        val present = phones.map { it.deviceName }.toSet()
        // A background scan that began before an attach broadcast must not evict that newer device.
        val it = seen.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key !in present && entry.value < scannedAt) it.remove()
        }
        if (first && LegacySettingsPrefs.autoConnectPaused(activity)) {
            phones.forEach { seen[it.deviceName] = 0L }
            return
        }
        val fresh = phones.firstOrNull { it.deviceName !in seen } ?: return
        onUsbAttached(fresh)
    }

    /** Home came to the front: a phone already connected over Bluetooth starts. Without one Home just waits. */
    fun connectLinkedPhone() {
        if (lookingForPhone || !mayStartWireless()) return
        lookingForPhone = true
        Thread({
            val phones = runCatching { PhoneLink.linked(activity) }.getOrDefault(emptyList())
            activity.runOnUiThread {
                lookingForPhone = false
                if (activity.isFinishing || !activity.hasWindowFocus() || !mayStartWireless()) return@runOnUiThread
                PhoneLink.choose(activity, phones)?.takeIf { !busy(activity, it.kind) }?.let(::startLinked)
            }
        }, "carlink-linked-phone").start()
    }

    /** [phone]'s Bluetooth has just connected. */
    fun onPhoneLinked(phone: LinkedPhone) {
        if (automaticWireless() && !busy(activity, phone.kind)) startLinked(phone)
    }

    private fun automaticWireless(): Boolean = LegacySettingsPrefs.autoConnectBluetooth(activity) &&
        !LegacySettingsPrefs.autoConnectPaused(activity) && PhoneLinkReceiver.bluetoothAllowed(activity) &&
        // The cable goes first.
        !(LegacySettingsPrefs.autoConnectUsb(activity) && (attachedPhone(activity, PhoneKind.IPHONE) ?: attachedAndroidPhone(activity)) != null)

    /** Home also shows again right after a session or a failed start; that is not the car starting. */
    private fun mayStartWireless(): Boolean {
        val now = SystemClock.elapsedRealtime()
        return automaticWireless() && !busy(activity) && now - startedAt >= HOME_REST_MILLIS && now - LinkClock.endedAt >= HOME_REST_MILLIS &&
            (disconnectedAt == 0L || now - disconnectedAt >= RECONNECT_WAIT_MILLIS)
    }

    private fun startLinked(phone: LinkedPhone) {
        startedAt = SystemClock.elapsedRealtime()
        LegacyBoxLog.add("Connect", "${phone.kind} is connected over Bluetooth, starting")
        PhoneLink.remember(activity, phone.address, phone.name, phone.kind)
        if (phone.kind == PhoneKind.ANDROID) connectAndroidAuto(wireless = true, mayAsk = false)
        else connectCarPlay(wireless = true, mayAsk = false)
    }

    fun disconnect() {
        clearUsbPriorityHold()
        PhoneHistory.leave()
        LegacySettingsPrefs.setAutoConnectPaused(activity, true)
        disconnectedAt = SystemClock.elapsedRealtime()
        stopAndroidAuto()
        CarPlayBackgroundSession.stop { activity.runOnUiThread(onChanged) }
    }

    fun openRunningSession() {
        if (CarPlayBackgroundSession.hasSession()) openCarPlay()
        else if (androidAutoRunning()) activity.startActivity(AapProjectionActivity.intent(activity))
    }

    private fun stopAndroidAuto() {
        // A cable start that never got its phone leaves the service up, restarting Wi-Fi Direct all the time.
        if (androidAutoRunning() || waitingForAndroidPhone || phoneEnded || AapService.running) DiAutoReceiver.stop(activity)
        waitingForAndroidPhone = false
        phoneEnded = false
    }

    /** Android Auto is on the phone's link and drawing: the receiver's last connection step. */
    fun androidAutoConnected(): Boolean = androidAutoConnection(activity) is CommManager.ConnectionState.TransportStarted

    /** A phone is on the link or connecting. A receiver that only waits for one is [androidAutoWaiting]. */
    fun androidAutoRunning(): Boolean = androidAutoRunning(activity)

    /** Wireless Android Auto is ready and the phone has not answered yet: its Bluetooth starts it. */
    fun androidAutoWaiting(): Boolean = waitingForAndroidPhone && !androidAutoRunning()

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
        val sheet = CarLinkSheet(activity,
            activity.getString(if (sameWifi) R.string.carlink_settings_same_wifi else R.string.carlink_settings_hotspot),
            activity.getString(if (sameWifi) R.string.carlink_settings_same_wifi_sheet_body else R.string.carlink_home_error_hotspot_details_body))
        val name = sheet.field(activity.getString(R.string.carlink_settings_wifi_name),
            if (sameWifi) AirPlayPersistence.loadExistingWifiSsid(activity)
                .ifEmpty { LegacySessionSettings.joinedWifi(activity)?.ssid.orEmpty() }
            else AirPlayPersistence.loadManualHotspotSsid(activity))
        // Shown as typed: nobody else is in the car, and a hidden typo is what breaks the connection.
        val password = sheet.field(activity.getString(R.string.carlink_settings_wifi_password),
            if (sameWifi) AirPlayPersistence.loadExistingWifiPassphrase(activity)
            else AirPlayPersistence.loadManualHotspotPassphrase(activity))
        sheet.button(activity.getString(R.string.carlink_settings_wifi_save)) {
            val ssid = name.text.toString()
            val secret = password.text.toString()
            val problem = activity.hotspotError(ssid, secret)
            if (problem != null) {
                sheet.showError(problem)
                false
            } else {
                if (sameWifi) AirPlayPersistence.saveExistingWifiCredentials(activity, ssid, secret)
                else activity.saveHotspotCredentials(ssid, secret)
                onChanged()
                then()
                true
            }
        }.button(activity.getString(R.string.carlink_home_cancel)).show()
    }

    /** The driver pressed Connect; Home's own look for a phone ([lookingForPhone]) must not swallow that. */
    private var lookingForPressed = false

    /**
     * Home's Connect button, wireless: the phone that is here now decides, not the kind used last. [none]
     * runs when no phone is connected over Bluetooth.
     */
    fun connectPresent(none: () -> Unit) {
        if (lookingForPressed) return
        if (!PhoneLinkReceiver.bluetoothAllowed(activity)) { none(); return }
        lookingForPressed = true
        Thread({
            val phones = runCatching { PhoneLink.present(activity) }.getOrDefault(emptyList())
            activity.runOnUiThread {
                lookingForPressed = false
                if (activity.isFinishing) return@runOnUiThread
                val known = PhoneLink.choose(activity, phones.mapNotNull { p -> p.kind?.let { LinkedPhone(p.address, p.name, it) } })
                val unknown = phones.firstOrNull { it.kind == null }
                when {
                    known != null -> onPhonePicked(known.address, known.name.orEmpty(), known.kind)
                    unknown != null -> onPhonePicked(unknown.address, unknown.name, null)
                    else -> none()
                }
            }
        }, "carlink-present-phone").start()
    }

    /**
     * Every phone this screen's Bluetooth knows, to add one. Only what the phone itself shows decides its
     * kind here: a kind remembered wrongly is put right by adding the phone again.
     */
    fun pickPhone() {
        val adapter = BluetoothCompat.getAdapter(activity)
        Thread({
            val found = runCatching { activity.fetchSystemBluetoothDevices(adapter) }.getOrDefault(emptyList())
                .filter { d -> runCatching { adapter?.getRemoteDevice(d.address) }.getOrNull()?.let(PhoneLink::maybePhone) != false }
                .map { PhoneLink.Present(it.address, it.name, PhoneLink.evidence(activity, it.address, it.name)) }
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                val sheet = CarLinkSheet(activity, activity.getString(R.string.carlink_home_phones_title),
                    if (found.isEmpty()) activity.getString(R.string.carlink_home_error_iphone_body) else null)
                for (phone in found) sheet.choice(phone.name, icon = when (phone.kind) {
                    PhoneKind.IPHONE -> R.drawable.carlink_ic_phone_iphone
                    PhoneKind.ANDROID -> R.drawable.carlink_ic_android
                    else -> R.drawable.carlink_ic_smartphone
                }) { onPhonePicked(phone.address, phone.name, phone.kind) }
                sheet.choice(activity.getString(R.string.carlink_home_bluetooth_settings), icon = R.drawable.carlink_ic_bluetooth_searching) {
                    runCatching { activity.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
                sheet.show()
            }
        }, "carlink-phones").start()
    }

    /** Settings' iPhone row. The iPhone wireless CarPlay calls: saved ones first, then this screen's paired devices. */
    fun pickIphone(then: () -> Unit = {}) {
        val adapter = BluetoothCompat.getAdapter(activity)
        Thread({
            val found = runCatching { activity.fetchSystemBluetoothDevices(adapter) }.getOrDefault(emptyList())
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                val known = DiPlayPreferences.knownPhones(activity)
                val knownAddresses = known.map { it.address.uppercase(Locale.US) }.toSet()
                // Not the ones that show they are Android phones: CarPlay can never start on them.
                val fresh = found.filterNot { it.address.uppercase(Locale.US) in knownAddresses ||
                    PhoneLink.evidence(activity, it.address, it.name) == PhoneKind.ANDROID }
                val current = DiPlayPreferences.phoneAddress(activity)
                val sheet = CarLinkSheet(activity, activity.getString(R.string.choose_your_iphone),
                    if (known.isEmpty() && fresh.isEmpty()) activity.getString(R.string.carlink_home_error_iphone_body) else null)
                for (phone in known) sheet.choice(phone.displayName(), icon = R.drawable.carlink_ic_phone_iphone,
                    selected = phone.address.equals(current, ignoreCase = true)) {
                    DiPlayPreferences.selectPrimaryPhone(activity, phone.address)
                    onChanged()
                    then()
                }
                for (device in fresh) sheet.choice(device.name, icon = R.drawable.carlink_ic_bluetooth) {
                    PhoneLink.remember(activity, device.address, device.name, PhoneKind.IPHONE)
                    onChanged()
                    then()
                }
                sheet.choice(activity.getString(R.string.carlink_home_bluetooth_settings), icon = R.drawable.carlink_ic_bluetooth_searching) {
                    runCatching { activity.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
                sheet.choice(activity.getString(R.string.manual_input_mac), icon = R.drawable.carlink_ic_text_fields) { enterAddress(then) }
                sheet.show()
            }
        }, "carlink-phones").start()
    }

    private fun enterAddress(then: () -> Unit) {
        val sheet = CarLinkSheet(activity, activity.getString(R.string.manual_input_mac))
        val input = sheet.field("00:11:22:33:44:55", "")
        sheet.button(activity.getString(R.string.carlink_settings_wifi_save)) {
            val address = input.text.toString().trim().uppercase(Locale.US)
            if (!BluetoothAdapter.checkBluetoothAddress(address)) {
                sheet.showError(activity.getString(R.string.manual_bluetooth_input_invalid_mac))
                false
            } else {
                DiPlayPreferences.savePhone(activity, address, "iPhone")
                onChanged()
                then()
                true
            }
        }.button(activity.getString(R.string.carlink_home_cancel)).show()
    }

    private fun message(title: Int, body: Int) = CarLinkSheet.message(activity, title, body)

    companion object {
        /** For the whole process: the receiver keeps waiting while this screen is closed and opened again. */
        @Volatile private var waitingForAndroidPhone = false

        /** The driver ended wireless Android Auto on the phone: the receiver still runs but no longer listens. */
        @Volatile private var phoneEnded = false

        /**
         * Android Auto disconnected. Always clears the waiting flag so Home never hangs on a ByeBye or broken
         * link. Only a driver-initiated exit from the car pauses automatic starts (matching modern CarLink's
         * SessionManager) and marks the receiver's listeners stopped so the next start wakes them.
         */
        fun onAndroidAutoDisconnected(context: Context, isUserExit: Boolean, isClean: Boolean) {
            if (!waitingForAndroidPhone) return
            waitingForAndroidPhone = false
            if (isUserExit) {
                phoneEnded = true
                LegacySettingsPrefs.setAutoConnectPaused(context, true)
            } else {
                phoneEnded = false
            }
        }

        /** A connection error ends the current wait without pausing automatic starts. */
        fun onAndroidAutoError() {
            waitingForAndroidPhone = false
        }

        /** Kept for callers/tests representing a driver exit from Android Auto. */
        fun onEndedOnPhone(context: Context) = onAndroidAutoDisconnected(context, isUserExit = true, isClean = true)

        /** The last automatic wireless start. */
        private var startedAt = Long.MIN_VALUE / 2

        private fun androidAutoConnection(context: Context): CommManager.ConnectionState? =
            if (App.androidModeEnabled) runCatching { App.provide(context).commManager.connectionState.value }.getOrNull() else null

        internal fun androidAutoRunning(context: Context): Boolean = when (androidAutoConnection(context)) {
            null, is CommManager.ConnectionState.Disconnected, is CommManager.ConnectionState.Error -> false
            else -> true
        }

        /**
         * No phone may start by itself: a session runs, a box is on the cable, or the receiver already waits
         * for an Android phone. An iPhone ([arriving]) may take over from a receiver that only waits.
         */
        private val usbHold = UsbPriorityHold()

        fun noteUsbBoxSeen(nowMs: Long = SystemClock.elapsedRealtime()) {
            synchronized(usbHold) { usbHold.update(true, nowMs) }
        }

        fun clearUsbPriorityHold() {
            synchronized(usbHold) { usbHold.clear() }
        }

        /** True while a recognized USB box/phone is present or within 20 s of disappearing (e.g. box restart). */
        fun hasUsbPriority(context: Context, nowMs: Long = SystemClock.elapsedRealtime()): Boolean {
            val present: Boolean? = runCatching {
                val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return@runCatching null
                usb.deviceList // verifies inventory is readable
                LegacyAutoKitActivity.findAttachedBox(context) != null ||
                    attachedAndroidPhone(context) != null ||
                    attachedPhone(context, PhoneKind.IPHONE) != null
            }.getOrNull()
            return synchronized(usbHold) { usbHold.update(present, nowMs) }
        }

        fun otherSessionRunning(context: Context): Boolean =
            AutoKitLink.blockedByOtherSession(CarPlayBackgroundSession.hasSession(), androidAutoRunning(context))

        fun busy(context: Context, arriving: PhoneKind? = null): Boolean =
            CarPlayBackgroundSession.hasSession() || androidAutoRunning(context) ||
                (waitingForAndroidPhone && arriving == PhoneKind.ANDROID) || AutoKitLink.inSession || hasUsbPriority(context)

        private const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"

        /** Google's Android Auto is installed on this screen. */
        fun androidAutoInstalled(context: Context): Boolean =
            runCatching { context.packageManager.getPackageInfo(ANDROID_AUTO_PACKAGE, 0) }.isSuccess

        /** Its car mode is not switched off here, as Google does on screens it does not support as phones. */
        fun androidAutoCanRunCar(context: Context): Boolean = runCatching {
            context.packageManager.queryIntentActivities(
                Intent("com.google.android.gms.carsetup.START_DUPLEX").setPackage(ANDROID_AUTO_PACKAGE), 0).isNotEmpty()
        }.getOrDefault(false)

        fun offersAndroidAutoOnScreen(context: Context): Boolean =
            LegacySettingsPrefs.androidAutoOnScreen(context) && androidAutoInstalled(context) && androidAutoCanRunCar(context)

        private const val TAG = "CarLinkConnector"
        private const val ACCESSORY_WAIT_MILLIS = 30_000L
        private const val RECONNECT_REST_MILLIS = 1_500L
        private const val RECONNECT_WAIT_MILLIS = 12_000L
        private const val SAME_ATTACH_MILLIS = 5_000L
        private const val HOME_REST_MILLIS = 60_000L
        private const val DISCONNECT_QUIET_MILLIS = 10_000L

        /** Every phone on USB, or null when the list cannot be read. Not for the main thread. */
        fun phonesOnCable(context: Context): List<UsbDevice>? = runCatching {
            (context.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values
                .filter { PhoneClassifier.classify(MirrorUsbAttach.identity(it)).isPhone }
        }.getOrNull()

        /** The phone on USB, if one is plugged in; accessory mode belongs to the running receiver. */
        fun attachedPhone(context: Context, kind: PhoneKind): UsbDevice? = runCatching {
            (context.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values.firstOrNull {
                PhoneClassifier.classify(MirrorUsbAttach.identity(it)) == kind
            }
        }.getOrNull()

        fun attachedAndroidPhone(context: Context): UsbDevice? = attachedPhone(context, PhoneKind.ANDROID)
    }
}

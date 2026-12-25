package com.carlink.core.connection

import com.shilapi.xcertplay.transport.ModuleIap2Route
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.util.Log
import com.andrerinas.openheadunit.connection.ExternalBtTransportPolicy
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.ExternalBluetoothProbe
import com.carlink.core.detect.HeadUnitDetector
import com.carlink.core.detect.StereoBluetooth
import com.carlink.core.detect.KnownPhones
import com.carlink.core.detect.PhoneClassifier
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.entry.UsbRouterActivity
import com.carlink.core.settings.CarLinkPreferences
import com.carlink.core.settings.WifiEnvironmentReader
import com.carlink.core.settings.UnifiedSettingsStore
import com.carlink.core.settings.WirelessPath
import com.carlink.core.settings.isValid

/**
 * [SessionManager.Environment] on a real device. [enginePreflight] adds each engine's own checks
 * (CarPlay authentication, VPN consent for USB CarPlay) to [DevicePreflight].
 */
class DeviceEnvironment(
    context: Context,
    private val enginePreflight: (SessionRequest, WirelessPath?) -> List<Problem> = { _, _ -> emptyList() },
) : SessionManager.Environment {
    private val app = context.applicationContext
    private val preferences = CarLinkPreferences(app)
    private val unified = UnifiedSettingsStore(app)
    private val knownPhones = KnownPhones(app)
    private val paths = PathMemory(app)
    private val callMicrophone = CallMicrophoneWatch(app)
    private val fyt = FytHeadUnit.createIfFyt(app)
    private val qzd = QzdHeadUnit.createIfPresent(app)

    override val autoConnectUsb get() = preferences.autoConnectUsb
    override val autoConnectBluetooth get() = preferences.autoConnectBluetooth
    override var autoConnectPaused: Boolean
        get() = preferences.autoConnectPaused
        set(value) { preferences.autoConnectPaused = value }

    // The head unit server needs no Bluetooth, so a stereo whose Bluetooth CarLink cannot use still has it (#70).
    override fun wirelessUnavailable(engine: Engine): Boolean {
        if (!wirelessBlocked(effectiveStereo(app), preferences.wirelessOnExternalBluetooth, engine)) return false
        if (engine != Engine.ANDROID_AUTO) return true
        val settings = unified.load()
        return !WirelessPolicy.canProbeHeadUnitServer(settings, WifiEnvironmentReader.read(app, settings))
    }

    private val rechecking = java.util.concurrent.atomic.AtomicBoolean(false)
    /** The latest blocked request's engine and callback: a second block while a recheck runs replaces the first. */
    @Volatile private var recheck: Pair<Engine, () -> Unit>? = null

    override fun recheckStereo(engine: Engine, changed: () -> Unit) {
        if (ExternalBluetoothProbe.settled()) return
        recheck = engine to changed
        if (!rechecking.compareAndSet(false, true)) return
        Thread({
            try {
                // The probe re-takes at most every 3 s and is final 180 s after the first one.
                while (!ExternalBluetoothProbe.settled() && recheck?.first?.let(::wirelessUnavailable) == true) {
                    Thread.sleep(3_000)
                    runCatching { ExternalBluetoothProbe.await(app) }
                }
            } finally {
                rechecking.set(false)
            }
            recheck?.second?.invoke()
        }, "carlink-stereo-recheck").apply { isDaemon = true }.start()
    }

    override fun preflight(request: SessionRequest, path: WirelessPath?): List<Problem> {
        val settings = unified.load()
        val wifi = WifiEnvironmentReader.read(app, settings)
        val facts = DevicePreflight.facts(app, request.phoneAddress)
        val stereo = effectiveStereo(app)
        val moduleOn = preferences.wirelessOnExternalBluetooth
        val viaModule = when (request.engine) {
            Engine.ANDROID_AUTO -> moduleRoute(stereo, moduleOn) != null
            Engine.CARPLAY -> moduleCarPlay(stereo, moduleOn)
        }
        // The module carries Bluetooth and the phone pairs with it, so no check asks for Android's
        // radio or an Android pairing (CarPlay was blocked "not paired" on a module stereo, 2026-11-04).
        val engine = enginePreflight(request, path).filterNot { viaModule && it in MODULE_IRRELEVANT }
        return (DevicePreflight.check(request, path, facts, settings, wifi, viaModule) + engine).distinct()
    }

    override fun wirelessPaths(request: SessionRequest): List<WirelessPath> = wirelessPathChoice(request).paths

    override fun wirelessPathChoice(request: SessionRequest): WirelessPathChoice {
        val settings = unified.load()
        val wifi = WifiEnvironmentReader.read(app, settings)
        val lastWorking = request.phoneAddress?.let { paths.lastWorking(request.engine, it) }
        val inputs = WirelessPolicy.Inputs(
            engine = request.engine,
            settings = settings,
            wifi = wifi,
            headUnit = HeadUnitDetector.looksLikeCarDisplay(app),
            lastWorking = lastWorking,
            wifiDirect = WifiDirectSupport.supported(app),
            canAutoStartHotspot = preferences.autoCarHotspot &&
                com.shilapi.xcertplay.network.CarHotspotTethering.permitted(app),
        )
        val candidates = WirelessPolicy.candidates(inputs)
        val automatic = settings.connectionMethod == com.carlink.core.settings.ConnectionMethod.AUTOMATIC
        fun choice(paths: List<WirelessPath>) = WirelessPathChoice(paths,
            WirelessPolicy.automaticOrderNote(paths, inputs).takeIf { automatic })
        val serverReady by lazy { preflight(request, WirelessPath.HEADUNIT_SERVER).isEmpty() }
        WirelessPolicy.cs75AaChoice(request, inputs, candidates, HeadUnitQuirks.aaNativeBluetoothRefused()) {
            serverReady
        }?.let { return it }
        if (settings.connectionMethod == com.carlink.core.settings.ConnectionMethod.AUTOMATIC &&
            WirelessPolicy.iphoneHotspotSkipsSameWifi(request.engine, wifi)) {
            EventLog.add("CarLink", "this screen is on an iPhone Personal Hotspot: Same Wi-Fi is not tried, Wi-Fi Direct is")
        }
        if (request.engine != Engine.ANDROID_AUTO || !WirelessPolicy.canProbeHeadUnitServer(settings, wifi)) {
            return choice(candidates)
        }
        // A usable native path already probes 5277 while receiving the native handshake on 5288.
        // Use one TCP-only attempt when the native route cannot start; never run two probes in parallel.
        val nativeBlocked = wirelessBlocked(effectiveStereo(app), preferences.wirelessOnExternalBluetooth, request.engine) ||
            preflight(request, candidates.first()).any { problem ->
                !(automatic && inputs.canAutoStartHotspot && problem == Problem.CAR_HOTSPOT_OFF)
            }
        val server = WirelessPath.HEADUNIT_SERVER
        if (!serverReady) return choice(candidates)
        if (nativeBlocked) return choice(listOf(server))
        // Keep the phone-server TCP fallback on a known link. The owner's automatic order
        // now keeps usable hotspot/shared-network routes ahead of Direct and its TCP fallback.
        return choice(if (lastWorking == server) {
            if (automatic) WirelessPolicy.serverBeforeDirect(candidates, inputs) else listOf(server) + candidates
        } else candidates)
    }

    override fun onIphoneHotspot(): Boolean =
        runCatching { WifiEnvironmentReader.read(app).joinedIphoneHotspot }.getOrDefault(false)

    override fun carPlayPictureNeverCame() {
        CarPlayHevcMemory(app).onNoPicture()
    }

    override fun carPlayPictureCame() {
        CarPlayHevcMemory(app).onPicture()
    }

    override fun rememberWorkingPath(engine: Engine, phoneAddress: String, path: WirelessPath) {
        paths.remember(engine, phoneAddress, path)
        if (path == WirelessPath.WIFI_DIRECT) WifiDirectSupport.connected(app)
        // It connected wirelessly, so its pairing works again.
        com.carlink.core.detect.PairingLoss.clear(app, phoneAddress)
    }

    override fun headUnitServerMissed(engine: Engine, phoneAddress: String) {
        if (paths.headUnitServerMissed(engine, phoneAddress)) {
            EventLog.add("CarLink", "$engine: the head unit server missed ${PathMemory.MISSES_TO_FORGET} starts in a row; " +
                "starting with Automatic again")
        }
    }

    override fun rememberPhone(phoneAddress: String, kind: PhoneKind?, name: String?) {
        kind?.let { knownPhones.remember(phoneAddress, it) }
        knownPhones.rememberName(phoneAddress, name)
        lastPhone(app).edit().putString(KEY_LAST_PHONE, phoneAddress).apply()
    }

    override fun usbSerial(attach: android.content.Intent?): String? = runCatching {
        val device = if (android.os.Build.VERSION.SDK_INT >= 33)
            attach?.getParcelableExtra(UsbManager.EXTRA_DEVICE, android.hardware.usb.UsbDevice::class.java)
        else @Suppress("DEPRECATION") attach?.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
        device?.serialNumber?.takeIf { it.isNotBlank() }
    }.getOrNull() // SecurityException without permission: unknown

    override fun modulePhoneWaitMillis(request: SessionRequest): Long? {
        if (request.transport != com.carlink.core.core.Transport.WIRELESS) return null
        val stereo = effectiveStereo(app)
        val moduleOn = preferences.wirelessOnExternalBluetooth
        return when (request.engine) {
            Engine.CARPLAY -> com.shilapi.xcertplay.transport.ModuleIap2Route.CONNECT_TIMEOUT_MILLIS.takeIf { moduleCarPlay(stereo, moduleOn) }
            Engine.ANDROID_AUTO -> MODULE_AA_WAIT_MILLIS.takeIf { moduleRoute(stereo, moduleOn) != null }
        }
    }

    override fun connectedPhones(): List<PhoneOption> = knownPhones.all()
        .filterKeys { BluetoothWarmup.linked(app, it) }
        .map { (address, kind) -> PhoneOption(address, knownPhones.nameOf(address), kind, present = true) }

    /** The iPhone the stereo's module reported for the last CarPlay link (address, name). */
    override fun modulePhone(engine: Engine): Pair<String, String?>? =
        if (engine == Engine.CARPLAY) com.shilapi.xcertplay.transport.ModuleIap2Route.lastPhone else null

    override fun usbPhonePresent(engine: Engine): Boolean =
        app.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty().any { device ->
            runCatching { com.carlink.core.entry.AiBoxUsbTrace.classify(app, device).engine == engine }.getOrDefault(false)
        }

    override fun usbPriorityPresent(): Boolean = observeUsbPriority(app, autoConnectUsb)

    override fun boxBlocksOtherUsb(attach: android.content.Intent?): Boolean {
        observeUsbPriority(app, autoConnectUsb)
        if (!confirmedBoxPresent) return false
        val device = attach?.let { UsbRouterActivity.usbDevice(it) } ?: return true
        return !isConfirmedAiBox(app, device)
    }

    /**
     * DiAuto's key and media receivers abort ordered key broadcasts; they are declared disabled
     * and enabled only while Android Auto is engaged, so CarPlay keeps the steering-wheel keys.
     */
    override fun onEngaged(engine: Engine?) {
        callMicrophone.setWatching(engine != null)
        fyt?.engaged(engine)
        qzd?.engaged(engine != null)
        if (preferences.rootMode) kotlin.concurrent.thread(name = "carlink-root") { com.carlink.core.settings.RootMode.projecting(engine != null) }
        val state = if (engine == Engine.ANDROID_AUTO) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        ANDROID_AUTO_KEY_RECEIVERS.forEach { name ->
            val component = ComponentName(app, name)
            runCatching {
                if (app.packageManager.getComponentEnabledSetting(component) != state) {
                    app.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
                }
            }.onFailure { Log.w(TAG, "could not set $name", it) }
        }
    }

    override fun warmUp(request: SessionRequest, done: () -> Unit): Boolean {
        // The stereo's module reaches the phone itself; paging it on Android's radio only cost 6 s.
        val stereo = effectiveStereo(app)
        val moduleOn = preferences.wirelessOnExternalBluetooth
        val viaModule = when (request.engine) {
            Engine.ANDROID_AUTO -> moduleRoute(stereo, moduleOn) != null
            Engine.CARPLAY -> moduleCarPlay(stereo, moduleOn)
        }
        if (viaModule && request.transport == com.carlink.core.core.Transport.WIRELESS) return false
        return request.phoneAddress?.let { BluetoothWarmup.start(app, it, done) } ?: false
    }

    @Suppress("DEPRECATION") // On API 28 the station may associate before a Network is visible.
    override fun stationJoined(): Boolean {
        if (!HeadUnitQuirks.aaNativeBluetoothRefused()) return true
        return runCatching {
            val wifi = app.getSystemService(android.net.wifi.WifiManager::class.java) ?: return true
            if (wifi.wifiState == android.net.wifi.WifiManager.WIFI_STATE_DISABLED) return false
            if (wifi.wifiState != android.net.wifi.WifiManager.WIFI_STATE_ENABLED) return true
            val info = wifi.connectionInfo ?: return true
            // Avoid turning the hotspot on while Wi-Fi is joining or obtaining an address.
            info.supplicantState !in setOf(android.net.wifi.SupplicantState.DISCONNECTED,
                android.net.wifi.SupplicantState.INACTIVE, android.net.wifi.SupplicantState.SCANNING) ||
                WifiEnvironmentReader.read(app).joinedNetworks > 0
        }.getOrDefault(true)
    }

    override fun hasSavedCarHotspotDetails(): Boolean =
        runCatching { unified.load().carHotspot.let { it.isValid() && it.password.isNotEmpty() } }.getOrDefault(false)

    // DiPlay's start: Android's own tethering call (needs "Modify system settings"), else the
    // head unit's shell through the local ADB the driver approved; never prompts.
    override fun turnOnCarHotspot(done: (Boolean) -> Unit): Boolean {
        if (!preferences.autoCarHotspot) return false
        if (!com.shilapi.xcertplay.network.CarHotspotTethering.permitted(app)) {
            EventLog.add("CarLink", "car hotspot: \"Modify system settings\" is not allowed")
            return false
        }
        kotlin.concurrent.thread(name = "carlink-hotspot") { done(enableSavedHotspot()) }
        return true
    }

    private fun enableSavedHotspot(): Boolean = runCatching {
        com.shilapi.xcertplay.network.CarHotspotTethering.enable(app, isCancelled = { false }, log = { EventLog.add("CarLink", it) })
    }.getOrNull() == com.shilapi.xcertplay.network.CarHotspotTethering.Result.READY

    override fun canCheckCarHotspotClients(): Boolean =
        HeadUnitQuirks.aaNativeBluetoothRefused() && preferences.autoCarHotspot

    override fun watchCarHotspotClients(): SessionManager.CarHotspotClientWatch? = CarHotspotClients.watch(app)

    override fun restartEmptyCarHotspot(stillEmpty: () -> Boolean, done: (Boolean) -> Unit): Boolean {
        val connectivity = app.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val stopped = runCatching {
            val stop = android.net.ConnectivityManager::class.java.getMethod("stopTethering", Int::class.javaPrimitiveType)
            if (!canCheckCarHotspotClients() || liveLinkOnCarHotspot() || !stillEmpty() ||
                !com.shilapi.xcertplay.network.CarHotspotTethering.permitted(app) ||
                com.shilapi.xcertplay.network.CarHotspotStatus.isEnabled(app) != true) return false
            // Android checks the caller's existing permissions. No new shell operation or grant.
            stop.invoke(connectivity, 0) // TETHERING_WIFI
        }.isSuccess
        if (!stopped) return false
        kotlin.concurrent.thread(name = "carlink-hotspot-restart") {
            val switchedOff = runCatching {
                val deadline = android.os.SystemClock.elapsedRealtime() + 3_000L
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    if (com.shilapi.xcertplay.network.CarHotspotStatus.isEnabled(app) == false) break
                    Thread.sleep(100)
                }
                com.shilapi.xcertplay.network.CarHotspotStatus.isEnabled(app) == false
            }.getOrDefault(false)
            // Once we switched it off, restore it even if the session ended in the meantime.
            done(switchedOff && enableSavedHotspot())
        }
        return true
    }

    override fun returnHome() = CarLinkCore.config.host.openHome(app, CarLinkHost.OpenReason.UNPLUGGED)

    override fun onOwnershipLost() = Connection.onOwnershipLost()

    override fun onAdopted(engine: Engine) = Connection.onAdopted(engine)

    override fun liveLinkOnCarHotspot(): Boolean =
        runCatching { SharedOwner.get(app).liveLinkOn(WirelessPath.CAR_HOTSPOT.name) }.getOrDefault(false)

    // pid and process name on every session line: two processes writing carlink.log must show (ProcessTag).
    override fun log(message: String) = EventLog.add("CarLink", com.carlink.core.diagnostics.ProcessTag.append(message))

    companion object {
        private val usbPriorityHold = UsbPriorityHold()
        private val confirmedBoxHold = UsbPriorityHold()
        private var confirmedBoxPresent = false

        private fun isConfirmedAiBox(context: Context, device: android.hardware.usb.UsbDevice): Boolean =
            com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context) &&
                com.shilapi.xcertplay.transport.IphoneUsbMatcher.isExperimentalAiBox(device)

        /** No SessionManager is created just to observe a boot-time USB inventory. */
        internal fun observeUsbPriority(context: Context, autoConnectUsb: Boolean = CarLinkPreferences(context).autoConnectUsb): Boolean {
            val seen = runCatching {
                val devices = context.getSystemService(UsbManager::class.java)?.deviceList?.values ?: return@runCatching null
                val box = devices.any { device -> com.carlink.core.autokit.AutoKitRoute.known(context, device) || isConfirmedAiBox(context, device) }
                val phone = autoConnectUsb && devices.any { com.carlink.core.entry.AiBoxUsbTrace.classify(context, it).engine != null }
                box to phone
            }.getOrNull()
            val now = android.os.SystemClock.elapsedRealtime()
            confirmedBoxPresent = seen?.first ?: confirmedBoxPresent
            val confirmedBoxHeld = confirmedBoxHold.update(seen?.first, now)
            val present = seen?.let { it.first || it.second }
            // Android-mode 18d1 phones share IDs with the AI Box. They are wired projection
            // devices, never identified as a box solely by VID/PID. Respect auto USB off.
            if (!autoConnectUsb && present == false && !confirmedBoxHeld) usbPriorityHold.clear()
            val wiredHeld = usbPriorityHold.update(present, now)
            return confirmedBoxHeld || wiredHeld
        }

        private const val TAG = "CarLink-Session"
        private const val KEY_LAST_PHONE = "address"
        /**
         * Android-Bluetooth problems that do not apply when the stereo's module carries Bluetooth.
         * No iPhone chosen too: the iPhone pairs with the module, which names it to the engine (#32).
         */
        private val MODULE_IRRELEVANT = setOf(Problem.BLUETOOTH_OFF, Problem.PHONE_NOT_PAIRED, Problem.PAIRING_LOST,
            Problem.NO_IPHONE_SELECTED)
        /** DiAuto's ZBT carrier repeats the wake while the module reports no phone and speaks first by 20 s. */
        private const val MODULE_AA_WAIT_MILLIS = 20_000L

        /**
         * Whether the module route is on for [stereo]: by itself where the ZLink daemon answers
         * ([StereoBluetooth.ZLINK_DAEMON], verified end to end 2026-11-04), otherwise only with the
         * driver's "Wireless through the stereo's Bluetooth module (experimental)" ([moduleOn]).
         */
        /** The stereo as CarLink routes it: no module when the driver chose Android's own Bluetooth (Home's chip). */
        fun effective(context: Context, stereo: StereoBluetooth): StereoBluetooth =
            effective(CarLinkPreferences(context).useAndroidBluetooth, stereo)

        /** The driver picked this screen's own Bluetooth on Home: the module is ignored, as if absent. */
        fun effective(useAndroidBluetooth: Boolean, stereo: StereoBluetooth): StereoBluetooth =
            if (useAndroidBluetooth) StereoBluetooth.NONE else stereo

        fun effectiveStereo(context: Context): StereoBluetooth = effective(context, ExternalBluetoothProbe.current(context).classification)

        fun moduleEnabled(stereo: StereoBluetooth, moduleOn: Boolean): Boolean =
            moduleOn || stereo == StereoBluetooth.ZLINK_DAEMON

        /** This stereo's module carries Bluetooth for at least one engine (probe finished; [moduleEnabled]). */
        fun moduleCarriesBluetooth(context: Context): Boolean =
            ExternalBluetoothProbe.cached()?.classification?.let { effective(context, it) }?.let { stereo ->
                stereo.blocksWireless && moduleEnabled(stereo, CarLinkPreferences(context).wirelessOnExternalBluetooth)
            } == true

        /**
         * Whether CarLink blocks wireless [engine] on a stereo classified [stereo]; [moduleOn] is the
         * driver's opt-in (see [moduleEnabled]). The module unblocks Android Auto only: neither module
         * route carries CarPlay's iAP2.
         */
        fun wirelessBlocked(stereo: StereoBluetooth, moduleOn: Boolean, engine: Engine): Boolean =
            stereo.blocksWireless && !(moduleEnabled(stereo, moduleOn) && engine == Engine.ANDROID_AUTO) &&
                !(engine == Engine.CARPLAY && moduleCarPlay(stereo, moduleOn))

        /**
         * Wireless CarPlay through the stereo's module (DiPlay's ModuleIap2Route), only with the
         * driver's opt-in: a ZLink-type daemon that answered the probe (verified only against an
         * emulated daemon, 2026-11-04; on EXTERNAL_UNKNOWN nothing listens on 3152, #24), or an FYT
         * module's /dev/rf_serial (protocol read from FYT's own CarPlay, #11; not yet tried on a unit).
         */
        fun moduleCarPlay(stereo: StereoBluetooth, moduleOn: Boolean): Boolean = moduleCarPlayKind(stereo, moduleOn) != null

        fun moduleCarPlayKind(stereo: StereoBluetooth, moduleOn: Boolean): ModuleIap2Route.Kind? = when {
            !moduleOn -> null
            stereo == StereoBluetooth.ZLINK_DAEMON -> ModuleIap2Route.Kind.ZBT_DAEMON
            stereo == StereoBluetooth.FYT_MODULE -> ModuleIap2Route.Kind.FYT_RF_SERIAL
            else -> null
        }

        /**
         * The route wireless Android Auto takes through the stereo's Bluetooth module when it is on
         * ([moduleEnabled]), or null for Android's own Bluetooth (design/EXTERNAL_BLUETOOTH.md):
         * a ZLink-type daemon, or ZLink markers with no daemon seen yet, take ZBT; ZLink markers whose
         * `/dev/socket/zj_bt_socket` accepts a connect take ZJ_SOCKET; FYT's module takes BLINK.
         */
        fun moduleRoute(stereo: StereoBluetooth, moduleOn: Boolean): ExternalBtTransportPolicy.Route? = when {
            !moduleEnabled(stereo, moduleOn) -> null
            stereo == StereoBluetooth.ZLINK_DAEMON || stereo == StereoBluetooth.EXTERNAL_UNKNOWN -> ExternalBtTransportPolicy.Route.ZBT
            stereo == StereoBluetooth.ZJ_SOCKET -> ExternalBtTransportPolicy.Route.ZJ_SOCKET
            stereo == StereoBluetooth.FYT_MODULE -> ExternalBtTransportPolicy.Route.BLINK
            else -> null
        }

        private fun lastPhone(context: Context) = context.getSharedPreferences("carlink_last_phone", Context.MODE_PRIVATE)

        /** The phone the driver last connected or asked for; Home's main button offers it first. */
        fun lastPhoneAddress(context: Context): String? = lastPhone(context).getString(KEY_LAST_PHONE, null)

        val ANDROID_AUTO_KEY_RECEIVERS = listOf(
            "com.andrerinas.openheadunit.connection.CarKeyReceiver",
            "com.andrerinas.openheadunit.app.RemoteControlReceiver",
            "androidx.media.session.MediaButtonReceiver",
        )
    }
}

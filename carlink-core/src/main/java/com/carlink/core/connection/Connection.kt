package com.carlink.core.connection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.core.Engine
import com.carlink.core.settings.WifiEnvironmentReader
import com.carlink.core.settings.UnifiedSettings
import com.carlink.core.settings.UnifiedSettingsStore
import com.carlink.core.settings.CarBrand
import com.carlink.core.settings.CarBrandStore
import com.carlink.core.settings.VehicleProfile
import com.carlink.core.settings.WifiEnvironment
import com.carlink.core.settings.WirelessPath
import com.carlink.core.settings.isValid
import com.carlink.core.connection.aa.AaSessionSettings
import com.carlink.core.detect.BluetoothDiagnostics
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * CarLink's single [SessionManager] with the real engines (main process). Everything that starts,
 * stops or watches a session goes through [get].
 */
object Connection {
    /**
     * Whether this stereo has the FCE firmware's source service (Changan CS75 Plus 2023): Settings offers
     * what only works there. A service lookup: call it off the main thread.
     */
    fun hasFceSourceService(): Boolean = FceWheelKeys.present()
    private const val TAG = "CarLink-Connection"

    @Volatile private var instance: SessionManager? = null

    fun get(context: Context): SessionManager = instance ?: synchronized(this) {
        instance ?: create(context.applicationContext).also {
            instance = it
            // Another CarLink process changed the shared session (SharedOwner): look at it on the main thread.
            SharedOwner.observe(context.applicationContext, Handler(Looper.getMainLooper())) { it.onOwnerRecordChanged() }
            watchRadios(context.applicationContext, it)
            appContext = context.applicationContext
            watchSessionForDiagnostics(it)
        }
    }

    /** Capture USB presence without eagerly starting the session manager on a cold boot. */
    fun onUsbInventoryChanged(context: Context) {
        instance?.onUsbInventoryChanged() ?: DeviceEnvironment.observeUsbPriority(context.applicationContext)
    }

    /** For diagnostics that need a context when a session connects ([com.carlink.core.diagnostics.AudioWatch]). */
    @Volatile private var appContext: Context? = null

    /**
     * Location, Bluetooth or Wi-Fi switched on from anywhere (quick settings included): a start
     * blocked on it checks again at once. Only returning through Home's own fix button did, so a
     * driver who turned Location on from the panel stayed blocked (Galaxy Tab, 2026-10-27).
     */
    private fun watchRadios(app: Context, sessions: SessionManager) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) {
                // Wi-Fi's state is a sticky broadcast: registering replays the current one, which is not a change.
                if (isInitialStickyBroadcast) return
                val turnedOn = when (intent.action) {
                    android.location.LocationManager.MODE_CHANGED_ACTION ->
                        app.getSystemService(android.location.LocationManager::class.java)
                            ?.let(androidx.core.location.LocationManagerCompat::isLocationEnabled) == true
                    android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED ->
                        intent.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, -1) == android.bluetooth.BluetoothAdapter.STATE_ON
                    android.net.wifi.WifiManager.WIFI_STATE_CHANGED_ACTION ->
                        intent.getIntExtra(android.net.wifi.WifiManager.EXTRA_WIFI_STATE, -1) == android.net.wifi.WifiManager.WIFI_STATE_ENABLED
                    else -> false
                }
                if (turnedOn) sessions.onSettingsChanged()
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.location.LocationManager.MODE_CHANGED_ACTION)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(android.net.wifi.WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        androidx.core.content.ContextCompat.registerReceiver(app, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /**
     * Starts Android Auto's ":aa" process ahead of time (reading one setting starts the process
     * but not the engine), so a phone plugged in later does not wait for a cold process start:
     * 4.5 s from plug-in to the engine on the tablet (2026-10-09). Cheap when it already runs.
     * Skipped on a memory-tight unit that knows no Android phone ([EnginePrewarmPolicy]).
     */
    fun prewarm(context: Context) {
        val app = context.applicationContext
        // App start and Home's resume both ask within milliseconds of each other on a cold start.
        if (!prewarming.compareAndSet(false, true)) return
        Thread({
            try {
                val known = runCatching { com.carlink.core.detect.KnownPhones(app).all().values }.getOrDefault(emptyList())
                if (!EnginePrewarmPolicy.shouldPrewarm(DeviceCapabilities.signals(app), known)) {
                    logPrewarmSkipped()
                    return@Thread
                }
                val started = android.os.SystemClock.uptimeMillis()
                runCatching { com.carlink.core.engine.AndroidAutoSettings.read(app, listOf("wifi-connection-mode")) }
                    .onFailure { com.carlink.core.diagnostics.EventLog.add("CarLink", "Android Auto engine warm-up failed: ${it.javaClass.simpleName}: ${it.message}") }
                val took = android.os.SystemClock.uptimeMillis() - started
                if (took > 300) com.carlink.core.diagnostics.EventLog.add("CarLink", "Android Auto engine process warmed in $took ms")
            } finally {
                prewarming.set(false)
            }
        }, "carlink-prewarm").start()
    }

    private val prewarming = java.util.concurrent.atomic.AtomicBoolean(false)
    private val prewarmSkipLogged = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun logPrewarmSkipped() {
        if (prewarmSkipLogged.compareAndSet(false, true)) {
            com.carlink.core.diagnostics.EventLog.add("CarLink",
                "Android Auto engine not prewarmed: no Android phone known (it starts when one connects)")
        }
    }

    /** Home is in front: start the last-used phone wirelessly when the rules allow (see [SessionManager.onHomeShown]). */
    @android.annotation.SuppressLint("MissingPermission") // The name is read only when the permission allows.
    fun onHomeShown(context: Context) {
        val app = context.applicationContext
        afterProbe(app) { homeShown(app) }
    }

    /**
     * The stereo reported ACC on ([HeadUnitSignals]): Home's automatic start, as if Home were shown,
     * once Bluetooth is back (FYT turns it off at ACC off and on again at ACC on), at most 15 s later.
     */
    fun onCarStarted(context: Context) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val deadline = android.os.SystemClock.uptimeMillis() + CAR_START_BLUETOOTH_WAIT_MILLIS
        main.post(object : Runnable {
            override fun run() {
                val on = runCatching {
                    app.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true
                }.getOrDefault(false)
                if (!on && android.os.SystemClock.uptimeMillis() < deadline) {
                    main.postDelayed(this, 1_000)
                    return
                }
                afterProbe(app) {
                    get(app).onCarStarted()
                    homeShown(app, "acc")
                }
            }
        })
    }

    private const val CAR_START_BLUETOOTH_WAIT_MILLIS = 15_000L

    /** A known phone's Bluetooth connected and Home is in front ([SessionManager.onBluetoothPhone]). */
    fun onBluetoothPhone(context: Context, address: String, kind: com.carlink.core.core.PhoneKind, name: String?) {
        val app = context.applicationContext
        afterProbe(app) { get(app).onBluetoothPhone(address, kind, name) }
    }

    /**
     * Before the stereo-Bluetooth probe is final, a module stereo looks "wireless unavailable" and
     * the first start of the drive was dropped (a probe taken while the stereo was still starting
     * blocked it until the app restarted, 2026-11-10): decide once a fresh probe is in (≤ 2 s).
     */
    private fun afterProbe(app: Context, then: () -> Unit) {
        if (com.carlink.core.detect.ExternalBluetoothProbe.settled()) return then()
        Thread({
            runCatching { com.carlink.core.detect.ExternalBluetoothProbe.await(app) }
                .onFailure { com.carlink.core.diagnostics.EventLog.add("CarLink", "stereo Bluetooth probe failed (${it.javaClass.simpleName}: ${it.message}); deciding without it") }
            android.os.Handler(android.os.Looper.getMainLooper()).post(then)
        }, "carlink-home-probe").start()
    }

    private fun homeShown(app: Context, by: String = "home") {
        val known = com.carlink.core.detect.KnownPhones(app)
        val bonded = runCatching {
            app.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.associate { com.carlink.core.detect.KnownPhones.normalize(it.address) to it.name }
        }.getOrNull().orEmpty()
        // Every phone CarLink knows, with whether its Bluetooth is connected now (PhoneChoice). On an
        // ordinary stereo a phone no longer paired with Android cannot start: it failed "not paired"
        // on every Home (issue #18), so only paired phones are candidates there.
        val viaModule = DeviceEnvironment.moduleCarriesBluetooth(app)
        val options = known.all().filterKeys { viaModule || it in bonded }.map { (address, kind) ->
            PhoneOption(address, bonded[address] ?: known.nameOf(address), kind,
                present = address in bonded && BluetoothWarmup.linked(app, address))
        }
        get(app).onHomeShown(options, DeviceEnvironment.lastPhoneAddress(app), by)
    }

    /**
     * What the engines may do in this car: the chosen [carBrand]'s profile (only BYD is
     * [VehicleProfile.BYD_DILINK]), or what this device looks like when the driver never chose.
     */
    fun vehicleProfile(context: Context): VehicleProfile = CarBrandStore(context).profile()

    /** The driver's car brand, or null when they never chose (then [CarBrand.detect] may still say BYD). */
    fun carBrand(context: Context): CarBrand? = CarBrandStore(context).chosen()

    /**
     * Stores the driver's car brand. Only its [CarBrand.profile] reaches the engines; the brand is
     * never sent to the phone (see [CarBrand]). Android Auto reads the profile at each session
     * start; CarPlay's hooks read it at app start, so they are installed again here when the
     * profile changes ([CarPlayAdapter.install] only sets DiPlay's host fields, so a second call is
     * safe). The driver is told it applies from the next connection: Android Auto's session keeps
     * its profile, and DiPlay reads the BYD switch each time it uses a BYD feature, so a running
     * CarPlay session is consistent only after a reconnect.
     */
    fun setCarBrand(context: Context, brand: CarBrand) {
        val app = context.applicationContext
        if (CarBrandStore(app).set(brand)) CarPlayAdapter.install(app, brand.profile)
    }

    /**
     * Before car brands: [VehicleProfile.BYD_DILINK] stores [CarBrand.BYD]; [VehicleProfile.GENERIC]
     * keeps a chosen non-BYD brand and otherwise stores [CarBrand.OTHER].
     */
    @Deprecated("Choose a car brand; its profile follows from it.", ReplaceWith("Connection.setCarBrand(context, brand)"))
    fun setVehicleProfile(context: Context, profile: VehicleProfile) {
        val current = carBrand(context)
        val brand = if (current != null && current.profile == profile) current else CarBrand.fromProfile(profile)
        setCarBrand(context, brand)
    }

    private fun create(app: Context): SessionManager {
        val unified = UnifiedSettingsStore(app)
        val adapters = mapOf(
            Engine.CARPLAY to CarPlayAdapter(app),
            Engine.ANDROID_AUTO to AndroidAutoAdapter(app) { vehicleProfile(app) },
        )
        val environment = DeviceEnvironment(app) { request, path -> enginePreflight(app, unified.load(), request, path) }
        com.carlink.core.detect.PairingLoss.watch(app)
        return SessionManager(
            adapters = adapters,
            environment = environment,
            applySettings = { plan -> applySession(app, plan) },
            worker = Executors.newSingleThreadExecutor { Thread(it, "carlink-session") },
            main = Handler(Looper.getMainLooper()),
            profiles = ConnectionProfiles.sharedPreferences(app),
            owners = SharedOwner.get(app),
        )
    }

    // Process-lifetime scope, like the Connection singleton itself. Diagnostics only.
    private val diagScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var diagnosticsActivationAtAttempt: Pair<Engine, String>? = null

    private fun watchSessionForDiagnostics(manager: SessionManager) {
        runCatching {
            BluetoothDiagnostics.setSessionPhaseProvider { sessionPhaseLabel(manager.state.value) }
            BluetoothDiagnostics.setConnectingProvider {
                val state = manager.state.value
                state is SessionState.Active && state.phase != SessionState.Phase.Connected
            }
            diagScope.launch {
                var previous: SessionState = manager.state.value
                manager.state.collect { current ->
                    runCatching { onSessionTransition(manager, previous, current) }
                    previous = current
                }
            }
        }
    }

    private fun onSessionTransition(manager: SessionManager, previous: SessionState, current: SessionState) {
        val wasConnected = previous is SessionState.Active &&
            previous.phase == SessionState.Phase.Connected
        val isConnected = current is SessionState.Active &&
            current.phase == SessionState.Phase.Connected
        if (current is SessionState.Active && current.phase == SessionState.Phase.Starting &&
            (previous !is SessionState.Active || previous.phase != SessionState.Phase.Starting ||
                previous.attempt != current.attempt || previous.request != current.request)
        ) {
            BluetoothDiagnostics.onSessionStarting()
        }
        // Once per real connection, from the process that owns it: a followed session (another process
        // owns it) gets none, an adopted one gets them from onAdopted without asking the car's source again.
        if (isConnected && !wasConnected && !current.request.adopted && manager.ownsSession()) {
            BluetoothDiagnostics.onSessionConnected("${current.request.engine}")
            connectedWatchers(current.request.engine)
            val activation = diagnosticsActivationAtAttempt?.takeIf { it.first == current.request.engine }?.second
            if (!activation.isNullOrEmpty()) appContext?.let { com.carlink.core.diagnostics.FceProbe.runOnce(it, activation) }
            appContext?.let { FceWheelKeys.start(it, current.request.engine, manager.ownerToken) }
        }
        if (wasConnected && !isConnected) {
            ProjectionQuiet.active = false
            com.carlink.core.diagnostics.DeviceVitals.stop()
            com.carlink.core.diagnostics.AudioWatch.stop()
            com.carlink.core.diagnostics.CarKeyWatch.stop()
            FceWheelKeys.stop()
        }
        // Left Connected but still Active (for example Retrying): drop the pending after30s dump.
        if (wasConnected && !isConnected && current is SessionState.Active) {
            BluetoothDiagnostics.onSessionLeftConnected(sessionPhaseLabel(current))
        }
        if (previous is SessionState.Active && current !is SessionState.Active) {
            BluetoothDiagnostics.onSessionEnded(sessionPhaseLabel(previous))
        }
    }

    /** The per-connection watchers (picture quiet, vitals, audio and key diagnostics). */
    private fun connectedWatchers(engine: com.carlink.core.core.Engine) {
        ProjectionQuiet.active = true
        com.carlink.core.diagnostics.DeviceVitals.start("$engine")
        appContext?.let { com.carlink.core.diagnostics.AudioWatch.start(it, "$engine") }
        appContext?.let { com.carlink.core.diagnostics.CarKeyWatch.start(it, "$engine") }
    }

    /** This process took over a running session ([SessionManager]'s adoption): its watchers, once. */
    internal fun onAdopted(engine: com.carlink.core.core.Engine) {
        connectedWatchers(engine)
        val app = appContext ?: return
        val recorded = runCatching { SharedOwner.get(app).read().source }.getOrNull()
        FceWheelKeys.adopt(app, engine, instance?.ownerToken, recorded)
    }

    /** Another process owns the session now: its wheel keys and car source stay with that process. */
    internal fun onOwnershipLost() {
        FceWheelKeys.detach()
    }

    private fun sessionPhaseLabel(state: SessionState): String = when (state) {
        SessionState.Idle -> "idle"
        is SessionState.Blocked -> "blocked"
        is SessionState.Failed -> "failed/${state.reason}"
        is SessionState.Active -> {
            val phase = when (val p = state.phase) {
                SessionState.Phase.Starting -> "starting"
                SessionState.Phase.Connected -> "connected"
                is SessionState.Phase.Progress -> "progress/${p.stage}"
                is SessionState.Phase.Retrying -> "retrying/${p.stage}"
            }
            "${state.request.engine}/$phase"
        }
    }

    /** Settings with the car's own hotspot filled in where the firmware lets CarLink read it. */
    fun effectiveSettings(settings: UnifiedSettings, wifi: WifiEnvironment): UnifiedSettings =
        if (!settings.carHotspot.isValid() && wifi.systemHotspot != null) settings.copy(carHotspot = wifi.systemHotspot) else settings

    /** Writes the session's settings into its engine (worker thread; IPC to ":aa" for Android Auto). */
    private fun applySession(app: Context, plan: SessionPlan) {
        val started = android.os.SystemClock.uptimeMillis()
        try {
            writeSession(app, plan)
        } finally {
            com.carlink.core.diagnostics.EventLog.add("CarLink",
                "${plan.engine} settings written in ${android.os.SystemClock.uptimeMillis() - started} ms")
        }
    }

    /** Why the FYT module port must stay closed this session, in the words BlinkRefusal uses for Android Auto. */
    private fun stockCarLinkRefusal(app: Context): String? {
        val stock = com.andrerinas.openheadunit.connection.blink.StockCarLink
        return when (stock.state(app.packageManager)) {
            com.andrerinas.openheadunit.connection.blink.StockCarLink.State.ENABLED -> com.andrerinas.openheadunit.connection.blink.BlinkRefusal.STOCK_CLIENT_ENABLED.message
            com.andrerinas.openheadunit.connection.blink.StockCarLink.State.DISABLED_PERSISTENT -> com.andrerinas.openheadunit.connection.blink.BlinkRefusal.STOCK_CLIENT_RUNNING.message
            else -> null
        }
    }

    private fun writeSession(app: Context, plan: SessionPlan) {
        val stored = UnifiedSettingsStore(app).load()
        diagnosticsActivationAtAttempt = plan.engine to stored.advancedDiagnostics.activation
        val wifi = WifiEnvironmentReader.read(app, stored)
        val settings = effectiveSettings(stored, wifi)
        val profile = vehicleProfile(app)
        // Every start, so the HEVC fallback knows whether this attempt sends HEVC (presets: never).
        val privateIphone = app.packageName == "com.carlink.app.aiboxtest" && plan.engine == Engine.CARPLAY
        val initialPicture = automaticPicture(app, settings)
        val preferredPicture = if (privateIphone) {
            val supported = runCatching { DeviceCapabilities.read(app).hardwareHevc }.getOrDefault(false)
            EventLog.add("CarLink", "Private iPhone codec: prefer HEVC hardware=" + supported)
            initialPicture.copy(carPlayHevc = supported)
        } else initialPicture
        val picture = VideoSurfaceMemory.reconcile(app, CarPlayHevcMemory(app).apply(preferredPicture,
            exempt = !privateIphone && carBrand(app)?.isChanganCs75Plus == true), settings.picture)
        when (plan.engine) {
            Engine.CARPLAY -> {
                // CarLink: wireless CarPlay's iAP2 link through the stereo's module (opt-in).
                val route = com.shilapi.xcertplay.transport.ModuleIap2Route
                val kind = DeviceEnvironment.moduleCarPlayKind(DeviceEnvironment.effectiveStereo(app),
                    com.carlink.core.settings.CarLinkPreferences(app).wirelessOnExternalBluetooth)
                    .takeIf { plan.transport == com.carlink.core.core.Transport.WIRELESS }
                route.enabled = kind != null
                kind?.let { route.kind = it }
                // FYT's own Car Link app reads the same port; two readers split the iPhone's bytes.
                route.refusal = if (kind == com.shilapi.xcertplay.transport.ModuleIap2Route.Kind.FYT_RF_SERIAL) {
                    stockCarLinkRefusal(app)
                } else null
                if (kind != null) {
                    com.carlink.core.diagnostics.EventLog.add("CarLink", "CarPlay Bluetooth through the stereo's module: $kind (experimental)" +
                        (route.refusal?.let { "; refused: $it" } ?: ""))
                }
                // The car button in CarPlay: the Changan logo for Changan and CS75 Plus, the default car icon in every other car.
                com.shilapi.xcertplay.CarPlayHostIntegration.carButtonIcon = CarPlayCarButton.icon(carBrand(app))
                val fineLocation = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                CarPlaySettingsPolicy.apply(app, CarPlaySettingsPolicy.map(settings, plan.path, profile, fineLocation,
                    brandName = CarLinkCore.config.accessoryName, picture = picture, audioStreams = QzdHeadUnit.audioStreams(app)).let {
                    if (privateIphone) it.copy(hevc = picture.carPlayHevc) else it
                })
                VideoSurfaceMemory.written(app, Engine.CARPLAY, picture, settings.picture)
            }
            Engine.ANDROID_AUTO -> {
                val moduleRoute = DeviceEnvironment.moduleRoute(DeviceEnvironment.effectiveStereo(app),
                    com.carlink.core.settings.CarLinkPreferences(app).wirelessOnExternalBluetooth)
                if (moduleRoute != null && plan.transport == com.carlink.core.core.Transport.WIRELESS) {
                    com.carlink.core.diagnostics.EventLog.add("CarLink", "Android Auto Bluetooth through the stereo's module: $moduleRoute (experimental)")
                }
                val values = AaSessionSettings.values(settings, plan.transport, plan.path, profile,
                    carName = CarLinkCore.config.accessoryName, panelDensityDpi = app.resources.displayMetrics.densityDpi, wifi = wifi,
                    picture = picture, moduleRoute = moduleRoute,
                    bydHeadUnit = VehicleProfile.detect(app) == VehicleProfile.BYD_DILINK,
                    stereoLights = HeadUnitSignals.lightsNight(app) != null, audioStreams = QzdHeadUnit.audioStreams(app))
                values.problem?.let { Log.w(TAG, "Android Auto settings: $it") }
                // The AI Box in Android mode uses its own settings (settings/AiBoxAndroidAutoSettings).
                val box = plan.transport == com.carlink.core.core.Transport.USB &&
                    com.carlink.core.entry.AiBoxAndroidMode.resolveSession(app, plan.aiBox,
                        plan.usbAttach?.let { com.carlink.core.entry.UsbRouterActivity.usbDevice(it) }).isBox
                // Put direct's saved values back first, so a value the box wrote last time is not kept
                // when this session leaves it to direct. Without a saved copy the box writes nothing.
                com.carlink.core.settings.AiBoxEngineRestore.restoreDirect(app)
                val sessionValues = if (box && com.carlink.core.settings.AiBoxEngineRestore.saveDirect(app)) {
                    val boxValues = com.carlink.core.settings.AiBoxAndroidAutoSettings.load(app)
                    com.carlink.core.diagnostics.EventLog.add("AIBox-USB", "Android Auto settings: box")
                    values.copy(values = com.carlink.core.settings.AiBoxAndroidAutoSettings.overlay(values.values, boxValues,
                        stereoLights = HeadUnitSignals.lightsNight(app) != null))
                } else {
                    values.copy(values = values.values + (com.carlink.core.settings.AiBoxAndroidAutoSettings.SETTINGS_SET_KEY to "direct"))
                }
                AaSessionSettings.apply(app, sessionValues)
                VideoSurfaceMemory.written(app, Engine.ANDROID_AUTO, picture, settings.picture)
            }
        }
    }

    /** Automatic picture from this device's decoders ([PicturePolicy]); probed once, on the session worker. */
    private fun automaticPicture(app: Context, settings: UnifiedSettings): PictureChoice {
        if (settings.picture != com.carlink.core.settings.Picture.AUTOMATIC) return PicturePolicy.ENGINE_DEFAULTS
        var choice = runCatching { PicturePolicy.choose(DeviceCapabilities.read(app)) }.getOrDefault(PicturePolicy.ENGINE_DEFAULTS)
        com.carlink.core.diagnostics.EventLog.add("CarLink", "Automatic picture: ${choice.summary}")
        // A known stereo's overrides, only under Automatic: a driver's Picture choice is never overridden.
        StereoQuirks.current()?.let { quirk ->
            choice = quirk.apply(choice)
            com.carlink.core.diagnostics.EventLog.add("CarLink", "Stereo quirk profile ${quirk.id}: ${quirk.describe()} (${quirk.evidence})")
        }
        // A Changan's CarPlay at 30 fps (settings/CarBrand.kt, ChanganPicture).
        com.carlink.core.settings.ChanganPicture.apply(carBrand(app), choice).takeIf { it != choice }?.let {
            choice = it
            com.carlink.core.diagnostics.EventLog.add("CarLink", "Changan: CarPlay ${it.carPlayFps} fps")
        }
        // Lite mode (settings/LiteMode): fewer frames and no extra GPU pass, never a lower resolution.
        val memory = com.carlink.core.settings.LiteModeMemory(app)
        if (com.carlink.core.settings.LitePicture.active(settings.liteMode, memory.engaged)) {
            choice = com.carlink.core.settings.LitePicture.apply(choice)
            com.carlink.core.diagnostics.EventLog.add("CarLink", "Lite mode ${settings.liteMode}" +
                (if (settings.liteMode == com.carlink.core.settings.LiteMode.AUTO) " (engaged: ${memory.reason})" else "") +
                ": Android Auto ${choice.aaFps} fps, CarPlay ${choice.carPlayFps} fps, same resolution")
        }
        LiteModeMonitor.lastAutomatic = choice
        return choice
    }

    /** Each engine's own checks, in [Problem] terms. */
    private fun enginePreflight(app: Context, settings: UnifiedSettings, request: SessionRequest, path: WirelessPath?): List<Problem> {
        if (request.engine != Engine.CARPLAY) return emptyList()
        val plan = SessionPlan(request.engine, request.transport, path, request.phoneAddress, request.phoneName, request.usbAttach)
        return CarPlayPreflight.check(app, plan, settings).map { problem ->
            when (problem) {
                CarPlayProblem.AuthenticationMissing -> Problem.CARPLAY_AUTH_MISSING
                CarPlayProblem.VpnConsentNeeded -> Problem.VPN_CONSENT
                is CarPlayProblem.PermissionsMissing -> Problem.PERMISSIONS
                CarPlayProblem.BluetoothOff -> Problem.BLUETOOTH_OFF
                CarPlayProblem.NoIphoneSelected -> Problem.NO_IPHONE_SELECTED
                is CarPlayProblem.IphoneNotBonded -> Problem.PHONE_NOT_PAIRED
                CarPlayProblem.WifiOff -> Problem.WIFI_OFF
                is CarPlayProblem.SameWifiNameUnreadable ->
                    if (problem.needsLocationOn) Problem.LOCATION_OFF
                    else if (problem.needsLocationPermission) Problem.PERMISSIONS else Problem.SAME_WIFI_NOT_JOINED
                CarPlayProblem.SameWifiDetailsMissing -> Problem.SAME_WIFI_DETAILS
                CarPlayProblem.SameWifiNotConnected, CarPlayProblem.SameWifiMultipleNetworks,
                is CarPlayProblem.SameWifiDifferentNetwork -> Problem.SAME_WIFI_NOT_JOINED
                CarPlayProblem.CarHotspotDetailsMissing -> Problem.CAR_HOTSPOT_DETAILS
                CarPlayProblem.CarHotspotOff -> Problem.CAR_HOTSPOT_OFF
            }
        }
    }
}

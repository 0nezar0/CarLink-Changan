package com.carlink.legacy.ui

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.autokit.AutoKitBoxAudio
import com.carlink.legacy.autokit.AutoKitLink
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.LegacyWirelessPath
import com.carlink.legacy.connection.LinkedPhone
import com.carlink.legacy.connection.PhoneLinkReceiver
import com.carlink.legacy.diagnostics.LinkClock
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.AppLocale
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.DiPlayBootstrap
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.UsbBtPairingUiRouter
import com.shilapi.xcertplay.WheelKeyService
import com.shilapi.xcertplay.WheelZoomSettings
import com.shilapi.xcertplay.adb.LocalAdb
import com.shilapi.xcertplay.bluetooth.CarPlayBluetoothManager
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.mirroring.PhoneKind

/**
 * Main entry point for CarLink Box (Android 4.4.2 / API 19+).
 * Presents CarLink's modern Home (LinkDial + bottom glass dock) and 7-tab Settings
 * (Connection, Display, Sound, Navigation, Car, General, Box Support) using Android Views,
 * and launches CarPlay, Android Auto, AutoKit USB boxes, and AI Box sessions.
 */
class CarLinkLegacyActivity : Activity() {

    private var screen: String = "home"
    private var homeLayout: CarLinkHomeLayout? = null
    private var settingsLayout: CarLinkSettingsLayout? = null
    private var diagnostics: CarLinkDiagnostics? = null
    private var setup: CarLinkSetup? = null
    private var setupStep = SetupStep.WELCOME
    /** The settings page About or Diagnostics was opened from. */
    private var openTab: CarLinkSettingsLayout.Tab? = null
    private lateinit var connector: CarLinkConnector
    private val main = Handler(Looper.getMainLooper())
    /** Android's permission questions are open; a start now would cover them. */
    private var askingPermissions = false
    /** The phone whose Bluetooth opened this screen, until it is started. */
    private var linkedPhone: LinkedPhone? = null
    /** For what is read every second. */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "carlink-home") }
    /** The in-app updater (Lite releases), created when first needed and closed with the activity. */
    private var updaterOrNull: com.carlink.legacy.update.CarLinkLegacyUpdater? = null
    private var aboutLayout: CarLinkAboutLayout? = null
    private var homeState: CarLinkHomeLayout.State? = null
    private var homePath = LegacyWirelessPath.WIFI_DIRECT
    private var homeChanges = 0
    private var readingHome = false
    private var readHomeAgain = false
    private var lookingAtCable = false
    private var renderedNight: Boolean? = null
    private var languageAtCreate = AppLocale.SYSTEM

    /** The driver came here from the running session (its Home or Settings button), so Home stays open. */
    private var openedFromSession = false

    private val tick = object : Runnable {
        override fun run() {
            refreshHomeState()
            diagnostics?.tick()
            setup?.let { if (sessionRunning()) it.onSession(homePhoneName()) else it.refresh() }
            lookAtCable()
            main.postDelayed(this, 1_000L)
        }
    }

    private fun lookAtCable() {
        if (askingPermissions || lookingAtCable || worker.isShutdown || setupHoldsPhones()) return
        lookingAtCable = true
        val scannedAt = android.os.SystemClock.elapsedRealtime()
        worker.execute {
            val phones = CarLinkConnector.phonesOnCable(this)
            main.post {
                lookingAtCable = false
                if (!worker.isShutdown && !isFinishing && !askingPermissions && phones != null) {
                    connector.onCable(phones, scannedAt)
                }
            }
        }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
            if (!setupHoldsPhones()) connector.onUsbAttached(device)
        }
    }

    /** Before the setup's pairing step a phone does not start anything; that step finds it on the cable. */
    private fun setupHoldsPhones() = screen == "setup" && setup?.step != SetupStep.PAIR

    private fun homePhoneName(): String? = if (connector.androidAutoRunning()) LegacySettingsPrefs.androidPhoneName(this)
        else DiPlayPreferences.phoneName(this).takeIf { DiPlayPreferences.phoneAddress(this) != null }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(CarLinkScale.wrap(AppLocale.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLocale.enforce(this)
        languageAtCreate = AppLocale.preference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyAppStatusBarVisibility()
        LegacySettingsPrefs.seedEngine(this)
        if (LegacySettingsPrefs.setupDone(this) == null) LegacySettingsPrefs.setSetupDone(this,
            DiPlayPreferences.knownPhones(this).isNotEmpty() || LegacySettingsPrefs.androidPhones(this).isNotEmpty())
        com.carlink.legacy.connection.PhoneLink.dropUnprovenIphones(this)
        LegacySessionSettings.applyMicrophone(this)
        connector = CarLinkConnector(this, ::useKnownPhone) { if (!isFinishing) { refreshHomeState(); settingsLayout?.refresh() } }
        // The launcher icon, the car's boot and the engine's "bring to front" all come through here.
        if (savedInstanceState == null && !intent.hasExtra("page") && sessionRunning()) {
            connector.openRunningSession()
        }
        screen = savedInstanceState?.getString("screen") ?: requestedScreen(intent)
        setupStep = savedInstanceState?.getString("setup")?.let(SetupStep::valueOf) ?: SetupStep.WELCOME
        if (savedInstanceState == null && screen == "home" && !intent.hasExtra("page") && !sessionRunning() &&
            LegacySettingsPrefs.setupDone(this) == false) screen = "setup"
        openedFromSession = intent.hasExtra("page")
        // Opened from the recent apps, the intent is an old one and its phone may be gone.
        val fresh = savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (fresh) linkedPhone = PhoneLinkReceiver.take(intent)
        WheelKeyService.restoreIfNeeded(this)
        DiPlayBootstrap.restoreUsbBluetooth(this)
        runCatching { UsbBtPairingUiRouter.installOn(CarPlayBluetoothManager.get(this)) }
        ContextCompat.registerReceiver(this, usbReceiver,
            IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED), ContextCompat.RECEIVER_EXPORTED)
        alive = true
        renderScreen()
        savedInstanceState?.getString("tab")?.let { settingsLayout?.openTab(CarLinkSettingsLayout.Tab.valueOf(it)) }
        if (savedInstanceState == null) panelRequest(intent)
        if (fresh) { // plugged in while CarLink was closed
            IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)?.takeIf { !setupHoldsPhones() }?.let(connector::onUsbAttached)
        }
        if (screen != "setup") requestRuntimePermissionsIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val explicit = intent.hasExtra("page")
        openedFromSession = explicit
        if (!explicit && sessionRunning()) {
            connector.openRunningSession()
            return
        }
        linkedPhone = PhoneLinkReceiver.take(intent)
        if (screen == "setup" && !explicit) { // the setup goes on; a phone that arrives belongs to its pairing step
            linkedPhone?.takeIf { setup?.step == SetupStep.PAIR }?.let { useKnownPhone(it.address, it.name.orEmpty(), it.kind) }
            linkedPhone = null
            return
        }
        screen = requestedScreen(intent)
        renderScreen()
        panelRequest(intent)
        val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        if (device != null) connector.onUsbAttached(device)
    }

    /** What the floating panel over the projection asked for. */
    private fun panelRequest(intent: Intent) {
        when (intent.getStringExtra("page")) {
            "phones" -> showPhonePicker()
            "connection" -> settingsLayout?.openTab(CarLinkSettingsLayout.Tab.CONNECTION)
            "reconnect" -> { openedFromSession = false; connector.reconnectAndroidAuto() }
            "wireless-recovery" -> connector.askWifiDirectReset()
            "disconnect" -> { openedFromSession = false; connector.disconnect() }
        }
    }

    private fun requestedScreen(intent: Intent): String =
        if (intent.getStringExtra("page") in listOf("settings", "connection")) "settings" else "home"

    private val wheelKeys by lazy { CarLinkWheelKeys(this) { if (alive) settingsLayout?.refresh() } }

    private fun sessionRunning() = CarPlayBackgroundSession.hasSession() || connector.androidAutoRunning()

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("screen", screen)
        setup?.let { outState.putString("setup", it.step.name) }
        settingsLayout?.takeIf { screen == "settings" }?.let { outState.putString("tab", it.selectedTab.name) }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        alive = false
        worker.shutdown()
        diagnostics?.close()
        setup?.close()
        updaterOrNull?.close()
        wheelKeys.cancel()
        runCatching { unregisterReceiver(usbReceiver) }
        super.onDestroy()
    }

    /** The in-app updater, created on first use (its construction starts an automatic check). */
    private fun updater(): com.carlink.legacy.update.CarLinkLegacyUpdater {
        updaterOrNull?.let { return it }
        val created = com.carlink.legacy.update.CarLinkLegacyUpdater(this)
        created.onReleaseAvailable = {
            main.post {
                if (alive && screen == "about") aboutLayout?.refreshUpdates()
            }
        }
        created.inSession = { sessionRunning() || AutoKitLink.inSession }
        created.canOfferAutomatically = { alive && screen != "setup" && !askingPermissions }
        updaterOrNull = created
        return created
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocale.enforce(this)
        renderScreen()
    }

    /** The runtime permissions the connection needs; none before Android 6, where they are granted at install. */
    private fun missingRuntimePermissions(): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        val wanted = ArrayList<String>().apply {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        return wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    /** Those a connection cannot start without; without the microphone or notifications it still can. */
    private fun missingConnectionPermissions() = missingRuntimePermissions() -
        setOf(Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS")

    private fun askConnectionPermissions() {
        val missing = missingConnectionPermissions()
        if (missing.isEmpty()) return refreshHomeState()
        askingPermissions = true
        requestPermissions(missing.toTypedArray(), PERMISSIONS_FROM_HOME)
    }

    private fun openAppSettings() {
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", packageName, null)))
        }.onFailure { runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) } }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val missing = missingRuntimePermissions()
        if (missing.isNotEmpty()) {
            askingPermissions = true
            requestPermissions(missing.toTypedArray(), 4401)
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT < 33 && AppLocale.preference(this) != languageAtCreate) {
            recreate()
            return
        }
        UsbBtPairingUiRouter.register(this)
        if (renderedNight != palette().dark) renderScreen()
        diagnostics?.refreshChecks()
        setup?.onResume()
        settingsLayout?.refresh() // back from Android's own settings
        updater().checkAutomatically()
        updaterOrNull?.onResume() // continue the install after the unknown-sources page
        LinkClock.watchAndroidAuto(this)
        main.removeCallbacks(tick)
        main.post(tick)
        main.post(::connectPhoneThatIsThere)
    }

    /** Opening Home alone starts nothing; a phone on the cable is found by [CarLinkConnector.onCable]. */
    private fun connectPhoneThatIsThere() {
        if (isFinishing || askingPermissions) return
        val phone = linkedPhone
        linkedPhone = null
        if (phone != null) connector.onPhoneLinked(phone)
        else if (screen == "home" && !openedFromSession) connector.connectLinkedPhone()
    }

    // Also after a dialog or Android's permission questions closed.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) connectPhoneThatIsThere()
    }

    override fun onPause() {
        updaterOrNull?.onPause()
        UsbBtPairingUiRouter.unregister(this)
        main.removeCallbacks(tick)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updaterOrNull?.onRequestPermissionsResult(requestCode)
        if (requestCode == 4401 || requestCode == PERMISSIONS_FROM_HOME) askingPermissions = false
        if (requestCode == CarLinkSetup.PERMISSIONS) setup?.onPermissionResult(permissions)
        // Android no longer shows its question after "don't ask again": only its settings page helps then.
        if (requestCode == PERMISSIONS_FROM_HOME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val refused = missingConnectionPermissions()
            if (permissions.isNotEmpty() && refused.isNotEmpty() && refused.none(::shouldShowRequestPermissionRationale)) openAppSettings()
            refreshHomeState()
        }
        settingsLayout?.refresh()
        diagnostics?.refreshChecks()
        settingsLayout?.refresh() // back from Android's own settings
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!goBack()) super.onBackPressed()
    }

    /** One step back inside CarLink; false on Home, where Back leaves the app. */
    private fun goBack(): Boolean {
        if (screen == "setup") {
            setup?.back()
        } else if (screen == "about" || screen == "diagnostics") {
            screen = "settings"
            renderScreen()
        } else if (screen == "settings") {
            if (settingsLayout?.handleBack() == true) return true
            screen = "home"
            renderScreen()
        } else if (openedFromSession && sessionRunning()) {
            openedFromSession = false
            connector.openRunningSession()
        } else if (openedFromSession && AutoKitLink.inSession) {
            openedFromSession = false
            launchAutoKit()
        } else {
            return false
        }
        return true
    }

    internal val back by lazy { CarLinkBack(this) { @Suppress("DEPRECATION") onBackPressed() } }

    private fun palette(): CarLinkPalette = CarLinkPalette.of(this)

    /** Android 4.4 draws its own blue glow at the end of a scroll; it is shared by the whole app, so tinting it once is enough. */
    private fun tintHoloScrollGlow(color: Int) {
        for (name in listOf("overscroll_glow", "overscroll_edge")) {
            val id = resources.getIdentifier(name, "drawable", "android")
            @Suppress("DEPRECATION")
            if (id != 0) runCatching { resources.getDrawable(id).setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_ATOP) }
        }
    }

    private fun renderScreen() {
        back.handle(screen != "home" || openedFromSession)
        val pal = palette()
        renderedNight = pal.dark
        if (Build.VERSION.SDK_INT < 21) tintHoloScrollGlow(pal.primary)
        if (screen != "settings" && settingsLayout != null) openTab = settingsLayout?.takeIf { it.categoryOpen }?.selectedTab
        diagnostics?.close()
        diagnostics = null
        setup?.let { setupStep = it.step; it.close() }
        setup = null
        val keepTab = settingsLayout?.takeIf { it.categoryOpen }?.selectedTab ?: openTab.takeIf { screen == "settings" }
        openTab = if (screen == "home" || screen == "settings") null else openTab
        if (screen == "setup") {
            homeLayout = null
            settingsLayout = null
            val shown = CarLinkSetup(this, pal, setupStep, object : CarLinkSetup.Host {
                override fun finished() { screen = "home"; renderScreen() }
                override fun editNetwork(sameWifi: Boolean) = connector.editNetwork(sameWifi) { setup?.refresh() }
                override fun onPhone(phone: SetupPhone) = useKnownPhone(phone.address, phone.name, phone.kind)
                override fun openAppSettings() = this@CarLinkLegacyActivity.openAppSettings()
            })
            setup = shown
            showScreen(shown.view)
        } else if (screen == "about") {
            homeLayout = null
            settingsLayout = null
            val about = CarLinkAboutLayout(this, pal, object : CarLinkAboutLayout.Updates {
                override fun onCheckForUpdate() {
                    val u = updater()
                    if (u.availableLabel() != null) u.openAvailable() else u.check(manual = true)
                }
                override fun updateAvailableLabel(): String? = updaterOrNull?.availableLabel()
                override fun updateDescription(): String = updater().aboutDescription()
                override fun onUpdateChannelChanged() { updaterOrNull?.channelChanged() }
            }) {
                screen = "settings"
                renderScreen()
            }
            aboutLayout = about
            showScreen(about)
        } else if (screen == "diagnostics") {
            homeLayout = null
            settingsLayout = null
            val shown = CarLinkDiagnostics(this, connector, ::reportHeader, object : CarLinkDiagnostics.Callbacks {
                override fun onBack() { goBack() }
                override fun onConnectionSettings() {
                    screen = "settings"
                    renderScreen()
                    settingsLayout?.openTab(CarLinkSettingsLayout.Tab.CONNECTION)
                }
                override fun onPermissions(names: Array<String>) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) requestPermissions(names, 4403)
                }
            })
            diagnostics = shown
            showScreen(shown.view)
            shown.refreshChecks()
            shown.tick()
        } else if (screen == "settings") {
            val view = CarLinkSettingsLayout(this, pal, object : CarLinkSettingsLayout.Callbacks {
                override fun onBack() {
                    screen = "home"
                    renderScreen()
                }
                override fun onOpenAbout() {
                    screen = "about"
                    renderScreen()
                }
                override fun onLearnWheelKey(role: WheelZoomSettings.Role) {
                    if (!wheelKeys.learn(role)) enableWheelKeys()
                }
                override fun wheelKeyBeingLearnt() = wheelKeys.learning
                override fun onEnableWheelKeys() = enableWheelKeys()
                override fun onOpenAutoKit() = launchAutoKit()
                override fun onLaunchAiBox() = connector.connectAiBox()
                override fun onOpenDiagnostics() {
                    screen = "diagnostics"
                    renderScreen()
                }
                override fun onPickIphone() = connector.pickIphone()
                override fun onEditNetwork(sameWifi: Boolean) = connector.editNetwork(sameWifi)
                override fun onSetupAgain() { setupStep = SetupStep.WELCOME; screen = "setup"; renderScreen() }
                override fun onChooseLanguage() = showLanguagePicker()
                override fun onScaleChanged() = recreate()
                override fun onBackup() = saveBackup()
                override fun onRestore() = openBackup()
                override fun onAppearanceChanged() { applyAppStatusBarVisibility(); renderScreen() }
                override fun onLocationWanted() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !LegacySessionSettings.locationGranted(this@CarLinkLegacyActivity)) {
                        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 4402)
                    }
                }
            })
            keepTab?.let(view::openTab)
            settingsLayout = view
            homeLayout = null
            showScreen(view)
        } else {
            val view = CarLinkHomeLayout(this, pal, object : CarLinkHomeLayout.Callbacks {
                override fun onPrimaryConnect() {
                    when (homeLayout?.mainAction) {
                        CarLinkHomeLayout.MainAction.PERMISSION -> askConnectionPermissions()
                        CarLinkHomeLayout.MainAction.BLUETOOTH_OFF -> openBluetoothSettings()
                        CarLinkHomeLayout.MainAction.BOX -> connectBox()
                        CarLinkHomeLayout.MainAction.PAIR -> connector.pickPhone()
                        CarLinkHomeLayout.MainAction.SESSION -> if (sessionRunning()) connector.openRunningSession() else if (AutoKitLink.inSession) launchAutoKit()
                        else -> connect(wireless = true)
                    }
                }
                override fun onUsbConnect() {
                    if (!sessionRunning() && AutoKitLink.cancelSession()) refreshHomeState()
                    else if (sessionRunning() || connector.androidAutoWaiting()) connector.disconnect() else connect(wireless = false)
                }
                override fun onStartSelf() = connector.startSelf()
                override fun onOpenSettings() {
                    screen = "settings"
                    renderScreen()
                }
                override fun onSelectPhoneOrMode() = showPhonePicker()
                override fun onOpenNetwork() {
                    connectionTypeSheet(this@CarLinkLegacyActivity, homePath, ::connectionTypeChanged).show()
                }
                override fun onOpenBluetooth() {
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                    } catch (_: Exception) {
                        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                    }
                }
            })
            homeLayout = view
            settingsLayout = null
            showScreen(view)
            refreshHomeState()
        }
    }

    private var shownScreen: String? = null

    /** Another screen fades in over the one before it, as in modern CarLink; the same screen drawn anew does not. */
    private fun showScreen(view: View) {
        val content = findViewById<ViewGroup>(android.R.id.content)
        val old = content.getChildAt(content.childCount - 1)
        old?.animate()?.cancel()
        val fades = shownScreen != null && shownScreen != screen && old != null && old.width > 0 &&
            !LegacySettingsPrefs.liteRendering(this)
        shownScreen = screen
        if (!fades) return setContentView(view)
        // One still fading in stays as the only one below.
        while (content.childCount > 1) content.removeViewAt(0)
        old.alpha = 1f
        view.alpha = 0f
        view.isClickable = true // a tap meanwhile must not reach a button of the screen below
        addContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.animate().alpha(1f).setDuration(SCREEN_FADE_MILLIS).withLayer().withEndAction { content.removeView(old) }
    }

    @Suppress("DEPRECATION")
    private fun applyAppStatusBarVisibility() {
        val hide = LegacySettingsPrefs.hideAppStatusBar(this)
        window.decorView.systemUiVisibility = if (hide) {
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    private fun bluetoothState(): Boolean? = try {
        android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled
    } catch (_: Exception) {
        null
    }

    /**
     * Reads the state away from the main thread and shows it on Home: the USB list, the network interfaces and
     * the installed apps are slow to ask on an old stereo, and this runs every second. Home's very first
     * picture waits for it, so nothing wrong flashes up.
     */
    private fun refreshHomeState() {
        val home = homeLayout ?: return
        if (worker.isShutdown) return
        home.render((homeState ?: initialHomeState()).withRunningBox())
        if (readingHome) { readHomeAgain = true; return }
        readingHome = true
        val changes = homeChanges
        worker.execute {
            val state = runCatching { readHomeState() }
            val path = readPath
            main.post {
                readingHome = false
                if (worker.isShutdown || isFinishing) return@post
                // A read that began before the driver changed the connection type must not put the old one back.
                if (changes == homeChanges) state.onSuccess {
                    homePath = path
                    showHomeState(it)
                }
                if (readHomeAgain) { readHomeAgain = false; refreshHomeState() }
            }
        }
    }

    /** Fast prefs-only state for Home's first frame; USB, network and package queries run on [worker]. */
    private fun initialHomeState(): CarLinkHomeLayout.State {
        val androidAuto = when {
            CarPlayBackgroundSession.hasSession() -> false
            connector.androidAutoRunning() || connector.androidAutoWaiting() -> true
            else -> LegacySettingsPrefs.selectedEngine(this) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO
        }
        val running = sessionRunning()
        val wireless = if (androidAuto) LegacySettingsPrefs.lastAndroidAutoWireless(this) else AirPlayPersistence.loadWirelessEnabled(this)
        val path = LegacySessionSettings.path(this)
        homePath = path
        return CarLinkHomeLayout.State(
            phoneName = if (androidAuto) LegacySettingsPrefs.androidPhoneName(this)
                else if (DiPlayPreferences.phoneAddress(this) == null) null else DiPlayPreferences.phoneName(this),
            engineLabel = if (androidAuto) "Android Auto" else "CarPlay",
            networkLabel = if (running && !wireless) getString(R.string.carlink_home_path_usb) else networkLabel(path),
            networkIcon = if (running && !wireless) R.drawable.carlink_ic_usb else when (path) {
                LegacyWirelessPath.WIFI_DIRECT -> R.drawable.carlink_ic_p2p
                LegacyWirelessPath.CAR_HOTSPOT -> R.drawable.carlink_ic_wifi_tethering
                LegacyWirelessPath.SAME_WIFI -> R.drawable.carlink_ic_wifi
            },
            connected = false,
            connecting = running,
            waitingForPhone = connector.androidAutoWaiting(),
            offersSelf = false,
            boxAttachedName = null,
            engineChosen = androidAuto,
            phoneOnCable = false,
            bluetoothOn = null,
            still = LegacySettingsPrefs.liteRendering(this),
            permissionsNeeded = missingConnectionPermissions().isNotEmpty(),
        )
    }

    private fun showHomeState(state: CarLinkHomeLayout.State) {
        homeState = state
        homeLayout?.render(state.withRunningBox())
    }

    private fun CarLinkHomeLayout.State.withRunningBox() =
        if (sessionRunning()) withAiBoxSession()
        else withBox(this@CarLinkLegacyActivity, AutoKitLink.state, getString(R.string.carlink_box_return, AutoKitLink.NAME))

    /** An AI Box Android Auto session over USB says it runs through the box, as in modern CarLink. */
    private fun CarLinkHomeLayout.State.withAiBoxSession(): CarLinkHomeLayout.State {
        if (!connector.androidAutoRunning() || LegacySettingsPrefs.lastAndroidAutoWireless(this@CarLinkLegacyActivity)) return this
        val since = com.carlink.legacy.diagnostics.LinkClock.connectedSince(true)
        val seconds = since?.let { ((android.os.SystemClock.elapsedRealtime() - it) / 1000).coerceAtLeast(0) } ?: 0
        val h = seconds / 3600
        val elapsed = if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, (seconds % 3600) / 60, seconds % 60)
            else String.format(java.util.Locale.US, "%d:%02d", seconds / 60, seconds % 60)
        // The session itself knows it runs through the box (the log says aiBox=true), which also covers a
        // start where the box's 4ee1 identity was not seen by Home.
        val box = boxAttachedName?.takeIf { it == AI_BOX_NAME }
            ?: AI_BOX_NAME.takeIf { LegacySessionSettings.aiBoxSession && LegacyAiBoxMode.isEnabled(this@CarLinkLegacyActivity) }
        return withAiBox(this@CarLinkLegacyActivity, box, elapsed)
    }

    private var readPath = LegacyWirelessPath.WIFI_DIRECT

    private fun readHomeState(): CarLinkHomeLayout.State {
        val path = LegacySessionSettings.path(this)
        readPath = path
        val autoKitAttached = LegacyAutoKitActivity.findAttachedBox(this) != null
        // The engine switches the box to accessory mode (2d00/2d01) almost at once, so look for it the way
        // modern CarLink does, which remembers the box's 4ee1 identity from just before the switch.
        val aiBoxAttached = com.carlink.legacy.aibox.LegacyAndroidBoxSeen.pluggedForHome(this)
        val androidAuto = when {
            CarPlayBackgroundSession.hasSession() -> false
            connector.androidAutoRunning() || connector.androidAutoWaiting() -> true
            else -> LegacySettingsPrefs.selectedEngine(this) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO
        }
        val carPlayPicture = CarPlayBackgroundSession.active && CarPlayBackgroundSession.snapshot() != null
        val connected = if (androidAuto) connector.androidAutoConnected() else carPlayPicture
        val running = sessionRunning()
        val wireless = if (androidAuto) LegacySettingsPrefs.lastAndroidAutoWireless(this) else AirPlayPersistence.loadWirelessEnabled(this)
        return CarLinkHomeLayout.State(
            phoneName = if (androidAuto) LegacySettingsPrefs.androidPhoneName(this)
                else if (DiPlayPreferences.phoneAddress(this) == null) null else DiPlayPreferences.phoneName(this),
            engineLabel = if (androidAuto) "Android Auto" else "CarPlay",
            networkLabel = if (running && !wireless) getString(R.string.carlink_home_path_usb) else networkLabel(path),
            networkIcon = if (running && !wireless) R.drawable.carlink_ic_usb else when (path) {
                LegacyWirelessPath.WIFI_DIRECT -> R.drawable.carlink_ic_p2p
                LegacyWirelessPath.CAR_HOTSPOT -> R.drawable.carlink_ic_wifi_tethering
                LegacyWirelessPath.SAME_WIFI -> R.drawable.carlink_ic_wifi
            },
            connected = connected,
            connecting = running && !connected,
            waitingForPhone = connector.androidAutoWaiting(),
            offersSelf = !running && !connector.androidAutoWaiting() && CarLinkConnector.offersAndroidAutoOnScreen(this),
            boxAttachedName = if (autoKitAttached) "AutoKit" else if (aiBoxAttached) "AI Box" else null,
            engineChosen = androidAuto,
            phoneOnCable = CarLinkConnector.attachedPhone(this, PhoneKind.IPHONE) != null ||
                CarLinkConnector.attachedAndroidPhone(this) != null,
            bluetoothOn = bluetoothState(),
            still = LegacySettingsPrefs.liteRendering(this),
            permissionsNeeded = missingConnectionPermissions().isNotEmpty(),
        )
    }

    private fun networkLabel(path: LegacyWirelessPath): String = getString(when (path) {
        LegacyWirelessPath.WIFI_DIRECT -> R.string.carlink_home_net_direct
        LegacyWirelessPath.CAR_HOTSPOT -> R.string.carlink_home_net_hotspot
        LegacyWirelessPath.SAME_WIFI -> R.string.carlink_settings_method_same_wifi
    })

    private fun connectionTypeChanged(method: String) {
        homeChanges++
        val path = when (method) {
            LegacySettingsPrefs.METHOD_SAME_WIFI -> LegacyWirelessPath.SAME_WIFI
            LegacySettingsPrefs.METHOD_CAR_HOTSPOT -> LegacyWirelessPath.CAR_HOTSPOT
            LegacySettingsPrefs.METHOD_WIFI_DIRECT -> LegacyWirelessPath.WIFI_DIRECT
            else -> null
        }
        if (path != null) {
            homePath = path
            homeState?.let {
                // A running cable session keeps showing the cable; the choice applies to the next connection.
                if (it.networkIcon != R.drawable.carlink_ic_usb) showHomeState(it.copy(
                    networkLabel = networkLabel(path),
                    networkIcon = when (path) {
                        LegacyWirelessPath.WIFI_DIRECT -> R.drawable.carlink_ic_p2p
                        LegacyWirelessPath.CAR_HOTSPOT -> R.drawable.carlink_ic_wifi_tethering
                        LegacyWirelessPath.SAME_WIFI -> R.drawable.carlink_ic_wifi
                    },
                ))
            }
        } else {
            // Automatic is worked out on the worker; show the driver's choice until that read returns.
            homeState?.let {
                if (it.networkIcon != R.drawable.carlink_ic_usb)
                    showHomeState(it.copy(networkLabel = getString(R.string.carlink_settings_method_auto)))
            }
        }
        refreshHomeState()
    }

    private fun connect(wireless: Boolean) {
        if (wireless) connector.connectPresent { connectAsLastTime(true) } else connectAsLastTime(false)
    }

    internal fun useKnownPhone(address: String, name: String, kind: PhoneKind?) {
        if (kind == null) return askPhoneKind(SavedPhone(name, null, address, false))
        com.carlink.legacy.connection.PhoneLink.remember(this, address, name, kind)
        choosePhone(name, android = kind == PhoneKind.ANDROID, address = address)
    }

    private fun connectAsLastTime(wireless: Boolean) {
        // A cable shows which phone it is; the kind used last only decides a wireless start without a phone here.
        val iphone = if (wireless) null else CarLinkConnector.attachedPhone(this, PhoneKind.IPHONE)
        val android = if (wireless) null else CarLinkConnector.attachedAndroidPhone(this)
        val androidAuto = LegacySettingsPrefs.selectedEngine(this) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO
        when {
            iphone != null -> connector.connectCarPlay(wireless = false)
            android != null || androidAuto -> connector.connectAndroidAuto(wireless, android)
            else -> connector.connectCarPlay(wireless)
        }
    }

    private fun openBluetoothSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    /** As in modern CarLink: with a box plugged in, Home's main button connects it. */
    private fun connectBox() {
        if (LegacyAutoKitActivity.findAttachedBox(this) != null) launchAutoKit() else connector.connectAiBox()
    }

    private fun launchAutoKit() {
        if (!LegacyAutoKitActivity.isEnabled(this)) {
            Toast.makeText(this, R.string.carlink_box_autokit_not_attached, Toast.LENGTH_SHORT).show()
            return
        }
        CarPlayBackgroundSession.stop {}
        startActivity(Intent(this, LegacyAutoKitActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun showPhonePicker() {
        phonesSheet(this, SavedPhones.list(this),
            onPhone = { phone ->
                when (phone.kind) {
                    PhoneKind.ANDROID -> choosePhone(phone.name, android = true, address = phone.address)
                    PhoneKind.IPHONE -> choosePhone(phone.name, android = false, address = phone.address)
                    else -> askPhoneKind(phone)
                }
            },
            onForget = ::confirmForgetPhone,
            onAdd = { connector.pickPhone() },
        ).show()
    }

    /** As in modern CarLink, a phone whose kind is not known is asked about first. */
    private fun askPhoneKind(phone: SavedPhone) {
        CarLinkSheet(this, getString(R.string.carlink_home_kind_title), phone.name)
            .choice(getString(R.string.carlink_home_kind_iphone), icon = R.drawable.carlink_ic_phone_iphone) {
                phone.address?.let { useKnownPhone(it, phone.name, PhoneKind.IPHONE) }
            }
            .choice(getString(R.string.carlink_home_kind_android), icon = R.drawable.carlink_ic_android) {
                phone.address?.let { useKnownPhone(it, phone.name, PhoneKind.ANDROID) }
            }
            .show()
    }

    /** Forgets one phone, after asking: CarLink drops it and asks Android to unpair it, as modern CarLink does. */
    private fun confirmForgetPhone(phone: SavedPhone) {
        CarLinkSheet(this, getString(R.string.carlink_home_forget_title, phone.name), getString(R.string.carlink_home_forget_body))
            .button(getString(R.string.carlink_home_forget_action)) { forgetPhone(phone); true }
            .button(getString(R.string.carlink_home_cancel))
            .show()
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun forgetPhone(phone: SavedPhone) {
        if (phone.kind == PhoneKind.ANDROID || phone.android != null) {
            LegacySettingsPrefs.forgetAndroidPhone(this, phone.android ?: LegacySettingsPrefs.AndroidPhone(phone.address, phone.name))
        }
        if (phone.kind != PhoneKind.ANDROID && phone.address != null) DiPlayPreferences.removeKnownPhone(this, phone.address)
        val device = phone.address?.let { address ->
            runCatching { com.shilapi.xcertplay.compat.BluetoothCompat.getAdapter(this)?.getRemoteDevice(address) }.getOrNull()
        }
        val bonded = device != null && runCatching { device.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED }.getOrDefault(false)
        val unpaired = !bonded || runCatching {
            android.bluetooth.BluetoothDevice::class.java.getMethod("removeBond").invoke(device) as? Boolean == true
        }.getOrDefault(false)
        if (!unpaired) runCatching { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
        refreshHomeState()
    }

    /** As in modern CarLink, a phone in the list connects; another running phone is stopped only after asking. */
    private fun choosePhone(name: String, android: Boolean, address: String?) {
        val start = {
            LegacySettingsPrefs.setSelectedEngine(this,
                if (android) LegacySettingsPrefs.ENGINE_ANDROID_AUTO else LegacySettingsPrefs.ENGINE_CARPLAY)
            if (android) connector.connectAndroidAuto(wireless = true)
            else {
                if (address != null) DiPlayPreferences.selectPrimaryPhone(this, address)
                connector.connectCarPlay(wireless = true)
            }
            refreshHomeState()
        }
        val carPlay = CarPlayBackgroundSession.hasSession()
        val auto = connector.androidAutoRunning()
        val same = if (android) auto else carPlay && address != null &&
            address.equals(DiPlayPreferences.phoneAddress(this), ignoreCase = true)
        when {
            same -> connector.openRunningSession()
            carPlay || auto -> CarLinkSheet(this, getString(R.string.carlink_home_switch_title, name),
                getString(R.string.carlink_home_switch_body, if (carPlay) "CarPlay" else "Android Auto"))
                .button(getString(R.string.carlink_home_switch_action)) { start(); true }
                .button(getString(R.string.carlink_home_cancel))
                .show()
            else -> start()
        }
    }

    /** The key service, turned on by CarLink itself over ADB or by the driver in Android's settings. */
    private fun enableWheelKeys() {
        CarLinkSheet(this, getString(R.string.carlink_wheel_keys), getString(R.string.wheel_keys_service_off))
            .choice(getString(R.string.wheel_keys_enable_adb), icon = R.drawable.carlink_ic_settings) {
                Thread({
                    val access = WheelKeyService.enableOverAdb(this)
                    runOnUiThread {
                        if (!alive) return@runOnUiThread
                        if (access != LocalAdb.Access.READY) {
                            Toast.makeText(this, getString(R.string.wheel_keys_adb_failed, access.name), Toast.LENGTH_LONG).show()
                        }
                        settingsLayout?.refresh()
                    }
                }, "carlink-wheel-keys-enable").start()
            }
            .choice(getString(R.string.wheel_keys_open_settings), icon = R.drawable.carlink_ic_open_in_new) {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { Toast.makeText(this, R.string.wheel_keys_no_settings, Toast.LENGTH_LONG).show() }
            }
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = wheelKeys.onWindowKey(event) || super.dispatchKeyEvent(event)

    private fun showLanguagePicker() {
        val current = AppLocale.preference(this)
        val sheet = CarLinkSheet(this, getString(R.string.carlink_settings_language))
        for (language in AppLocale.ALL) sheet.choice(AppLocale.displayName(this, language), selected = language == current) {
            if (language != current) {
                AppLocale.save(this, language)
                // Android 13 and later restart the screen themselves.
                if (Build.VERSION.SDK_INT < 33) recreate()
            }
        }
        sheet.show()
    }

    /** The settings and devices a shared log begins with; no names, addresses or passwords. */
    private fun reportHeader(): String = buildString {
        appendLine("=== CarLinkBox Lite — Diagnostics ===")
        appendLine("SDK: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
        appendLine("Model: ${Build.MANUFACTURER} ${Build.MODEL}")
        val c = this@CarLinkLegacyActivity
        appendLine("App: ${BuildConfig.CARLINK_LEGACY_VERSION_NAME} (${BuildConfig.CARLINK_LEGACY_VERSION_CODE})")
        appendLine("Wireless: method=${LegacySettingsPrefs.connectionMethod(c)} next=${LegacySessionSettings.path(c)} engine=${AirPlayPersistence.loadWirelessHotspotMode(c)} hotspotDetails=${LegacySessionSettings.hotspotValid(c)} wifiDetails=${LegacySessionSettings.wifiValid(c)}")
        appendLine("Phone: engine=${LegacySettingsPrefs.selectedEngine(c)} iPhoneSaved=${DiPlayPreferences.phoneAddress(c) != null} carPlay=${CarPlayBackgroundSession.hasSession()} androidAuto=${connector.androidAutoRunning()} waiting=${connector.androidAutoWaiting()}")
        appendLine("Picture: ${LegacySettingsPrefs.picture(c)} size=${LegacySettingsPrefs.interfaceSize(c)} dayNight=${LegacySettingsPrefs.dayNight(c)} delay=${LegacySettingsPrefs.audioDelay(c)}")
        appendLine("AutoKit enabled: ${LegacyAutoKitActivity.isEnabled(this@CarLinkLegacyActivity)}")
        appendLine("AutoKit call/mic dB: ${AutoKitBoxAudio.callLevelDb(this@CarLinkLegacyActivity)} / ${AutoKitBoxAudio.micGainDb(this@CarLinkLegacyActivity)}")
        appendLine("AI Box enabled: ${LegacyAiBoxMode.isEnabled(this@CarLinkLegacyActivity)}")
        appendLine("AI Box fps/codec: ${LegacyAiBoxSettings.fps(this@CarLinkLegacyActivity)} / ${LegacyAiBoxSettings.codec(this@CarLinkLegacyActivity)}")
    }

    // ------------------------------------------------------------------ backup

    /** Head units without Android's file picker keep the backup inside CarLink. */
    private fun ownBackup() = java.io.File(filesDir, "carlink-legacy-backup.json")

    private fun saveBackup() {
        val pick = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE, "carlink-box-settings.json")
        if (runCatching { startActivityForResult(pick, SAVE_BACKUP) }.isFailure) writeBackup(null)
    }

    private fun openBackup() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        if (runCatching { startActivityForResult(pick, OPEN_BACKUP) }.isFailure) readBackup(null)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data?.takeIf { resultCode == RESULT_OK } ?: return
        if (requestCode == com.carlink.legacy.car.CarLinkCarPlayIcon.PICK_IMAGE) {
            val app = applicationContext
            worker.execute {
                val saved = com.carlink.legacy.car.CarLinkCarPlayIcon.importImage(app, uri)
                main.post {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this,
                            if (saved) R.string.carlink_carplay_image_saved else R.string.carlink_carplay_image_error,
                            Toast.LENGTH_LONG).show()
                        settingsLayout?.refresh()
                    }
                }
            }
            return
        }
        if (requestCode == SAVE_BACKUP) writeBackup(uri) else if (requestCode == OPEN_BACKUP) readBackup(uri)
    }

    private fun writeBackup(uri: android.net.Uri?) {
        val text = LegacySettingsPrefs.exportBackupJson(this)
        worker.execute {
            val saved = runCatching {
                val out = if (uri == null) ownBackup().outputStream() else checkNotNull(contentResolver.openOutputStream(uri, "wt"))
                out.use { it.write(text.toByteArray()) }
            }.isSuccess
            main.post { Toast.makeText(this, if (saved) R.string.carlink_backup_done else R.string.carlink_backup_failed, Toast.LENGTH_LONG).show() }
        }
    }

    private fun readBackup(uri: android.net.Uri?) {
        worker.execute {
            val changes = runCatching {
                val input = if (uri == null) ownBackup().inputStream() else checkNotNull(contentResolver.openInputStream(uri))
                // A settings file is a few hundred bytes; a wrong pick may be a film.
                val bytes = input.use { stream ->
                    val buffer = ByteArray(MAX_BACKUP_BYTES)
                    var size = 0
                    while (size < buffer.size) { val n = stream.read(buffer, size, buffer.size - size); if (n < 0) break; size += n }
                    buffer.copyOf(size)
                }
                LegacySettingsPrefs.parseBackup(String(bytes, Charsets.UTF_8))
            }.getOrNull()
            main.post { if (!isFinishing) confirmRestore(changes) }
        }
    }

    private fun confirmRestore(changes: List<(Context) -> Unit>?) {
        if (changes == null) {
            CarLinkSheet(this, getString(R.string.carlink_restore_error_title), getString(R.string.carlink_restore_error_body, "?"))
                .button(getString(R.string.carlink_restore_error_ok)) { true }
                .show()
            return
        }
        val count = resources.getQuantityString(R.plurals.carlink_restore_count, changes.size, changes.size)
        CarLinkSheet(this, getString(R.string.carlink_restore_title), getString(R.string.carlink_restore_body, count))
            .button(getString(R.string.carlink_restore_confirm)) {
                changes.forEach { it(this) }
                Toast.makeText(this, R.string.carlink_restore_done, Toast.LENGTH_LONG).show()
                recreate()
                true
            }
            .button(getString(R.string.carlink_home_cancel))
            .show()
    }

    companion object {
        private const val AI_BOX_NAME = "AI Box"
        private const val SCREEN_FADE_MILLIS = 250L
        private const val PERMISSIONS_FROM_HOME = 4404
        private const val SAVE_BACKUP = 4410
        private const val OPEN_BACKUP = 4411
        private const val MAX_BACKUP_BYTES = 64 * 1024

        /** While this screen exists it handles a plugged-in phone itself (see UsbDeviceAutoLaunchReceiver). */
        @Volatile var alive = false
            private set
    }
}

package com.carlink.legacy.ui

import android.app.Activity
import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Build
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.androidauto.LegacyAndroidAutoLaunch
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.main.MainActivity
import com.shilapi.xcertplay.autoreceiver.DiAutoReceiver
import com.shilapi.xcertplay.mirroring.MirrorTransportSelector
import com.shilapi.xcertplay.mirroring.PhoneClassifier
import com.shilapi.xcertplay.mirroring.PhoneTypePreference
import com.shilapi.xcertplay.mirroring.UsbDeviceIdentity
import com.shilapi.xcertplay.mirroring.UsbInterfaceIdentity
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.autokit.AutoKitBoxAudio
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.carlink.legacy.autokit.LegacyBoxLog
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.CarPlayHostActivity
import com.shilapi.xcertplay.DiPlayActivity
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.DiagnosticExportStore
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.resolveAppNightForContext
import com.shilapi.xcertplay.settings.SettingsTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Main entry point for CarLink for older screens (Android 4.4.2 / API 19+).
 * Presents CarLink's modern Home (LinkDial + bottom glass dock) and 7-tab Settings
 * (Connection, Display, Sound, Navigation, Car, General, Box Support) using Android Views,
 * and launches CarPlay, Android Auto, AutoKit USB boxes, and AI Box sessions.
 */
class CarLinkLegacyActivity : Activity() {

    private var screen: String = "home"
    private var selectedEngine: String = "CarPlay"
    private var homeLayout: CarLinkHomeLayout? = null
    private var settingsLayout: CarLinkSettingsLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        selectedEngine = if (DiPlayPreferences.androidModeEnabled(this)) "Android Auto" else "CarPlay"
        renderScreen()
        requestRuntimePermissionsIfNeeded()
    }

    private fun requestRuntimePermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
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
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 4401)
        }
    }

    override fun onResume() {
        super.onResume()
        if (screen == "home") refreshHomeState()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (screen == "about") {
            screen = "settings"
            renderScreen()
        } else if (screen == "settings") {
            if (settingsLayout?.handleBack() == true) return
            screen = "home"
            renderScreen()
        } else {
            super.onBackPressed()
        }
    }

    private fun palette(): CarLinkPalette = CarLinkPalette.of(resolveAppNightForContext(this))

    private fun renderScreen() {
        val pal = palette()
        if (screen == "about") {
            homeLayout = null
            settingsLayout = null
            setContentView(CarLinkAboutLayout(this, pal) {
                screen = "settings"
                renderScreen()
            })
        } else if (screen == "settings") {
            val view = CarLinkSettingsLayout(this, pal, object : CarLinkSettingsLayout.Callbacks {
                override fun onBack() {
                    screen = "home"
                    renderScreen()
                }
                override fun onOpenEngineSettings(section: String) {
                    if (section == "about") {
                        screen = "about"
                        renderScreen()
                    } else {
                        startActivity(Intent(this@CarLinkLegacyActivity, DiPlayActivity::class.java).apply {
                            putExtra("page", "settings")
                        })
                    }
                }
                override fun onOpenAutoKit() = launchAutoKit()
                override fun onLaunchAiBox() = launchAiBox()
                override fun onExportDiagnostics() = exportDiagnostics()
                override fun onCycleAndroidMode(enabled: Boolean) {
                    DiPlayPreferences.saveAndroidModeEnabled(this@CarLinkLegacyActivity, enabled)
                    selectedEngine = if (enabled) "Android Auto" else "CarPlay"
                }
                override fun isAndroidModeEnabled(): Boolean =
                    DiPlayPreferences.androidModeEnabled(this@CarLinkLegacyActivity)
            })
            settingsLayout = view
            homeLayout = null
            setContentView(view)
        } else {
            val view = CarLinkHomeLayout(this, pal, object : CarLinkHomeLayout.Callbacks {
                override fun onPrimaryConnect() = connectPrimary(wireless = true)
                override fun onUsbConnect() = connectPrimary(wireless = false)
                override fun onOpenSettings() {
                    screen = "settings"
                    renderScreen()
                }
                override fun onSelectPhoneOrMode() = showEnginePicker()
                override fun onOpenNetwork() {
                    screen = "settings"
                    renderScreen()
                    settingsLayout?.selectTab(CarLinkSettingsLayout.Tab.CONNECTION)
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
            setContentView(view)
            refreshHomeState()
        }
    }

    private fun bluetoothState(): Boolean? = try {
        android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled
    } catch (_: Exception) {
        null
    }

    private fun refreshHomeState() {
        val connected = CarPlayBackgroundSession.hasSession()
        val autoKitAttached = LegacyAutoKitActivity.findAttachedBox(this) != null
        val aiBoxAttached = LegacyAiBoxMode.findCandidate(this) != null
        val boxName = when {
            autoKitAttached -> "AutoKit"
            aiBoxAttached -> "AI Box"
            else -> null
        }
        homeLayout?.render(CarLinkHomeLayout.State(
            phoneName = null,
            engineLabel = selectedEngine,
            networkLabel = "Wi-Fi Direct",
            connected = connected,
            connecting = false,
            boxAttachedName = boxName,
            bluetoothOn = bluetoothState(),
        ))
    }

    private fun connectPrimary(wireless: Boolean) {
        if (CarPlayBackgroundSession.hasSession()) {
            CarPlayBackgroundSession.stop { runOnUiThread { refreshHomeState() } }
            return
        }
        when (selectedEngine) {
            "Android Auto" -> launchAndroidAuto(wireless = wireless)
            "AutoKit" -> launchAutoKit()
            "AI Box" -> launchAiBox()
            else -> {
                startActivity(Intent(this, CarPlayHostActivity::class.java).apply {
                    putExtra("wireless", wireless)
                })
            }
        }
    }


    private fun launchAndroidAuto(wireless: Boolean) {
        val device = if (wireless) null else findAttachedAndroidUsbDevice()
        when (LegacyAndroidAutoLaunch.route(wireless, device != null)) {
            LegacyAndroidAutoLaunch.Route.USB_DEVICE -> startDiAuto(usbDevice = device, aiBoxSession = false)
            LegacyAndroidAutoLaunch.Route.WIRELESS -> startDiAuto(usbDevice = null, aiBoxSession = false)
        }
    }

    /**
     * Starts the merged DiAuto Android Auto receiver, the engine DiPlay and the modern CarLink use.
     *
     * DiPlayApplication reads the Android-mode switch once, before the receiver's Application
     * initialisation. Turning it on here also lifts that in-process gate, so a switch that was off
     * at launch does not leave the receiver's auto-start receivers dormant for this process.
     */
    private fun startDiAuto(usbDevice: UsbDevice?, aiBoxSession: Boolean) {
        DiPlayPreferences.saveAndroidModeEnabled(this, true)
        App.androidModeEnabled = true
        selectedEngine = "Android Auto"
        CarPlayBackgroundSession.stop {}
        val started = DiAutoReceiver.start(this, usbDevice)
        LegacyBoxLog.add("AndroidAuto", "DiAuto start requested usb=${usbDevice != null} aiBox=$aiBoxSession accepted=$started")
        startActivity(Intent(this, MainActivity::class.java))
    }

    private fun usbIdentity(device: UsbDevice): UsbDeviceIdentity = UsbDeviceIdentity(
        vendorId = device.vendorId,
        productId = device.productId,
        interfaces = (0 until device.interfaceCount).map { index ->
            val usbInterface = device.getInterface(index)
            UsbInterfaceIdentity(
                interfaceClass = usbInterface.interfaceClass,
                subclass = usbInterface.interfaceSubclass,
                protocol = usbInterface.interfaceProtocol,
            )
        },
    )

    private fun findAttachedAndroidUsbDevice(): UsbDevice? {
        val usb = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
        LegacyAiBoxMode.findCandidate(this)?.let { return it }
        return usb.deviceList.values.firstOrNull { device ->
            val kind = PhoneClassifier.classify(usbIdentity(device))
            MirrorTransportSelector.decide(kind, PhoneTypePreference.AUTO, androidReceiverAvailable = true) ==
                com.shilapi.xcertplay.mirroring.MirrorDecision.START_ANDROID_AUTO
        }
    }

    private fun launchAutoKit() {
        if (!LegacyAutoKitActivity.isEnabled(this)) {
            Toast.makeText(this, R.string.carlink_box_autokit_not_attached, Toast.LENGTH_SHORT).show()
            return
        }
        CarPlayBackgroundSession.stop {}
        startActivity(Intent(this, LegacyAutoKitActivity::class.java))
    }

    private fun launchAiBox() {
        if (!LegacyAiBoxMode.isEnabled(this)) {
            Toast.makeText(this, R.string.carlink_box_aibox_enable_detail, Toast.LENGTH_SHORT).show()
            return
        }
        LegacyBoxLog.add("AiBox", "launching AI Box Android Auto session (fps=${LegacyAiBoxSettings.fps(this)}, codec=${LegacyAiBoxSettings.codec(this)})")
        val box = LegacyAiBoxMode.findCandidate(this)
        startDiAuto(usbDevice = box, aiBoxSession = true)
    }

    private fun showEnginePicker() {
        val options = arrayOf("CarPlay", "Android Auto", "AutoKit", "AI Box")
        val theme = SettingsTheme.resolveForApp(this)
        theme.alertDialogBuilder(this)
            .setTitle(getString(R.string.carlink_home_chip_phone))
            .setItems(options) { _, which ->
                selectedEngine = options[which]
                refreshHomeState()
            }
            .show()
    }

    private fun showBoxesDialog() {
        val items = arrayOf(
            getString(R.string.carlink_autokit_button),
            getString(R.string.carlink_aibox_button),
            getString(R.string.carlink_settings_cat_boxes),
        )
        val theme = SettingsTheme.resolveForApp(this)
        theme.alertDialogBuilder(this)
            .setTitle(getString(R.string.carlink_box_section_title))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> launchAutoKit()
                    1 -> launchAiBox()
                    2 -> {
                        screen = "settings"
                        renderScreen()
                        settingsLayout?.selectTab(CarLinkSettingsLayout.Tab.AI_BOX)
                    }
                }
            }
            .show()
    }

    private fun exportDiagnostics() {
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val fileName = "carlink-legacy-diag-$ts.txt"
        val report = buildString {
            appendLine("=== CarLink for older screens — Diagnostics ===")
            appendLine("SDK: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
            appendLine("Model: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("AutoKit enabled: ${LegacyAutoKitActivity.isEnabled(this@CarLinkLegacyActivity)}")
            appendLine("AutoKit call/mic dB: ${AutoKitBoxAudio.callLevelDb(this@CarLinkLegacyActivity)} / ${AutoKitBoxAudio.micGainDb(this@CarLinkLegacyActivity)}")
            appendLine("AI Box enabled: ${LegacyAiBoxMode.isEnabled(this@CarLinkLegacyActivity)}")
            appendLine("AI Box fps/codec/guard: ${LegacyAiBoxSettings.fps(this@CarLinkLegacyActivity)} / ${LegacyAiBoxSettings.codec(this@CarLinkLegacyActivity)} / ${LegacyAiBoxSettings.videoGuard(this@CarLinkLegacyActivity)}")
            appendLine()
            appendLine("=== Box Event Log ===")
            val entries = LegacyBoxLog.snapshot()
            if (entries.isEmpty()) appendLine("(no box events recorded)")
            else entries.forEach { appendLine(it) }
        }
        val saved = runCatching {
            DiagnosticExportStore.saveWithoutPicker(this, fileName, report)
        }.getOrNull()
        val msg = if (saved != null) {
            getString(R.string.carlink_diagnostics_exported, (saved.savedPath ?: saved.uri.toString()))
        } else {
            fileName
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}

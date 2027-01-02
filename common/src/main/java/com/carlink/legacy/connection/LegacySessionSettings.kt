package com.carlink.legacy.connection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.decoder.MicRecorder
import com.andrerinas.openheadunit.utils.AutomaticDensity
import com.andrerinas.openheadunit.utils.Settings
import com.andrerinas.openheadunit.view.ProjectionRendererPolicy
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.carlink.legacy.diagnostics.AdvancedDiagnostics
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.media.CarLinkMicrophone
import com.shilapi.xcertplay.network.CarHotspotStatus
import com.shilapi.xcertplay.orchestration.ManualHotspotValidation
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import java.net.NetworkInterface

/** How the phone reaches this screen over Wi-Fi. */
enum class LegacyWirelessPath { WIFI_DIRECT, CAR_HOTSPOT, SAME_WIFI }

/**
 * What CarLink decides for one connection and writes into the engine before it starts: the wireless
 * way, the sound buffer, the car's location and the microphone level, and for Android Auto the
 * receiver's own settings. The small-screen counterpart of modern CarLink's `CarPlaySettingsPolicy`,
 * `AaSessionSettings` and `WirelessPolicy`.
 */
object LegacySessionSettings {

    data class WirelessInputs(
        val method: String,
        val hotspotReady: Boolean,
        val onSavedWifi: Boolean,
        val wifiDirect: Boolean,
    )

    /** Automatic's order is modern CarLink's: Same Wi-Fi, the car's hotspot, then Wi-Fi Direct. */
    fun choosePath(inputs: WirelessInputs): LegacyWirelessPath = when (inputs.method) {
        LegacySettingsPrefs.METHOD_SAME_WIFI -> LegacyWirelessPath.SAME_WIFI
        LegacySettingsPrefs.METHOD_CAR_HOTSPOT -> LegacyWirelessPath.CAR_HOTSPOT
        LegacySettingsPrefs.METHOD_WIFI_DIRECT -> LegacyWirelessPath.WIFI_DIRECT
        else -> when {
            inputs.onSavedWifi -> LegacyWirelessPath.SAME_WIFI
            inputs.hotspotReady -> LegacyWirelessPath.CAR_HOTSPOT
            inputs.wifiDirect -> LegacyWirelessPath.WIFI_DIRECT
            else -> LegacyWirelessPath.CAR_HOTSPOT
        }
    }

    fun path(c: Context): LegacyWirelessPath = choosePath(WirelessInputs(
        method = LegacySettingsPrefs.connectionMethod(c),
        hotspotReady = hotspotValid(c) && AirPlayPersistence.loadManualHotspotPassphrase(c).isNotEmpty() &&
            runCatching { CarHotspotStatus.isEnabled(c) }.getOrNull() != false,
        onSavedWifi = wifiValid(c) && joinedWifi(c)?.ssid == AirPlayPersistence.loadExistingWifiSsid(c),
        wifiDirect = c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT),
    ))

    /** The way of the session now starting or running, for screens that draw it again and again. */
    fun startedPath(c: Context): LegacyWirelessPath = startedPath ?: path(c).also { startedPath = it }
    @Volatile private var startedPath: LegacyWirelessPath? = null

    fun hotspotValid(c: Context): Boolean = ManualHotspotValidation.error(
        AirPlayPersistence.loadManualHotspotSsid(c), AirPlayPersistence.loadManualHotspotPassphrase(c)) == null

    fun wifiValid(c: Context): Boolean = ManualHotspotValidation.error(
        AirPlayPersistence.loadExistingWifiSsid(c), AirPlayPersistence.loadExistingWifiPassphrase(c)) == null

    data class JoinedWifi(val ssid: String, val bssid: String?, val interfaceName: String?)

    /** The network this screen is on, or null when it is on none or Android does not tell. */
    @Suppress("DEPRECATION")
    fun joinedWifi(c: Context): JoinedWifi? = runCatching {
        val wifi = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val info = wifi.connectionInfo ?: return null
        val ssid = info.ssid?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" && it != "0x" } ?: return null
        val ip = info.ipAddress
        if (ip == 0) return null
        val bytes = byteArrayOf(ip.toByte(), (ip shr 8).toByte(), (ip shr 16).toByte(), (ip shr 24).toByte())
        val name = NetworkInterface.getNetworkInterfaces().toList()
            .firstOrNull { network -> network.inetAddresses.toList().any { it.address.contentEquals(bytes) } }?.name
        JoinedWifi(ssid, info.bssid?.takeIf { it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00" }, name)
    }.getOrNull()

    /** CarPlay's music buffer: a cable has no radio gaps, so Low can go shorter there (modern CarLink's values). */
    fun mediaBufferMillis(delay: String, wireless: Boolean): Int = when (delay) {
        LegacySettingsPrefs.DELAY_LOW -> if (wireless) 300 else 100
        LegacySettingsPrefs.DELAY_HIGH -> if (wireless) 1000 else 500
        else -> 300
    }

    /** Before every CarPlay start, and at app start for a session the car itself brings up. */
    fun applyCarPlay(c: Context, wireless: Boolean, path: LegacyWirelessPath?) {
        startedPath = path
        aiBoxSession = false
        // A root hotspot chosen on the engine's old page stays with Automatic; any other method replaces it.
        val rootHotspot = LegacySettingsPrefs.connectionMethod(c) == LegacySettingsPrefs.METHOD_AUTOMATIC &&
            AirPlayPersistence.loadWirelessHotspotMode(c) == WirelessHotspotMode.HOSTAPD
        if (path != null && !rootHotspot) {
            AirPlayPersistence.saveWirelessHotspotMode(c, when (path) {
                LegacyWirelessPath.WIFI_DIRECT -> WirelessHotspotMode.WIFI_P2P
                LegacyWirelessPath.CAR_HOTSPOT -> WirelessHotspotMode.MANUAL
                LegacyWirelessPath.SAME_WIFI -> WirelessHotspotMode.EXISTING_WIFI
            })
        }
        com.shilapi.xcertplay.network.ExistingWifiManager.preferWired =
            path == LegacyWirelessPath.SAME_WIFI && LegacySettingsPrefs.sameWifiWired(c)
        AirPlayPersistence.saveWirelessEnabled(c, wireless)
        AirPlayPersistence.saveMediaBufferMillis(c, mediaBufferMillis(LegacySettingsPrefs.audioDelay(c), wireless))
        AirPlayPersistence.saveLocationReportingEnabled(c, LegacySettingsPrefs.sendCarLocation(c) && locationGranted(c))
        applyMicrophone(c)
    }

    /** The Android Auto session last started runs through an AI Box, which has its own levels and floating button. */
    @Volatile var aiBoxSession = false
        private set

    /** Both engines read the level live, so a change also reaches a running session. */
    fun applyMicrophone(c: Context) {
        val own = LegacySettingsPrefs.aiBoxAaMicDb(c).takeIf { aiBoxSession && it != LegacySettingsPrefs.AI_BOX_AS_DIRECT }
        val gain = AudioLevels.pcmGain(own ?: LegacySettingsPrefs.micGainDb(c))
        CarLinkMicrophone.pcm = gain
        MicRecorder.microphonePcm = gain
    }

    /**
     * The Android Auto receiver's settings for one session. Every value is written each time, so no
     * session inherits another's wireless way or an AI Box's picture. [aiBox] uses the box's own frame
     * rate, codec, size, resolution and levels.
     */
    fun applyAndroidAuto(c: Context, wireless: Boolean, path: LegacyWirelessPath, aiBox: Boolean) {
        startedPath = path
        aiBoxSession = aiBox
        val s = Settings(c.applicationContext)
        s.wifiConnectionMode = 3 // native wireless Android Auto, no companion app
        s.carlinkHeadUnitServerProbe = wireless // and through the phone's head unit server, when it is on
        // CarLink owns every entry point; the receiver never starts by itself.
        s.autoStartOnBoot = false
        s.autoStartOnScreenOn = false
        s.autoStartOnUsb = false
        s.autoStartOnWifi = false
        s.autoStartSelfMode = false
        s.autoConnectLastSession = false
        s.killOnDisconnect = false
        s.vehicleDisplayName = "CarLinkBox Lite"
        val aiBoxCustomSize = aiBox && LegacySettingsPrefs.aiBoxAaSize(c) == LegacySettingsPrefs.AI_BOX_SIZE_CUSTOM
        AutomaticDensity.overridePercent = if (aiBoxCustomSize) LegacySettingsPrefs.aiBoxAaCustomPercent(c) else 0
        AutomaticDensity.sizeFactor = (if (aiBoxCustomSize) AutomaticDensity.overridePercent else LegacySettingsPrefs.androidAutoPercent(c)) / 135f

        val picture = LegacySettingsPrefs.picture(c)
        s.resolutionId = when (picture) {
            LegacySettingsPrefs.PICTURE_BEST -> 3
            LegacySettingsPrefs.PICTURE_BALANCED -> 2
            LegacySettingsPrefs.PICTURE_LIGHT -> 1
            else -> 0
        }
        if (aiBox && LegacySettingsPrefs.aiBoxAaResolution(c) in 1..3) s.resolutionId = LegacySettingsPrefs.aiBoxAaResolution(c)
        s.dpiPixelDensity = if (aiBox && !aiBoxCustomSize) LegacySettingsPrefs.aiBoxAaSize(c).coerceAtLeast(0) else 0
        s.viewMode = if (LiteMode.inEffect(c)) Settings.ViewMode.SURFACE
            else Settings.ViewMode.fromInt(ProjectionRendererPolicy.resolve(null, Build.MODEL)) ?: Settings.ViewMode.TEXTURE
        s.fpsLimit = when {
            aiBox -> LegacyAiBoxSettings.fps(c)
            // Android 4.4 screens: 30 unless the driver asks for more, as CarPlay does here.
            picture == LegacySettingsPrefs.PICTURE_BEST -> 60
            else -> 30
        }
        s.videoCodec = when (if (aiBox) LegacyAiBoxSettings.codec(c) else LegacyAiBoxSettings.CODEC_AUTO) {
            LegacyAiBoxSettings.CODEC_H264 -> "H.264"
            LegacyAiBoxSettings.CODEC_HEVC -> "H.265"
            else -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) "H.264" else "Auto"
        }

        s.nightMode = when (LegacySettingsPrefs.dayNight(c)) {
            LegacySettingsPrefs.DAY_NIGHT_DAY -> Settings.NightMode.DAY
            LegacySettingsPrefs.DAY_NIGHT_NIGHT -> Settings.NightMode.NIGHT
            LegacySettingsPrefs.DAY_NIGHT_SCHEDULE -> Settings.NightMode.MANUAL_TIME
            else -> Settings.NightMode.AUTO
        }
        s.nightModeManualStart = LegacySettingsPrefs.nightStartMinute(c)
        s.nightModeManualEnd = LegacySettingsPrefs.nightEndMinute(c)
        s.rightHandDrive = LegacySettingsPrefs.rightHandDrive(c)
        s.useGpsForNavigation = LegacySettingsPrefs.sendCarLocation(c) && locationGranted(c)
        s.musicViaBluetooth = LegacySettingsPrefs.soundThroughCarBluetooth(c)
        fun level(own: Int, direct: Int) = AudioLevels.aaOffsetPercent(
            if (aiBox && own != LegacySettingsPrefs.AI_BOX_AS_DIRECT) own else direct)
        val directions = level(LegacySettingsPrefs.aiBoxAaNavDb(c), LegacySettingsPrefs.navigationLevelDb(c))
        s.mediaVolumeOffset = level(LegacySettingsPrefs.aiBoxAaMediaDb(c), LegacySettingsPrefs.mediaLevelDb(c))
        // Android Auto's speech stream carries the spoken directions as well as the assistant.
        s.assistantVolumeOffset = directions
        s.navigationVolumeOffset = directions
        // Back mapped to itself goes to the phone; without it the receiver opens its own exit menu.
        s.keyCodes = s.keyCodes.apply {
            remove(KeyEvent.KEYCODE_BACK)
            if (LegacySettingsPrefs.androidAutoBack(c) && !containsValue(KeyEvent.KEYCODE_BACK)) {
                put(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BACK)
            }
        }

        // A cable session gets the Wi-Fi Direct route: the receiver may arm wireless in the background
        // and must not do so with an earlier session's network.
        val route = if (wireless) path else LegacyWirelessPath.WIFI_DIRECT
        val joined = if (route == LegacyWirelessPath.SAME_WIFI) joinedWifi(c) else null
        s.nativeApTransport = if (route == LegacyWirelessPath.WIFI_DIRECT) 0 else 1
        s.hotspotInterface = joined?.interfaceName.orEmpty()
        s.staticBSSID = joined?.bssid ?: "0"
        s.hotspotSsid = when (route) {
            LegacyWirelessPath.WIFI_DIRECT -> ""
            LegacyWirelessPath.CAR_HOTSPOT -> AirPlayPersistence.loadManualHotspotSsid(c)
            LegacyWirelessPath.SAME_WIFI -> AirPlayPersistence.loadExistingWifiSsid(c)
        }
        s.hotspotPassword = when (route) {
            LegacyWirelessPath.WIFI_DIRECT -> ""
            LegacyWirelessPath.CAR_HOTSPOT -> AirPlayPersistence.loadManualHotspotPassphrase(c)
            LegacyWirelessPath.SAME_WIFI -> AirPlayPersistence.loadExistingWifiPassphrase(c)
        }
        s.autoEnableHotspot = false
        if (aiBox) {
            LegacySettingsPrefs.saveDirectAaMicBackupIfNeeded(c, s)
            val ownSource = LegacySettingsPrefs.aiBoxAaMicSource(c)
            if (ownSource != LegacySettingsPrefs.AI_BOX_AS_DIRECT) s.micInputSource = ownSource
            s.micEchoCanceler = LegacySettingsPrefs.aiBoxAaMicAec(c)
            s.micNoiseSuppressor = LegacySettingsPrefs.aiBoxAaMicNs(c)
            s.micAutoGainControl = LegacySettingsPrefs.aiBoxAaMicAgc(c)
        } else {
            LegacySettingsPrefs.restoreDirectAaMicIfNeeded(c, s)
        }
        AdvancedDiagnostics.applyAndroidAuto(c, s)
        applyMicrophone(c)
    }

    fun locationGranted(c: Context): Boolean = ContextCompat.checkSelfPermission(
        c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
}

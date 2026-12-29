package com.carlink.legacy.diagnostics

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.carlink.legacy.ui.ltrValue
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.orchestration.MfiTarget
import java.io.File
import java.util.Locale

/** How a check came out, in the order the list shows them. */
enum class CheckStatus { FAIL, WARN, INFO, PASS }

/** The one thing a check offers to put it right. */
sealed class CheckFix {
    class Screen(val intent: Intent) : CheckFix()
    class Permissions(val names: List<String>) : CheckFix()
    /** Automatic connection is a CarLink setting, not a system one. */
    object ConnectionSettings : CheckFix()
}

class CheckResult(val status: CheckStatus, val title: String, val detail: String? = null, val fix: CheckFix? = null)

/**
 * The readiness checks of modern CarLink's Diagnostics (`Checks`) for Android 4.4 and later. Each reads
 * the real state of the device; a check this device cannot answer is left out. Call off the main thread.
 */
object LegacyChecks {
    fun problems(results: List<CheckResult>): Int = results.count { it.status == CheckStatus.FAIL || it.status == CheckStatus.WARN }

    /** [c] gives the texts, so it must be in CarLink's language. */
    fun evaluate(c: Context): List<CheckResult> {
        val checks = listOf<(Context) -> CheckResult?>(::carPlayFiles, ::bluetooth, ::stereoBluetooth, ::bluetoothPermission, ::pairedPhones, ::autoConnect,
            ::location, ::nearbyWifi, ::microphone, ::notifications, ::overlay, ::battery, ::usbHost, ::wifiDirect, ::h264, ::hevc,
            ::otherApps, ::clock, ::storage, ::otherVpn, ::unisocUsb, ::phoneHotspot)
        // A vendor's own service can throw where Android's does not; the other checks still count.
        return checks.mapNotNull { check -> runCatching { check(c) }.getOrNull() }.sortedBy { it.status }
    }

    private fun result(ok: Boolean, bad: CheckStatus, good: String, wrong: String, goodDetail: String? = null, wrongDetail: String? = null,
                       fix: CheckFix? = null) =
        if (ok) CheckResult(CheckStatus.PASS, good, goodDetail) else CheckResult(bad, wrong, wrongDetail, fix)

    private fun carPlayFiles(c: Context): CheckResult {
        val target = AirPlayPersistence.loadMfiTarget(c)
        if (target != MfiTarget.LOCAL) return CheckResult(CheckStatus.INFO, c.getString(R.string.carlink_diag_auth_external),
            c.getString(R.string.carlink_diag_auth_external_body, c.getString(when (target) {
                MfiTarget.I2C -> R.string.carlink_diag_auth_target_i2c
                MfiTarget.REMOTE -> R.string.carlink_diag_auth_target_remote
                else -> R.string.carlink_diag_auth_target_ch341
            })))
        val names = listOf("identity.pk8", "certificate.p7b")
        val bundled = c.assets.list("offline-mfi").orEmpty().toList().containsAll(names)
        val roots = listOfNotNull(runCatching { c.noBackupFilesDir }.getOrNull(), c.filesDir)
        val installed = roots.any { root -> names.all { File(root, "offline-mfi/$it").length() > 0 } }
        return result(bundled || installed, CheckStatus.FAIL, c.getString(R.string.carlink_diag_auth_ok), c.getString(R.string.carlink_diag_auth_missing),
            c.getString(if (bundled) R.string.carlink_diag_auth_bundled else R.string.carlink_diag_auth_installed),
            c.getString(R.string.carlink_diag_auth_missing_note))
    }

    private fun bluetooth(c: Context): CheckResult {
        val adapter = BluetoothAdapter.getDefaultAdapter()
            ?: return CheckResult(CheckStatus.INFO, c.getString(R.string.carlink_diag_bt_absent), c.getString(R.string.carlink_diag_bt_absent_body))
        return result(adapter.isEnabled, CheckStatus.FAIL, c.getString(R.string.carlink_diag_bt_on), c.getString(R.string.carlink_diag_bt_off),
            null, c.getString(R.string.carlink_diag_bt_off_body), CheckFix.Screen(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
    }

    private fun stereoBluetooth(c: Context): CheckResult {
        val stereo = StereoBluetooth.probe(c)
        val found = stereo.signals.joinToString(c.getString(R.string.carlink_diag_stereo_signal_separator)) { c.getString(it.text) }
        return when (stereo.kind) {
            StereoBluetooth.Kind.BUILT_IN -> CheckResult(CheckStatus.PASS, c.getString(R.string.carlink_diag_stereo_bt_ok), c.getString(R.string.carlink_diag_stereo_bt_ok_body))
            StereoBluetooth.Kind.MAYBE_MODULE -> CheckResult(CheckStatus.WARN, c.getString(R.string.carlink_diag_stereo_bt_maybe),
                c.getString(R.string.carlink_diag_stereo_bt_maybe_body, found))
            StereoBluetooth.Kind.MODULE -> CheckResult(CheckStatus.WARN, c.getString(R.string.carlink_diag_stereo_bt_external),
                c.getString(R.string.carlink_diag_stereo_bt_external_body, found))
        }
    }

    private fun bluetoothPermission(c: Context) = if (Build.VERSION.SDK_INT < 31) null else permission(c, CheckStatus.FAIL,
        R.string.carlink_diag_bt_perm_ok, R.string.carlink_diag_bt_perm_missing, R.string.carlink_diag_bt_perm_body,
        Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

    @SuppressLint("MissingPermission")
    private fun pairedPhones(c: Context): CheckResult? {
        val adapter = BluetoothAdapter.getDefaultAdapter()?.takeIf { it.isEnabled } ?: return null
        if (Build.VERSION.SDK_INT >= 31 && !granted(c, Manifest.permission.BLUETOOTH_CONNECT)) return null
        // A head unit's own firmware sometimes leaves out what kind of device was paired.
        val count = adapter.bondedDevices.orEmpty().count {
            val kind = it.bluetoothClass?.majorDeviceClass
            kind == null || kind == BluetoothClass.Device.Major.PHONE || kind == BluetoothClass.Device.Major.UNCATEGORIZED
        }
        return result(count > 0, CheckStatus.WARN, c.resources.getQuantityString(R.plurals.carlink_diag_phones_count, count, count),
            c.getString(R.string.carlink_diag_phones_none), null, c.getString(R.string.carlink_diag_phones_none_body),
            CheckFix.Screen(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
    }

    private fun autoConnect(c: Context) = result(LegacySettingsPrefs.autoConnectUsb(c) || LegacySettingsPrefs.autoConnectBluetooth(c), CheckStatus.INFO,
        c.getString(R.string.carlink_diag_auto_on), c.getString(R.string.carlink_diag_auto_off), null,
        c.getString(R.string.carlink_diag_auto_off_body), CheckFix.ConnectionSettings)

    private fun location(c: Context) = permission(c, CheckStatus.WARN, R.string.carlink_diag_location_ok, R.string.carlink_diag_location_missing,
        R.string.carlink_diag_location_body, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun nearbyWifi(c: Context) = if (Build.VERSION.SDK_INT < 33) null else permission(c, CheckStatus.WARN, R.string.carlink_diag_nearby_ok,
        R.string.carlink_diag_nearby_missing, R.string.carlink_diag_nearby_body, Manifest.permission.NEARBY_WIFI_DEVICES)

    private fun microphone(c: Context) = permission(c, CheckStatus.WARN, R.string.carlink_diag_mic_ok, R.string.carlink_diag_mic_missing,
        R.string.carlink_diag_mic_body, Manifest.permission.RECORD_AUDIO)

    private fun notifications(c: Context) = if (Build.VERSION.SDK_INT < 33) null else permission(c, CheckStatus.WARN, R.string.carlink_diag_notif_ok,
        R.string.carlink_diag_notif_missing, R.string.carlink_diag_notif_body, Manifest.permission.POST_NOTIFICATIONS)

    private fun overlay(c: Context) = if (Build.VERSION.SDK_INT < 23) null else result(Settings.canDrawOverlays(c), CheckStatus.WARN,
        c.getString(R.string.carlink_diag_overlay_ok), c.getString(R.string.carlink_diag_overlay_missing), null, c.getString(R.string.carlink_diag_overlay_body),
        CheckFix.Screen(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))))

    private fun battery(c: Context): CheckResult? {
        if (Build.VERSION.SDK_INT < 23) return null
        val restricted = Build.VERSION.SDK_INT >= 28 && (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isBackgroundRestricted
        val free = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
        return result(!restricted && free, CheckStatus.WARN, c.getString(R.string.carlink_diag_battery_ok), c.getString(R.string.carlink_diag_battery_on),
            null, c.getString(R.string.carlink_diag_battery_body), CheckFix.Screen(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
    }

    private fun usbHost(c: Context) = result(c.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST), CheckStatus.WARN,
        c.getString(R.string.carlink_diag_usb_ok), c.getString(R.string.carlink_diag_usb_missing),
        c.getString(R.string.carlink_diag_usb_ok_body), c.getString(R.string.carlink_diag_usb_missing_body))

    private fun wifiDirect(c: Context) = result(c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT), CheckStatus.INFO,
        c.getString(R.string.carlink_diag_p2p_ok), c.getString(R.string.carlink_diag_p2p_missing), null, c.getString(R.string.carlink_diag_p2p_missing_body))

    private fun h264(c: Context) = decoder("video/avc").let { result(it != null, CheckStatus.WARN, c.getString(R.string.carlink_diag_avc_ok),
        c.getString(R.string.carlink_diag_avc_missing), it?.let { d -> decoderText(c, d) }, c.getString(R.string.carlink_diag_avc_missing_body)) }

    private fun hevc(c: Context) = decoder("video/hevc").let { result(it != null, CheckStatus.INFO, c.getString(R.string.carlink_diag_hevc_ok),
        c.getString(R.string.carlink_diag_hevc_missing), it?.let { d -> decoderText(c, d) }, c.getString(R.string.carlink_diag_hevc_missing_body)) }

    private class Decoder(val name: String, val width: Int?, val height: Int?)

    private fun decoderText(c: Context, d: Decoder): String =
        if (d.width == null || d.height == null) ltrValue(d.name)
        else c.getString(R.string.carlink_diag_decoder_detail, ltrValue(d.name), ltrValue("${d.width}×${d.height}"))

    private fun decoder(mime: String): Decoder? {
        @Suppress("DEPRECATION")
        val all = if (Build.VERSION.SDK_INT >= 21) MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList()
            else (0 until MediaCodecList.getCodecCount()).map { MediaCodecList.getCodecInfoAt(it) }
        return all.filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } && hardware(info) }
            .map { info ->
                val video = if (Build.VERSION.SDK_INT < 21) null else runCatching { info.getCapabilitiesForType(mime).videoCapabilities }.getOrNull()
                Decoder(info.name, video?.supportedWidths?.upper, video?.supportedHeights?.upper)
            }.maxByOrNull { (it.width ?: 0).toLong() * (it.height ?: 0) }
    }

    private fun hardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated && !info.isSoftwareOnly else !isSoftwareName(info.name)

    /** Android's own software codecs, where Android cannot say itself. */
    fun isSoftwareName(name: String): Boolean = name.lowercase(Locale.ROOT).let { n ->
        listOf("omx.google.", "c2.android.", "omx.ffmpeg.", "ffmpeg").any(n::startsWith) || ".sw." in n || n.endsWith(".sw")
    }

    /** Head units' own projection apps, which take the phone first. */
    private fun otherApps(c: Context): CheckResult? {
        val pm = c.packageManager
        val found = pm.getInstalledApplications(0).filter { it.enabled && it.packageName != c.packageName && competing(it.packageName) }
        // Android 11 and later may hide other apps, so not finding one says nothing.
        if (found.isEmpty() && Build.VERSION.SDK_INT >= 30) return null
        val names = found.joinToString(", ") { app: ApplicationInfo -> pm.getApplicationLabel(app).toString() }
        return result(found.isEmpty(), CheckStatus.WARN, c.getString(R.string.carlink_diag_competing_ok), c.getString(R.string.carlink_diag_competing_found),
            null, c.getString(R.string.carlink_diag_competing_body, names), found.firstOrNull()?.let { CheckFix.Screen(appPage(it.packageName)) })
    }

    fun competing(packageName: String): Boolean = packageName.lowercase(Locale.ROOT).let { name ->
        name in setOf("com.syu.carlink", "com.google.android.projection.sink", "com.autochips.carplayapp") ||
            listOf("zlink", "zjinnova", "autokit", "easyconn", "carbit", "tlink.", "phonelink", "hpplay", "screenmirror").any { it in name }
    }

    /** Set before this app was made: the head unit started without network time. */
    private fun clock(c: Context) = result(System.currentTimeMillis() >= EARLIEST_MILLIS, CheckStatus.WARN,
        c.getString(R.string.carlink_diag_clock_ok), c.getString(R.string.carlink_diag_clock_wrong), null, c.getString(R.string.carlink_diag_clock_body),
        CheckFix.Screen(Intent(Settings.ACTION_DATE_SETTINGS)))

    private fun storage(c: Context) = result(StatFs(c.filesDir.path).availableBytes >= LOW_STORAGE_BYTES, CheckStatus.WARN,
        c.getString(R.string.carlink_diag_storage_ok), c.getString(R.string.carlink_diag_storage_low), null, c.getString(R.string.carlink_diag_storage_body),
        CheckFix.Screen(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)))

    private fun otherVpn(c: Context): CheckResult? {
        // CarLink's own wired link is a VPN too, and only Android 10 and later say whose it is.
        if (Build.VERSION.SDK_INT < 21 || Build.VERSION.SDK_INT < 29 && CarPlayBackgroundSession.hasSession()) return null
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        val other = cm.allNetworks.any { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@any false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (Build.VERSION.SDK_INT < 29 || caps.ownerUid != android.os.Process.myUid())
        }
        return result(!other, CheckStatus.WARN, c.getString(R.string.carlink_diag_vpn_ok), c.getString(R.string.carlink_diag_vpn_other), null,
            c.getString(R.string.carlink_diag_vpn_body), CheckFix.Screen(Intent("android.net.vpn.SETTINGS")))
    }

    private fun unisocUsb(c: Context) = if (!Build.HARDWARE.orEmpty().contains("ums512", ignoreCase = true)) null else
        CheckResult(CheckStatus.INFO, c.getString(R.string.carlink_diag_unisoc_usb), c.getString(R.string.carlink_diag_unisoc_usb_body))

    /** A phone's hotspot carries the phone's name; wireless CarPlay turns it off and the link drops in a loop. */
    private fun phoneHotspot(c: Context): CheckResult? {
        @Suppress("DEPRECATION")
        val ssid = (c.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.connectionInfo?.ssid?.trim('"', ' ')
        if (ssid.isNullOrEmpty() || ssid == "<unknown ssid>") return null
        val onPhone = DiPlayPreferences.knownPhones(c).any { it.displayName().trim().equals(ssid, ignoreCase = true) }
        return result(!onPhone, CheckStatus.WARN, c.getString(R.string.carlink_diag_hotspot_ok), c.getString(R.string.carlink_diag_hotspot_on_phone), null,
            c.getString(R.string.carlink_diag_hotspot_body, ssid), CheckFix.Screen(Intent(Settings.ACTION_WIFI_SETTINGS)))
    }

    private fun permission(c: Context, bad: CheckStatus, good: Int, missing: Int, why: Int, vararg names: String) =
        result(granted(c, names.first()), bad, c.getString(good), c.getString(missing), null, c.getString(why), CheckFix.Permissions(names.toList()))

    private fun granted(c: Context, permission: String) =
        ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED

    fun appPage(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    private const val EARLIEST_MILLIS = 1_767_225_600_000L // 2026-01-01
    private const val LOW_STORAGE_BYTES = 100L * 1024 * 1024
}

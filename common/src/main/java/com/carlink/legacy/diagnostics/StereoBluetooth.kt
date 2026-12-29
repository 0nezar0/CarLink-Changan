package com.carlink.legacy.diagnostics

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.provider.Settings
import com.andrerinas.openheadunit.utils.SystemProperties
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.host.R
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

/**
 * Whether this stereo's Bluetooth is a separate module Android cannot use: the signs modern CarLink's
 * `ExternalBluetoothProbe` looks for. Only reads; the connection to the module's service on this device
 * is closed at once and sends nothing. Call off the main thread.
 */
class StereoBluetooth(val signals: List<Signal>, private val phoneOnAndroidBluetooth: Boolean) {
    enum class Signal(val text: Int) {
        SERVICE(R.string.carlink_diag_stereo_signal_service),
        FYT_SETTING(R.string.carlink_diag_stereo_signal_fyt_setting),
        FYT_PORT(R.string.carlink_diag_stereo_signal_fyt_port),
        MODULE_PORT(R.string.carlink_diag_stereo_signal_module_port),
        MODULE_SETTING(R.string.carlink_diag_stereo_signal_module_setting),
    }

    enum class Kind { BUILT_IN, MAYBE_MODULE, MODULE }

    /** A phone paired with Android's own Bluetooth means the signs may describe a second, unused module. */
    val kind: Kind get() = when {
        signals.isEmpty() -> Kind.BUILT_IN
        phoneOnAndroidBluetooth -> Kind.MAYBE_MODULE
        else -> Kind.MODULE
    }

    override fun toString() = "$kind signs=${signals.joinToString(",").ifEmpty { "none" }} phoneOnAndroidBluetooth=$phoneOnAndroidBluetooth"

    companion object {
        private const val SERVICE_PORT = 3152
        private const val TIMEOUT_MILLIS = 300

        fun signals(exists: (String) -> Boolean, property: (String) -> String?, serviceAnswers: () -> Boolean): List<Signal> = buildList {
            if (serviceAnswers()) add(Signal.SERVICE)
            if ((property("sys.fyt.bluetooth_type")?.trim()?.toIntOrNull() ?: 0) > 0) add(Signal.FYT_SETTING)
            if (exists("/dev/auto_serial")) add(Signal.FYT_PORT)
            if (exists("/dev/rf_serial") || exists("/dev/zj_bt_serial")) add(Signal.MODULE_PORT)
            if (listOf("rw.zlink.bt.type", "rw.zj.bt.type").any { property(it)?.trim().equals("extra", ignoreCase = true) }) add(Signal.MODULE_SETTING)
        }

        fun probe(c: Context) = StereoBluetooth(
            signals({ runCatching { File(it).exists() }.getOrDefault(false) }, { runCatching { SystemProperties.get(it, "") }.getOrNull() }) {
                runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", SERVICE_PORT), TIMEOUT_MILLIS) } }.isSuccess
            },
            runCatching { knownPhonePaired(c) }.getOrDefault(false))

        @SuppressLint("MissingPermission", "HardwareIds") // Without the permission this throws, and the caller takes that as "no".
        private fun knownPhonePaired(c: Context): Boolean {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return false
            val own = listOf(runCatching { adapter.address }.getOrNull(), Settings.Secure.getString(c.contentResolver, "bluetooth_address"))
            if (own.none { it != null && BluetoothAdapter.checkBluetoothAddress(it.uppercase(Locale.ROOT)) && it !in PLACEHOLDERS }) return false
            val paired = adapter.bondedDevices.orEmpty().map { it.address.uppercase(Locale.ROOT) }
            return DiPlayPreferences.knownPhones(c).any { it.address.uppercase(Locale.ROOT) in paired }
        }

        private val PLACEHOLDERS = setOf("02:00:00:00:00:00", "00:00:00:00:00:00")
    }
}

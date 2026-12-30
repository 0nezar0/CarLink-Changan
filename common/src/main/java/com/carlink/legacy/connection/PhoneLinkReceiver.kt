package com.carlink.legacy.connection

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.ui.CarLinkLegacyActivity
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.mirroring.PhoneKind
import java.util.UUID

/**
 * A phone's Bluetooth connected: Home opens and starts CarPlay or Android Auto for it, whether CarLink was
 * open or not. Modern CarLink does the same in its SystemEventReceiver.
 */
class PhoneLinkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        if (!LegacySettingsPrefs.autoConnectBluetooth(context)) return
        val device = deviceOf(intent) ?: return
        val stop = when {
            !bluetoothAllowed(context) -> "no Bluetooth permission"
            LegacySettingsPrefs.autoConnectPaused(context) -> "paused after the driver disconnected"
            CarLinkConnector.busy(context) -> "a session is running"
            else -> null
        }
        if (stop != null) return log("ignored: $stop")
        val kind = PhoneLink.kindOf(context, device)
        if (kind != null) { if (!CarLinkConnector.busy(context, kind)) open(context, device, kind) } else askServices(context.applicationContext, device)
    }

    /** Nothing says yet which phone it is: its services do, once it has answered. */
    @SuppressLint("MissingPermission")
    private fun askServices(app: Context, device: BluetoothDevice) {
        if (!PhoneLink.maybePhone(device) || !mayAsk(device.address, SystemClock.elapsedRealtime())) return
        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        var done = false
        lateinit var answer: BroadcastReceiver
        fun finish() {
            if (done) return
            done = true
            main.removeCallbacksAndMessages(null)
            runCatching { app.unregisterReceiver(answer) }
            pending?.finish()
        }
        answer = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val from = deviceOf(intent) ?: return
                if (!from.address.equals(device.address, ignoreCase = true)) return
                val kind = PhoneLink.kindOf(app, from, servicesIn(intent)) ?: return
                if (!CarLinkConnector.busy(app, kind)) open(app, from, kind)
                finish()
            }
        }
        ContextCompat.registerReceiver(app, answer, IntentFilter(BluetoothDevice.ACTION_UUID), ContextCompat.RECEIVER_EXPORTED)
        main.postDelayed({ log("the kind of phone stays unknown"); finish() }, SERVICES_WAIT_MILLIS)
        if (!runCatching { device.fetchUuidsWithSdp() }.getOrDefault(false)) finish()
    }

    private fun open(context: Context, device: BluetoothDevice, kind: PhoneKind) {
        val now = SystemClock.elapsedRealtime()
        // One phone arriving sends several of these.
        if (device.address == lastAddress && now - lastAt < REPEAT_MILLIS) return
        lastAddress = device.address
        lastAt = now
        log("$kind connected, opening Home")
        runCatching {
            context.startActivity(Intent(context, CarLinkLegacyActivity::class.java)
                .putExtra(EXTRA_ADDRESS, device.address).putExtra(EXTRA_NAME, PhoneLink.nameOf(device)).putExtra(EXTRA_KIND, kind.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { log("Home could not open: ${it.javaClass.simpleName}") }
    }

    companion object {
        private const val EXTRA_ADDRESS = "linked_phone_address"
        private const val EXTRA_NAME = "linked_phone_name"
        private const val EXTRA_KIND = "linked_phone_kind"
        private const val REPEAT_MILLIS = 15_000L
        /** Below the ten seconds Android gives a receiver. */
        private const val SERVICES_WAIT_MILLIS = 8_000L
        private const val ASK_AGAIN_MILLIS = 60_000L
        private val asked = HashMap<String, Long>()

        /**
         * Asking for the services connects the phone for a moment, which Android reports as one more phone
         * arriving. Answering that with the next question went on every 8 seconds (car log 2026-12-30).
         */
        internal fun mayAsk(address: String, now: Long): Boolean {
            val last = asked[address]
            if (last != null && now - last < ASK_AGAIN_MILLIS) return false
            asked[address] = now
            return true
        }

        private var lastAddress: String? = null
        private var lastAt = 0L

        /** The phone this receiver opened Home for; it is taken out, so it starts only once. */
        fun take(intent: Intent): LinkedPhone? {
            val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return null
            val kind = PhoneKind.values().firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) && it.isPhone }
            val name = intent.getStringExtra(EXTRA_NAME)
            intent.removeExtra(EXTRA_ADDRESS)
            return kind?.let { LinkedPhone(address, name, it) }
        }

        fun bluetoothAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        private fun deviceOf(intent: Intent) =
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

        private fun servicesIn(intent: Intent): Set<UUID> =
            IntentCompat.getParcelableArrayExtra(intent, BluetoothDevice.EXTRA_UUID, ParcelUuid::class.java)
                ?.mapNotNull { (it as? ParcelUuid)?.uuid }?.toSet().orEmpty()

        private fun log(text: String) = LegacyBoxLog.add("Connect", "phone Bluetooth: $text")
    }
}

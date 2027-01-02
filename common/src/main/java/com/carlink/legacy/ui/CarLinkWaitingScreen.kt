package com.carlink.legacy.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import com.carlink.legacy.aibox.LegacyAiBoxIphoneMode
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.LegacyWirelessPath
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.orchestration.CarPlayStatus

/** Text and icon of the way the phone is linked. */
internal fun networkCell(context: Context, wireless: Boolean): Pair<Int, Int> = if (!wireless) {
    R.string.carlink_home_path_usb to R.drawable.carlink_ic_usb
} else when (LegacySessionSettings.startedPath(context)) {
    LegacyWirelessPath.WIFI_DIRECT -> R.string.carlink_home_net_direct to R.drawable.carlink_ic_p2p
    LegacyWirelessPath.CAR_HOTSPOT -> R.string.carlink_home_net_hotspot to R.drawable.carlink_ic_wifi_tethering
    LegacyWirelessPath.SAME_WIFI -> R.string.carlink_settings_method_same_wifi to R.drawable.carlink_ic_wifi
}

internal fun bluetoothOn(): Boolean? = runCatching { @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()?.isEnabled }.getOrNull()

/**
 * What the driver sees until CarPlay's picture arrives: CarLink's Home in its "connecting" state, the
 * same as in modern CarLink, over the engine's own waiting panel. The engine keeps writing its texts
 * there; [Source] reads the few that matter, and its Retry and Reset buttons are pressed from here.
 */
internal class CarLinkWaitingScreen(private val activity: Activity, private val source: Source) {

    interface Source {
        val night: Boolean
        /** The engine's sentence for the running step, or for why the attempt failed. */
        val stage: CharSequence?
        /** The engine's advice for a step that is stuck, or null. */
        val hint: CharSequence?
        /** The engine's step counter, for Advanced diagnostics. */
        val technical: CharSequence?
        /** The engine waits for the driver: Retry, or the reset of its Wi-Fi; null while it goes on by itself. */
        val action: Pair<CharSequence, () -> Unit>?
        fun open(page: String)
    }

    val view = FrameLayout(activity)

    private val main = Handler(Looper.getMainLooper())
    private var home: CarLinkHomeLayout? = null
    private var shownNight: Boolean? = null
    private var step = 0
    private var failed = false
    private var boxIphoneModeRefused = false
    /** The engine's sentence says something the driver must know or do, not just which step is running. */
    private var said = false
    private var reachingSince = SystemClock.elapsedRealtime()
    private val renderNow = Runnable { if (view.visibility == View.VISIBLE && !activity.isFinishing) render() }

    fun setVisible(visible: Boolean) {
        if (visible && view.visibility != View.VISIBLE) restart()
        view.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) changed()
    }

    fun onStatus(status: CarPlayStatus) {
        val wireless = AirPlayPersistence.loadWirelessEnabled(activity)
        val next = stepOf(status, wireless)
        failed = status is CarPlayStatus.Failed
        boxIphoneModeRefused = status is CarPlayStatus.Failed &&
            LegacyAiBoxIphoneMode.isLikelyBoxRefusal(activity, wireless, status.message)
        if (boxIphoneModeRefused) LegacyBoxLog.add("AiBox", "wired CarPlay refused by likely iPhone-mode box")
        said = status == CarPlayStatus.WaitingForMfi || status == CarPlayStatus.RequestingMfiPermission ||
            status == CarPlayStatus.RequestingIphonePermission
        if (next != null) {
            if (next == 0 && step > 0) reachingSince = SystemClock.elapsedRealtime()
            step = next
        }
        changed()
    }

    /** The engine wrote a sentence of its own, such as which of the hotspot's details is missing. */
    fun onMessage() {
        said = true
        changed()
    }

    /** Something on the engine's panel changed. Drawn once after it is done, however many parts changed. */
    fun changed() {
        main.removeCallbacks(renderNow)
        main.post(renderNow)
    }

    private fun restart() {
        step = 0
        failed = false
        boxIphoneModeRefused = false
        said = false
        reachingSince = SystemClock.elapsedRealtime()
    }

    private fun render() {
        if (home == null || shownNight != source.night) {
            shownNight = source.night
            home = CarLinkHomeLayout(CarLinkScale.themed(activity), CarLinkPalette.of(source.night, LegacySettingsPrefs.liteRendering(activity)), callbacks).also {
                view.removeAllViews()
                view.addView(it, FrameLayout.LayoutParams(-1, -1))
            }
        }
        val wireless = AirPlayPersistence.loadWirelessEnabled(activity)
        val action = source.action
        val silent = !failed && !said && step == 0 && SystemClock.elapsedRealtime() - reachingSince >= NOT_ANSWERING_MILLIS
        val (networkText, networkIcon) = networkCell(activity, wireless)
        home?.render(CarLinkHomeLayout.State(
            phoneName = if (DiPlayPreferences.phoneAddress(activity) == null) null else DiPlayPreferences.phoneName(activity),
            networkLabel = activity.getString(networkText),
            networkIcon = networkIcon,
            connecting = true,
            bluetoothOn = bluetoothOn(),
            still = LegacySettingsPrefs.liteRendering(activity),
            attempt = CarLinkHomeLayout.Attempt(
                step = step,
                notAnswering = silent,
                wireless = wireless,
                problem = if (boxIphoneModeRefused) activity.getString(R.string.carlink_home_error_box_iphone_title)
                    else if (failed || action != null) source.stage else null,
                message = source.stage.takeIf { said && !boxIphoneModeRefused },
                hint = if (boxIphoneModeRefused) activity.getString(R.string.carlink_home_error_box_iphone_body) else source.hint,
                technical = source.technical.takeIf { LegacySettingsPrefs.advancedDiagnostics(activity) },
                action = action?.first,
            ),
        ))
    }

    private val callbacks = object : CarLinkHomeLayout.Callbacks {
        override fun onPrimaryConnect() { source.action?.second?.invoke() }
        override fun onUsbConnect() = source.open("disconnect")
        override fun onStartSelf() = Unit
        override fun onOpenSettings() = source.open("settings")
        override fun onSelectPhoneOrMode() = source.open("phones")
        override fun onOpenNetwork() = connectionTypeSheet(activity, LegacySessionSettings.startedPath(activity)).show()
        override fun onOpenBluetooth() {
            runCatching { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        }
    }

    init {
        render() // after the callbacks above exist
    }

    companion object {
        /** An iPhone in reach answers well within this. */
        const val NOT_ANSWERING_MILLIS = 30_000L

        /** The dial's four steps: reaching the phone, answered, linking, picture. Null leaves it where it was. */
        fun stepOf(status: CarPlayStatus, wireless: Boolean): Int? = when (status) {
            is CarPlayStatus.Failed, CarPlayStatus.ControlEnded -> null
            CarPlayStatus.WaitingForReenumeration, CarPlayStatus.SelectingConfiguration, CarPlayStatus.OpeningDataPaths,
            CarPlayStatus.Pairing, CarPlayStatus.ConnectingControl -> 1
            // Wireless prepares its side of the network before it calls the phone.
            CarPlayStatus.AttachingNetwork -> if (wireless) 0 else 2
            CarPlayStatus.RunningControl, CarPlayStatus.RunningWireless -> 2
            CarPlayStatus.WirelessActive, CarPlayStatus.WirelessActiveFallback -> 3
            else -> 0
        }
    }
}

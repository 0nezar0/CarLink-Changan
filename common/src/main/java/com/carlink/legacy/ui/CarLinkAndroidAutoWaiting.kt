package com.carlink.legacy.ui

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.AapProjectionActivity.OverlayState
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.CommManager.ConnectionState
import com.shilapi.xcertplay.host.R

/**
 * What the driver sees until Android Auto's picture arrives, and while a lost link comes back: CarLink's
 * Home in its "connecting" state, as [CarLinkWaitingScreen] is for CarPlay. The receiver's own loading
 * overlay still decides when it shows and hides; this covers what was written on it.
 */
internal object CarLinkAndroidAutoWaiting : AapProjectionActivity.Companion.Waiting {
    private const val TAG = "carlink-waiting"
    private const val POLL_MILLIS = 500L
    private val main = Handler(Looper.getMainLooper())

    override fun attach(activity: AapProjectionActivity, overlay: FrameLayout, state: OverlayState) {
        val screen = Screen(activity, overlay).apply { tag = TAG }
        overlay.addView(screen, FrameLayout.LayoutParams(-1, -1))
        screen.show(state)
    }

    override fun changed(activity: AapProjectionActivity, state: OverlayState) {
        activity.window.decorView.findViewWithTag<Screen>(TAG)?.show(state)
    }

    /** The dial's four steps: reaching the phone, answered, linking, picture. */
    fun stepOf(connection: ConnectionState?): Int = when (connection) {
        is ConnectionState.Connected -> 1
        is ConnectionState.StartingTransport, is ConnectionState.HandshakeComplete -> 2
        is ConnectionState.TransportStarted -> 3
        else -> 0
    }

    fun attempt(state: OverlayState, step: Int, wireless: Boolean, self: Boolean, text: (Int) -> String): CarLinkHomeLayout.Attempt {
        val gaveUp = state == OverlayState.NO_CONNECTION
        return CarLinkHomeLayout.Attempt(
            step = step,
            notAnswering = gaveUp && !self,
            wireless = wireless,
            iphone = false,
            // On this screen itself there is no phone to look after.
            problem = if (gaveUp && self) text(R.string.carlink_home_error_engine_title) else null,
            message = when {
                state == OverlayState.RECONNECTING -> text(R.string.connection_interrupted_retrying)
                self -> ""
                else -> null
            },
            action = if (gaveUp) text(R.string.carlink_home_try_again) else null,
        )
    }

    internal class Screen(private val activity: AapProjectionActivity, private val overlay: FrameLayout) : FrameLayout(activity) {
        private var state = OverlayState.STARTING
        private var shown: CarLinkHomeLayout.State? = null
        private val poll = object : Runnable {
            override fun run() {
                if (state == OverlayState.HIDDEN || activity.isFinishing || !isAttachedToWindow) return
                render()
                main.postDelayed(this, POLL_MILLIS)
            }
        }
        private val callbacks = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() { open("reconnect"); activity.finish() }
            override fun onUsbConnect() { open("disconnect"); leave() }
            override fun onStartSelf() = Unit
            override fun onOpenSettings() = open("settings")
            override fun onSelectPhoneOrMode() = open("phones")
            override fun onOpenNetwork() = connectionTypeSheet(activity, com.carlink.legacy.connection.LegacySessionSettings.startedPath(activity)).show()
            override fun onOpenBluetooth() {
                runCatching { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }
        }
        private val home = CarLinkHomeLayout(CarLinkScale.themed(activity), CarLinkPalette.of(activity), callbacks)

        init {
            isClickable = true // nothing below it can be touched
            addView(home, LayoutParams(-1, -1))
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            show(state)
        }

        override fun onDetachedFromWindow() {
            main.removeCallbacks(poll)
            super.onDetachedFromWindow()
        }

        fun show(state: OverlayState) {
            this.state = state
            main.removeCallbacks(poll)
            // After the receiver has finished writing on its overlay.
            if (state != OverlayState.HIDDEN) main.post(poll)
        }

        internal fun render() {
            for (i in 0 until overlay.childCount) overlay.getChildAt(i).let { if (it !== this) it.visibility = View.INVISIBLE }
            val self = AapService.selfMode
            val wireless = !self && LegacySettingsPrefs.lastAndroidAutoWireless(activity)
            val connection = runCatching { App.provide(activity).commManager.connectionState.value }.getOrNull()
            val (networkText, networkIcon) = networkCell(activity, wireless)
            val next = CarLinkHomeLayout.State(
                phoneName = if (self) null else LegacySettingsPrefs.androidPhoneName(activity),
                engineLabel = "Android Auto",
                networkLabel = if (self) "Android Auto" else activity.getString(networkText),
                networkIcon = if (self) R.drawable.carlink_ic_android else networkIcon,
                connecting = true,
                engineChosen = true,
                bluetoothOn = bluetoothOn(),
                still = LegacySettingsPrefs.liteRendering(activity),
                attempt = attempt(state, stepOf(connection), wireless, self, activity::getString),
            )
            if (next == shown) return
            shown = next
            home.render(next)
        }

        /** The receiver's own way out: ends its link and closes the projection. */
        private fun leave() {
            overlay.findViewById<Button>(com.andrerinas.openheadunit.R.id.disconnect_button)?.performClick() ?: activity.finish()
        }

        private fun open(page: String) = activity.startActivity(Intent(activity, CarLinkLegacyActivity::class.java)
            .putExtra("page", page).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }
}

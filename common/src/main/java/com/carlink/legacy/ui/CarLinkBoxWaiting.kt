package com.carlink.legacy.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.FrameLayout
import com.carlink.legacy.autokit.AutoKitLink
import com.shilapi.xcertplay.host.R

/** Home while a box connects or runs, with the box's words and steps on the dial, as in official CarLink Box. */
internal fun CarLinkHomeLayout.State.withBox(c: Context, box: AutoKitLink.State, open: String? = null): CarLinkHomeLayout.State {
    if (!box.inSession) return this
    val name = AutoKitLink.NAME
    val pairAgain = AutoKitLink.pairAgain && !box.connected
    val title = c.getString(when {
        box.connected -> R.string.carlink_box_connected_title
        pairAgain -> R.string.carlink_box_pair_again_title
        box.permissionRefused -> R.string.carlink_box_permission_title
        else -> R.string.carlink_box_connecting_title
    })
    val body = when {
        box.connected -> "${box.engine ?: name} · $name"
        pairAgain -> c.getString(R.string.carlink_box_pair_again_body, name)
        box.permissionRefused -> c.getString(R.string.carlink_box_permission_body, name)
        box.step <= 1 -> c.getString(R.string.carlink_box_body_reaching, name)
        box.step == 2 -> box.boxName?.let { c.getString(R.string.carlink_box_body_phone_named, it) } ?: c.getString(R.string.carlink_box_body_phone)
        else -> c.getString(R.string.carlink_box_body_picture)
    }
    return copy(
        phoneName = name,
        engineLabel = if (box.connected) name else box.engine ?: name,
        networkLabel = c.getString(R.string.carlink_home_path_usb),
        networkIcon = R.drawable.carlink_ic_usb,
        connected = box.connected,
        connecting = !box.connected,
        waitingForPhone = false,
        offersSelf = false,
        title = title,
        body = body,
        attempt = if (box.connected) null else CarLinkHomeLayout.Attempt(
            step = box.step - 1,
            notAnswering = false,
            wireless = false,
            box = true,
            problem = if (box.permissionRefused) body else null,
            action = open,
        ),
    )
}

/**
 * Home while an AI Box in Android mode connects or runs Android Auto over USB, in the box's words, as
 * modern CarLink's `boxCopy`. [box] is Home's `boxAttachedName` when that is the AI Box, else null.
 * Display only: the connection path is unchanged.
 */
internal fun CarLinkHomeLayout.State.withAiBox(c: Context, box: String?, elapsed: String): CarLinkHomeLayout.State {
    if (box == null || !(connecting || connected)) return this
    val title = c.getString(if (connected) R.string.carlink_box_connected_title else R.string.carlink_box_connecting_title)
    val body = if (connected) c.getString(R.string.carlink_box_connected_body, engineLabel, box, elapsed)
        else c.getString(R.string.carlink_box_body_reaching, box)
    return copy(title = title, body = body)
}

/** What the box screen shows until the picture comes: Home with the box on its dial. */
internal class CarLinkBoxWaiting(private val activity: Activity, private val cancel: () -> Unit) : FrameLayout(activity) {
    private val main = Handler(Looper.getMainLooper())
    private var shown: CarLinkHomeLayout.State? = null
    private val poll = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || visibility != VISIBLE || activity.isFinishing) return
            render()
            main.postDelayed(this, POLL_MILLIS)
        }
    }
    private val home = CarLinkHomeLayout(CarLinkScale.themed(activity), CarLinkPalette.of(activity), object : CarLinkHomeLayout.Callbacks {
        override fun onPrimaryConnect() = Unit
        override fun onUsbConnect() = cancel()
        override fun onStartSelf() = Unit
        override fun onOpenSettings() = open("settings")
        override fun onSelectPhoneOrMode() = Unit
        override fun onOpenNetwork() = Unit
        override fun onOpenBluetooth() {
            runCatching { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        }
    })

    init {
        isClickable = true // nothing below it can be touched
        addView(home, LayoutParams(-1, -1))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(poll)
        super.onDetachedFromWindow()
    }

    fun show(visible: Boolean) {
        visibility = if (visible) VISIBLE else GONE
        refresh()
    }

    fun refresh() {
        main.removeCallbacks(poll)
        main.post(poll)
    }

    internal fun render() {
        val next = CarLinkHomeLayout.State(bluetoothOn = bluetoothOn(), still = LegacySettingsPrefs.liteRendering(activity))
            .withBox(activity, AutoKitLink.state.takeIf { it.inSession } ?: AutoKitLink.State(1))
        if (next == shown) return
        shown = next
        home.render(next)
    }

    private fun open(page: String) = activity.startActivity(Intent(activity, CarLinkLegacyActivity::class.java)
        .putExtra("page", page).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))

    private companion object { const val POLL_MILLIS = 300L }
}

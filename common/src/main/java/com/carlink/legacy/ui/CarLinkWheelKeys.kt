package com.carlink.legacy.ui

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import com.shilapi.xcertplay.AdbClusterRouter
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarHotspotSetup
import com.shilapi.xcertplay.ClusterMapPresentation
import com.shilapi.xcertplay.DiLink51ClusterLayout
import com.shilapi.xcertplay.WheelKey
import com.shilapi.xcertplay.WheelKeyService
import com.shilapi.xcertplay.WheelZoomSettings
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.inCall

/** What the steering-wheel rows in CarLink's Settings need: which rows this car has, and learning a key. */
class CarLinkWheelKeys(private val activity: Activity, private val onChanged: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val stop = Runnable { cancel() }
    /** The key being learnt from this window, when the key service is not running. */
    private var windowRole: WheelZoomSettings.Role? = null
    var learning: WheelZoomSettings.Role? = null
        private set

    /** The next wheel key becomes [role]'s. False when no key can be read: the key service is off. */
    fun learn(role: WheelZoomSettings.Role): Boolean {
        cancel()
        val started = WheelKeyService.learn(role, { ended(null) }, { ended(it) }) { _, _ -> ended(null) }
        if (!started) {
            // Without the service only Siri's key works, and only one that reaches an ordinary window.
            if (role != WheelZoomSettings.Role.SIRI) return false
            windowRole = role
            handler.postDelayed(stop, WheelKeyService.LEARNING_TIMEOUT_MILLIS)
        }
        learning = role
        onChanged()
        return true
    }

    fun cancel() {
        handler.removeCallbacks(stop)
        WheelKeyService.cancelLearning()
        val was = learning
        windowRole = null
        learning = null
        if (was != null) onChanged()
    }

    /** From the activity's window. True when the key was the one being learnt. */
    fun onWindowKey(event: KeyEvent): Boolean {
        val role = windowRole ?: return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK || inCall(activity)) return false
        if (event.action != KeyEvent.ACTION_UP) return true
        val key = WheelKey.of(event)
        val taken = WheelZoomSettings.conflict(activity, role, key)
        if (taken == null) WheelZoomSettings.assign(activity, role, key)
        Log.i(WheelKeyService.TAG, "$role key $key ${if (taken == null) "learnt" else "refused: it is the $taken key"} in Settings")
        handler.removeCallbacks(stop)
        ended(taken)
        return true
    }

    private fun ended(taken: WheelZoomSettings.Role?) = activity.runOnUiThread {
        windowRole = null
        learning = null
        if (taken != null) android.widget.Toast.makeText(activity,
            activity.getString(R.string.wheel_key_in_use, activity.getString(name(taken))), android.widget.Toast.LENGTH_LONG).show()
        onChanged()
    }

    companion object {
        /** Map zoom needs the instrument cluster's map. */
        fun zoomAvailable(c: Context): Boolean {
            if (!AirPlayPersistence.loadClusterMapEnabled(c)) return false
            val adbCluster = AdbClusterRouter.enabled(c)
            if (DiLink51ClusterLayout.supported() && !adbCluster) return false
            return adbCluster || ClusterMapPresentation.findDisplay(c) != null
        }

        /** The CarPlay joystick is made for BYD's keys; one that is already on stays reachable. */
        fun joystickOffered(c: Context) = CarHotspotSetup.isBydHeadUnit(c) || zoomAvailable(c) || WheelZoomSettings.joystick(c)

        fun name(role: WheelZoomSettings.Role): Int = when (role) {
            WheelZoomSettings.Role.MODE -> R.string.wheel_key_role_mode
            WheelZoomSettings.Role.ZOOM_IN -> R.string.wheel_key_role_zoom_in
            WheelZoomSettings.Role.ZOOM_OUT -> R.string.wheel_key_role_zoom_out
            WheelZoomSettings.Role.JOYSTICK -> R.string.wheel_key_role_joystick
            WheelZoomSettings.Role.PREVIOUS -> R.string.wheel_key_role_previous
            WheelZoomSettings.Role.NEXT -> R.string.wheel_key_role_next
            WheelZoomSettings.Role.SELECT -> R.string.wheel_key_role_select
            WheelZoomSettings.Role.SIRI -> R.string.wheel_key_role_siri
        }

        /** The keys to assign, with what each does. One key can serve both the map zoom and the joystick. */
        fun roles(zoom: Boolean, joystick: Boolean): List<Pair<WheelZoomSettings.Role, List<Int>>> =
            WheelZoomSettings.Role.values().mapNotNull { role ->
                val zoomName = name(role).takeIf { zoom && role in
                    listOf(WheelZoomSettings.Role.MODE, WheelZoomSettings.Role.ZOOM_IN, WheelZoomSettings.Role.ZOOM_OUT) }
                val joystickName = when (role) {
                    WheelZoomSettings.Role.MODE -> R.string.wheel_key_role_back
                    WheelZoomSettings.Role.ZOOM_IN -> R.string.wheel_key_role_previous
                    WheelZoomSettings.Role.ZOOM_OUT -> R.string.wheel_key_role_next
                    WheelZoomSettings.Role.SIRI -> null
                    else -> name(role)
                }.takeIf { joystick }
                listOfNotNull(zoomName, joystickName).takeIf { it.isNotEmpty() }?.let { role to it }
            }
    }
}

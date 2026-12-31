// SPDX-License-Identifier: AGPL-3.0-only
package com.shilapi.xcertplay

import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.widget.LinearLayout
import com.shilapi.xcertplay.host.R

/** CarLink: steering-wheel Siri key, its switch and the key service. */
internal fun DiPlayActivity.wheelKeysSettingsInternal(card: LinearLayout) {
    if (WheelZoomSettings.siriKey(this)) wheelKeyServiceControls(card)
    siriKeyControls(card)
}

/** A wheel key that opens Siri on any car whose key reaches the key service. */
internal fun DiPlayActivity.siriKeyControls(card: LinearLayout) {
    toggle(card, getString(R.string.wheel_siri_key), getString(R.string.wheel_siri_key_description),
        WheelZoomSettings.siriKey(this)) {
        WheelZoomSettings.setSiriKey(this, it)
        render()
    }
    if (!WheelZoomSettings.siriKey(this)) return
    wheelKeyAssignButton(card, WheelZoomSettings.Role.SIRI, getString(R.string.wheel_key_role_siri))
}

internal fun DiPlayActivity.wheelKeyServiceControls(card: LinearLayout) {
    val connected = WheelKeyService.connected()
    card.addView(label(getString(when {
        connected -> R.string.wheel_keys_service_on
        WheelKeyService.enabledInSettings(this) -> R.string.wheel_keys_service_starting
        else -> R.string.wheel_keys_service_off
    }), 14, if (connected) MUTED else WARNING))
    if (!connected) {
        card.addView(actionButton(getString(R.string.wheel_keys_enable_adb), false) {
            Thread({
                val access = WheelKeyService.enableOverAdb(this)
                runOnUiThread {
                    if (access != com.shilapi.xcertplay.adb.LocalAdb.Access.READY) {
                        toast(getString(R.string.wheel_keys_adb_failed, access.name))
                    }
                    render()
                }
            }, "diplay-wheel-keys-enable").start()
        }, matchButton(10, 56))
        card.addView(button(getString(R.string.wheel_keys_open_settings), false) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .onFailure { toast(getString(R.string.wheel_keys_no_settings)) }
        }, matchButton(10, 56))
    }
}

internal fun DiPlayActivity.wheelKeyAssignButton(card: LinearLayout, role: WheelZoomSettings.Role, name: String) {
    fun current(key: WheelKey? = WheelZoomSettings.key(this, role)) =
        getString(R.string.wheel_key_assign, name, key?.toString() ?: getString(R.string.wheel_key_none))
    lateinit var assign: android.widget.Button
    assign = button(current(), false) {
        val cancelled = { runOnUiThread { assign.text = current() } }
        val refused = { taken: WheelZoomSettings.Role ->
            runOnUiThread {
                assign.text = current()
                toast(getString(R.string.wheel_key_in_use, getString(wheelKeyRoleName(taken))))
            }
        }
        val started = WheelKeyService.learn(role, cancelled, refused) { _, key -> runOnUiThread { assign.text = current(key) } } ||
            // Without the service the Siri key is learnt from this window, so only keys that reach apps.
            (role == WheelZoomSettings.Role.SIRI && learnInWindow(role, cancelled, refused) { assign.text = current(it) })
        if (started) assign.text = getString(R.string.wheel_key_press, name)
        else toast(getString(R.string.wheel_keys_service_off))
    }
    card.addView(assign, matchButton(10, 56))
}

internal fun DiPlayActivity.wheelKeyRoleName(role: WheelZoomSettings.Role): Int = when (role) {
    WheelZoomSettings.Role.SIRI -> R.string.wheel_key_role_siri
}

internal class WindowKeyLearning(
    val role: WheelZoomSettings.Role,
    val cancelled: () -> Unit,
    val refused: (WheelZoomSettings.Role) -> Unit,
    val done: (WheelKey) -> Unit,
)

internal fun DiPlayActivity.learnInWindowInternal(role: WheelZoomSettings.Role, cancelled: () -> Unit,
    refused: (WheelZoomSettings.Role) -> Unit, done: (WheelKey) -> Unit): Boolean {
    cancelKeyLearning()
    windowLearning = WindowKeyLearning(role, cancelled, refused, done)
    handler.postDelayed(endWindowLearning, WheelKeyService.LEARNING_TIMEOUT_MILLIS)
    return true
}

internal fun DiPlayActivity.cancelKeyLearning() {
    WheelKeyService.cancelLearning()
    handler.removeCallbacks(endWindowLearning)
    windowLearning?.cancelled?.invoke()
    windowLearning = null
}

internal fun DiPlayActivity.installWindowKeys() = window.interceptKeys(::handleWindowKey)

internal fun DiPlayActivity.handleWindowKey(event: KeyEvent): Boolean {
    if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
    val action = windowLearningPresses.filter(
        Triple(event.deviceId, event.keyCode, event.scanCode),
        event.action == KeyEvent.ACTION_DOWN, event.repeatCount == 0,
    ) {
        val learning = windowLearning
        if (learning == null || event.keyCode == KeyEvent.KEYCODE_BACK) return@filter WheelZoomKeys.Action.PASS
        if (inCall(this) || !WheelZoomSettings.siriKey(this)) {
            cancelKeyLearning()
            return@filter WheelZoomKeys.Action.PASS
        }
        handler.removeCallbacks(endWindowLearning)
        windowLearning = null
        val key = WheelKey.of(event)
        val taken = WheelZoomSettings.conflict(this, learning.role, key)
        if (taken != null) {
            Log.i(WheelKeyService.TAG, "${learning.role} key $key refused: it is the $taken key (learnt without the service)")
            learning.refused(taken)
        } else {
            WheelZoomSettings.assign(this, learning.role, key)
            Log.i(WheelKeyService.TAG, "${learning.role} key is now $key (learnt without the service)")
            learning.done(key)
        }
        WheelZoomKeys.Action.CONSUME
    }
    return action != WheelZoomKeys.Action.PASS
}

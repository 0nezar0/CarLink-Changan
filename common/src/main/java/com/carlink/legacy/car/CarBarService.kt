package com.carlink.legacy.car

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.shilapi.xcertplay.host.R

/**
 * Tells which app is in front, for [CarStatusBar], and carries the navigation bar ([EdgeNavigationBar]).
 * Off until the driver turns it on in Android's Accessibility settings. Everything newer than Android 4.4
 * is in [WindowsApi21] and [TouchReplayApi24], which older versions never load.
 */
class CarBarService : AccessibilityService() {
    private var navigationBar: EdgeNavigationBar? = null
    private var lastPackage: String? = null
    private var barSeen = false

    override fun onServiceConnected() {
        instance = this
        if (Build.VERSION.SDK_INT >= 21) runCatching { WindowsApi21.watchWindows(this) }
        navigationBar = EdgeNavigationBar(this).also { it.start() }
        Log.i(CarStatusBar.TAG, "accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        val windowsChanged = Build.VERSION.SDK_INT >= 21 && type == WindowsApi21.WINDOWS_CHANGED
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !windowsChanged) return
        val pkg = frontPackage() ?: event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg == CarStatusBar.FCE_PACKAGE || isKeyboard(pkg)) return
        if (windowsChanged && pkg == lastPackage) {
            // Same app: it only matters if the car put its bar back.
            val seen = WindowsApi21.shows(this, CarStatusBar.FCE_PACKAGE)
            val back = seen && !barSeen
            barSeen = seen
            if (!back) return
        }
        lastPackage = pkg
        CarStatusBar.inFront(this, pkg)
    }

    private fun frontPackage(): String? =
        (if (Build.VERSION.SDK_INT >= 21) runCatching { WindowsApi21.frontPackage(this) }.getOrNull() else null)
            ?: runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    private fun isKeyboard(pkg: String): Boolean = runCatching {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).inputMethodList.any { it.packageName == pkg }
    }.getOrDefault(false)

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        navigationBar?.stop()
        navigationBar = null
        lastPackage = null
        if (instance === this) instance = null
        CarStatusBar.inFront(this, packageName.takeIf { ProjectionFront.showing })
        return super.onUnbind(intent)
    }

    companion object {
        private var instance: CarBarService? = null

        val running: Boolean get() = instance != null

        /** The driver changed a setting: what is in front now is CarLink. */
        fun refresh(context: Context) =
            CarStatusBar.inFront(context, context.packageName.takeIf { running || ProjectionFront.showing })

        fun isEnabled(context: Context): Boolean {
            if (running) return true
            val expected = ComponentName(context, CarBarService::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }

        /** Some head units have no such screen. */
        fun openSettings(context: Context) {
            try {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(context, R.string.carlink_settings_hide_bar_accessibility_off, Toast.LENGTH_LONG).show()
            }
        }
    }
}

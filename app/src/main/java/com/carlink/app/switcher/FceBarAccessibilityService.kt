package com.carlink.app.switcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Build
import android.view.inputmethod.InputMethodManager

/**
 * Foreground-app watcher used by the vehicle status-bar hide modes, following Bar Hider 2.0:
 * [AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED], then [FceSystemBar] hide/show broadcasts.
 * Hide is sent again after every change because FceSystemUI re-shows the bar when the top
 * package is not on its whitelist: at once, in a short burst, then on a slow safety timer
 * ([FceSystemBar.rehideDelay]). A window change that shows FceSystemUI's bar again while it
 * should be hidden hides it at once (2.0.4); before, a 500 ms timer did that blindly.
 *
 * Unlike Bar Hider, this service does not ignore CarLink's own package: both hide modes keep
 * the bar hidden while a CarLink screen or projection is in front.
 */
class FceBarAccessibilityService : AccessibilityService() {

    private val navigationOverlay by lazy { Cs75NavigationOverlay(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var lastSentHide: Boolean? = null
    private var lastTrackedPkg: String? = null

    /** Next re-hide step of the current burst ([FceSystemBar.rehideDelay]). */
    private var rehideStep = 0

    /** Whether FceSystemUI's bar window was on screen at the last window check; null = not checked yet. */
    private var barSeen: Boolean? = null
    private var lastBarHideAt = 0L

    /** Hides sent since the bar was last hidden by a change, by reason, for the summary line. */
    private val repeats = HashMap<String, Int>()

    private val rehideRunnable = Runnable {
        if (lastSentHide == true) {
            val reason = FceSystemBar.rehideReason(rehideStep)
            FceSystemBar.apply(this, hide = true, reason = reason, log = false)
            count(reason)
            rehideStep++
            scheduleRehide()
        }
    }

    override fun onServiceConnected() {
        navigationOverlay.start()
        instance = this
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
        Log.i(FceSystemBar.TAG, "accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) trackProjection(event)
        val pkg = foregroundPackage() ?: event.packageName?.toString() ?: return
        if (shouldIgnore(pkg)) return
        // WINDOWS_CHANGED is frequent: with the same app in front it only matters if it put the bar back.
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED && pkg == lastTrackedPkg) {
            checkBarWindow()
            return
        }
        lastTrackedPkg = pkg
        applyForPackage(pkg, reason = "window:$pkg")
    }

    /**
     * Writes every hardware key to the system log and CarLink's log ([WheelKeyTrace]) and lets it through: false keeps
     * the key going to the app in front exactly as before.
     */
    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null || !WheelKeyTrace.traced(event.action)) return false
        runCatching {
            val device = event.device
            val audio = getSystemService(android.media.AudioManager::class.java)
            val line = WheelKeyTrace.describe(
                keyName = KeyEvent.keyCodeToString(event.keyCode),
                down = event.action == KeyEvent.ACTION_DOWN,
                repeat = event.repeatCount,
                scanCode = event.scanCode,
                deviceId = event.deviceId,
                deviceName = device?.name,
                source = event.source,
                front = lastTrackedPkg,
                musicActive = audio?.isMusicActive,
            )
            Log.i(WheelKeyTrace.TAG, line)
            // CarLink's own log keeps hours; the system log on a CS75 keeps about two minutes. A held key's repeats stay out.
            if (WheelKeyTrace.kept(event.repeatCount)) com.carlink.core.diagnostics.EventLog.add(WheelKeyTrace.EVENT_TAG, line)
        }
        return false
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        navigationOverlay.stop()
        handler.removeCallbacks(rehideRunnable)
        lastSentHide = null
        lastTrackedPkg = null
        barSeen = null
        repeats.clear()
        if (instance === this) instance = null
        Log.i(FceSystemBar.TAG, "accessibility service unbound")
        return super.onUnbind(intent)
    }

    /**
     * Tells the navigation overlay whether CarPlay or Android Auto is in front, from the activity
     * named by a window-state event. Dialogs, popups and System UI leave the last answer as it is.
     */
    private fun trackProjection(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (shouldIgnore(pkg)) return
        val cls = event.className?.toString() ?: return
        val inFront = when {
            pkg != packageName -> false
            cls in PROJECTION_ACTIVITIES -> true
            cls.endsWith("Activity") && !cls.startsWith("android.") -> false
            else -> return
        }
        navigationOverlay.setProjectionInFront(inFront)
    }

    internal fun applyForPackage(pkg: String, reason: String) {
        val hide = FceSystemBar.shouldHideForPackage(this, pkg)
        handler.removeCallbacks(rehideRunnable)
        if (hide) {
            // Every foreground change still sends hide (FceSystemUI may have re-shown the bar),
            // but only the change from shown to hidden is logged.
            val wasHidden = lastSentHide == true
            FceSystemBar.apply(this, hide = true, reason = reason, log = !wasHidden)
            if (wasHidden) count("app-change")
            lastSentHide = true
            startBurst()
        } else if (lastSentHide != false) {
            if (lastSentHide == true) logRepeats()
            FceSystemBar.apply(this, hide = false, reason = reason)
            lastSentHide = false
        }
    }

    /** Re-hide in a short burst after a change, then on the slow safety timer. */
    private fun startBurst() {
        rehideStep = 0
        scheduleRehide()
    }

    private fun scheduleRehide() {
        handler.removeCallbacks(rehideRunnable)
        handler.postDelayed(rehideRunnable, FceSystemBar.rehideDelay(rehideStep))
    }

    /**
     * With the bar meant to be hidden and the same app in front, looks for FceSystemUI's bar
     * among the windows. When it appears again, hides it at once and starts a new burst. Its
     * visibility changes are logged, so a car log shows whether this check sees the bar at all.
     */
    private fun checkBarWindow() {
        if (lastSentHide != true) return
        val seen = barWindowVisible() ?: return
        val before = barSeen
        barSeen = seen
        if (seen == before) return
        Log.i(FceSystemBar.TAG, "FceSystemUI bar window ${if (seen) "visible" else "gone"}")
        if (!seen) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBarHideAt < BAR_REHIDE_MIN_GAP_MS) return
        lastBarHideAt = now
        FceSystemBar.apply(this, hide = true, reason = "bar-window")
        count("bar-window")
        handler.removeCallbacks(rehideRunnable)
        startBurst()
    }

    /** True if an FceSystemUI window with a non-empty area is on screen; null if windows cannot be read. */
    private fun barWindowVisible(): Boolean? {
        val windows = runCatching { windows }.getOrNull() ?: return null
        val bounds = android.graphics.Rect()
        return windows.any { window ->
            if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            ) return@any false
            window.getBoundsInScreen(bounds)
            !bounds.isEmpty() && packageOf(window) == FceSystemBar.FCE_PACKAGE
        }
    }

    private fun count(reason: String) {
        repeats[reason] = (repeats[reason] ?: 0) + 1
    }

    /** One line when the bar is shown again: how many hides were repeated while it was hidden. */
    private fun logRepeats() {
        if (repeats.isEmpty()) return
        val summary = repeats.entries.sortedBy { it.key }.joinToString(" ") { "${it.key}=${it.value}" }
        Log.i(FceSystemBar.TAG, "while hidden, hide was repeated: $summary")
        repeats.clear()
    }

    /**
     * The app the driver actually sees: prefer the focused/active application window, then
     * the event package. System UI and IME packages are ignored by the caller.
     */
    internal fun foregroundPackage(): String? {
        val windows = runCatching { windows }.getOrNull().orEmpty()
        val preferred = windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        } ?: windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive
        }
        preferred?.let { packageOf(it) }?.let { return it }
        return packageOf(runCatching { rootInActiveWindow }.getOrNull())
    }

    private fun packageOf(window: AccessibilityWindowInfo): String? {
        val root = runCatching { window.root }.getOrNull()
        return packageOf(root)
    }

    private fun packageOf(node: AccessibilityNodeInfo?): String? {
        if (node == null) return null
        return try {
            node.packageName?.toString()
        } finally {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                node.recycle()
            }
        }
    }

    private fun shouldIgnore(pkg: String): Boolean {
        if (pkg == "com.android.systemui" || pkg == "com.android.fcesystemui") return true
        return isIme(pkg)
    }

    private fun isIme(pkg: String): Boolean {
        val imm = getSystemService(InputMethodManager::class.java) ?: return false
        return imm.inputMethodList.any { it.packageName == pkg }
    }

    companion object {
        /** CarPlay and Android Auto projection screens. */
        private val PROJECTION_ACTIVITIES = setOf(
            "com.shilapi.xcertplay.CarPlayHostActivity",
            "com.shilapi.xcertplay.SameTaskCarPlayHostActivity",
            "com.shilapi.xcertplay.DiPlayActivity",
            "com.andrerinas.openheadunit.aap.AapProjectionActivity",
        )

        /** A burst of window events re-hides at most this often. */
        private const val BAR_REHIDE_MIN_GAP_MS = 250L

        @Volatile
        private var instance: FceBarAccessibilityService? = null

        /** Whether the service is connected now; [SwitcherController] runs its own timer only when it is not. */
        fun isRunning(): Boolean = instance != null

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, FceBarAccessibilityService::class.java)
            val am = context.getSystemService(AccessibilityManager::class.java)
            val enabled = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            if (enabled != null && enabled.any { ComponentName.unflattenFromString(it.id) == expected }) {
                return true
            }
            val raw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val want = expected.flattenToString()
            return raw.split(':').any { it.equals(want, ignoreCase = true) }
        }

        /**
         * CarLink v1.7.7: opens Android's Accessibility settings, the one permission the navigation bar and the car
         * status-bar hide both need (the bar is an accessibility overlay; the foreground app is read from this
         * service). A head unit with no such screen gets a toast instead. Shared by the toggle and the first-run guide.
         */
        fun openSettings(context: Context) {
            try {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(
                    context, com.carlink.app.R.string.carlink_settings_hide_bar_accessibility_off, android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }

        /** Re-apply the current setting (for example after the driver changes mode or the app list). */
        fun refresh(context: Context) {
            FceSystemBar.invalidate()
            val service = instance ?: return
            val pkg = service.foregroundPackage() ?: context.packageName
            service.applyForPackage(pkg, reason = "setting-changed")
        }
    }
}

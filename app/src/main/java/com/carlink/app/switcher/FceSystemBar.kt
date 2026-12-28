package com.carlink.app.switcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.carlink.core.settings.CarBrandStore
import com.carlink.core.settings.HideCarStatusBarMode
import com.carlink.core.settings.UnifiedSettings
import com.carlink.core.settings.UnifiedSettingsStore

/**
 * Hides or shows a compatible head unit's floating FceSystemUI status bar
 * (`com.android.fcesystemui`) by the same implicit broadcasts Bar Hider uses.
 *
 * Used when a car brand is selected and a hide mode other than Off. Other head units must
 * implement the same FceSystemUI broadcasts; unsupported systems ignore these intents.
 * The receiver is registered by the stock System UI with no broadcast permission.
 *
 * FceSystemUI re-shows the bar when the task stack changes if the top package is not on its
 * whitelist (CarLink, including `com.carlink.app.hudtest`, is not). Hide is therefore sent
 * again after every change: at once, then in a short burst ([REHIDE_BURST_MS]), then only on a
 * slow safety timer ([REHIDE_FALLBACK_MS]). Until 2.0.3 two timers each sent hide every 500 ms
 * (about 14,400 broadcasts and log lines an hour with a projection in front).
 */
object FceSystemBar {
    const val ACTION_HIDE = "com_fce_system_statusbar_hide"
    const val ACTION_SHOW = "com_fce_system_statusbar_show"
    const val TAG = "CarLinkFceBar"

    /** Bar Hider's interval. Used only by [SwitcherController] while the accessibility service is off. */
    const val REHIDE_INTERVAL_MS = 500L

    /** After a change, hide is sent again at these times (ms after the first hide), then stops. */
    val REHIDE_BURST_MS: LongArray = longArrayOf(300L, 1_000L, 2_000L)

    /** Safety re-hide while hidden, for a re-show that comes with no window event. */
    const val REHIDE_FALLBACK_MS = 5_000L

    /** FceSystemUI's own package: its windows are the bar. */
    const val FCE_PACKAGE = "com.android.fcesystemui"

    /**
     * Delay before re-hide number [step] (0-based) of a burst started by a change: the gaps
     * between [REHIDE_BURST_MS], then [REHIDE_FALLBACK_MS] for every later step.
     */
    fun rehideDelay(step: Int): Long = when {
        step < 0 -> 0L
        step == 0 -> REHIDE_BURST_MS[0]
        step < REHIDE_BURST_MS.size -> REHIDE_BURST_MS[step] - REHIDE_BURST_MS[step - 1]
        else -> REHIDE_FALLBACK_MS
    }

    /** Burst steps report as "burst"; later steps as "fallback". */
    fun rehideReason(step: Int): String = if (step < REHIDE_BURST_MS.size) "burst" else "fallback"

    /** The settings the hide decision needs, kept in memory and dropped when either store changes. */
    private class Snapshot(
        val brandChosen: Boolean,
        val mode: HideCarStatusBarMode,
        val packages: Set<String>,
        val homePackage: String?,
    )

    @Volatile private var snapshot: Snapshot? = null
    private var listening = false
    // SharedPreferences keeps listeners weakly: this field keeps it alive.
    private val invalidator = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> invalidate() }

    /** Drops the cached settings; the next decision reads them again. */
    fun invalidate() {
        snapshot = null
    }

    private fun settings(context: Context): Snapshot {
        snapshot?.let { return it }
        val app = context.applicationContext
        synchronized(this) {
            if (!listening) {
                listening = true
                app.getSharedPreferences(UnifiedSettingsStore.PREFS, Context.MODE_PRIVATE)
                    .registerOnSharedPreferenceChangeListener(invalidator)
                app.getSharedPreferences(CarBrandStore.PREFS, Context.MODE_PRIVATE)
                    .registerOnSharedPreferenceChangeListener(invalidator)
            }
        }
        val unified: UnifiedSettings = UnifiedSettingsStore(app).load()
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val home = runCatching {
            app.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        return Snapshot(
            brandChosen = CarBrandStore(app).chosen() != null,
            mode = unified.hideCarStatusBarMode,
            packages = unified.hideCarStatusBarPackages,
            homePackage = home,
        ).also { snapshot = it }
    }

    /** The CS75 Plus home/launcher packages: Mode 1 leaves the bar visible on these. */
    val LAUNCHER_PACKAGES: Set<String> = setOf(
        "com.faurecia.app.in",
        "com.incall.apps.in",
    )

    fun modeEnabled(mode: HideCarStatusBarMode): Boolean = mode != HideCarStatusBarMode.OFF

    fun shouldHide(changanSelected: Boolean, settingEnabled: Boolean, projectionInFront: Boolean): Boolean =
        changanSelected && settingEnabled && projectionInFront

    fun vehicleAndEnabled(context: Context): Boolean {
        val settings = settings(context)
        return settings.brandChosen && modeEnabled(settings.mode)
    }

    fun shouldHide(context: Context, projectionInFront: Boolean): Boolean = shouldHide(
        changanSelected = settings(context).brandChosen,
        settingEnabled = modeEnabled(settings(context).mode),
        projectionInFront = projectionInFront,
    )

    /**
     * Whether the bar should be hidden while [packageName] is the foreground app.
     * CarLink itself is always hidden in both on modes.
     */
    fun shouldHideForPackage(
        packageName: String,
        mode: HideCarStatusBarMode,
        selectedPackages: Set<String>,
        ownPackage: String,
    ): Boolean {
        if (mode == HideCarStatusBarMode.OFF) return false
        if (packageName == ownPackage) return true
        return when (mode) {
            HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER -> packageName !in LAUNCHER_PACKAGES
            HideCarStatusBarMode.SELECTED_APPS -> packageName in selectedPackages
            HideCarStatusBarMode.OFF -> false
        }
    }

    fun shouldHideForPackage(context: Context, packageName: String): Boolean {
        val settings = settings(context)
        if (!settings.brandChosen) return false
        if (settings.mode == HideCarStatusBarMode.ALL_EXCEPT_LAUNCHER &&
            (packageName in LAUNCHER_PACKAGES || packageName == settings.homePackage)) return false
        return shouldHideForPackage(
            packageName = packageName,
            mode = settings.mode,
            selectedPackages = settings.packages,
            ownPackage = context.packageName,
        )
    }

    /**
     * Sends hide or show. [log] is false for the repeated re-hides of a burst or the safety
     * timer: the log gets the changes (hidden, shown, bar seen again), not every repeat.
     */
    fun apply(context: Context, hide: Boolean, reason: String, log: Boolean = true) {
        val action = if (hide) ACTION_HIDE else ACTION_SHOW
        context.sendBroadcast(Intent(action))
        if (log) Log.i(TAG, "sent $action reason=$reason package=${context.packageName}")
    }
}

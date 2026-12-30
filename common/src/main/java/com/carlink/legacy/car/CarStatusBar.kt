package com.carlink.legacy.car

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.carlink.legacy.ui.LegacySettingsPrefs

/**
 * Hides or shows the status bar Changan's own system (and others built on FceSystemUI) floats over
 * every app, by the same broadcasts as modern CarLink. A system without that bar ignores them.
 *
 * FceSystemUI shows the bar again when the app in front changes, so hide is repeated in a short burst
 * after every change and then on a slow timer.
 */
object CarStatusBar {
    const val TAG = "CarLinkFceBar"
    const val FCE_PACKAGE = "com.android.fcesystemui"
    internal const val ACTION_HIDE = "com_fce_system_statusbar_hide"
    internal const val ACTION_SHOW = "com_fce_system_statusbar_show"
    /** The CS75 Plus's own home screens. */
    private val HOME_PACKAGES = setOf("com.faurecia.app.in", "com.incall.apps.in")
    private val BURST_MS = longArrayOf(300L, 700L, 1_000L)
    private const val REPEAT_MS = 5_000L

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var hidden = false
    private var step = 0
    private val repeat = object : Runnable {
        override fun run() {
            app?.sendBroadcast(Intent(ACTION_HIDE)) ?: return
            main.postDelayed(this, delay(step++))
        }
    }

    internal fun delay(step: Int): Long = if (step < BURST_MS.size) BURST_MS[step] else REPEAT_MS

    /** CarLink's own screens and projections are always covered while either mode is on. */
    internal fun wantsHidden(mode: String, pkg: String, own: String, home: String?, picked: Set<String>): Boolean = when (mode) {
        LegacySettingsPrefs.HIDE_BAR_ALL -> pkg == own || (pkg !in HOME_PACKAGES && pkg != home)
        LegacySettingsPrefs.HIDE_BAR_SELECTED -> pkg == own || pkg in picked
        else -> false
    }

    /** [pkg] is the app the driver sees now; null when no app needs the bar hidden. */
    fun inFront(context: Context, pkg: String?) {
        val c = context.applicationContext
        app = c
        val hide = pkg != null && wantsHidden(LegacySettingsPrefs.hideBarMode(c), pkg, c.packageName, homePackage(c),
            LegacySettingsPrefs.hideBarApps(c))
        main.removeCallbacks(repeat)
        if (hide != hidden) Log.i(TAG, if (hide) "hidden for $pkg" else "shown")
        if (hide) {
            step = 0
            repeat.run()
        } else if (hidden) {
            c.sendBroadcast(Intent(ACTION_SHOW))
        }
        hidden = hide
    }

    private fun homePackage(c: Context): String? = runCatching {
        c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()
}

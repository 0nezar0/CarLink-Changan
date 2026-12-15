package com.andrerinas.openheadunit.aap

import android.os.Build

object ActivityLaunchPolicy {

    enum class LaunchStrategy { DIRECT, OVERLAY, NOTIFICATION }

    /**
     * Chooses the safest activity-start strategy for the given API level.
     *
     * On Android 10+ (API 29+), direct startActivity() from a background Service is
     * silently blocked by the OS. The overlay trampoline bypasses this if the
     * SYSTEM_ALERT_WINDOW permission is granted; otherwise a full-screen notification
     * is used as fallback.
     */
    fun chooseLaunchStrategy(apiLevel: Int, canDrawOverlays: Boolean, appVisible: Boolean = false): LaunchStrategy = when {
        apiLevel < Build.VERSION_CODES.Q -> LaunchStrategy.DIRECT
        // CarLink: an app with a visible activity may start activities from any of its processes
        // (Android's background-launch rules), so a session the driver started on CarLink's
        // screen opens the projection without "display over other apps".
        appVisible -> LaunchStrategy.DIRECT
        canDrawOverlays -> LaunchStrategy.OVERLAY
        else -> LaunchStrategy.NOTIFICATION
    }

    /** CarLink: which connection state asked [AapService] to open the projection. */
    enum class LaunchSource { CONNECTED, HANDSHAKE_COMPLETE }

    /**
     * CarLink: whether [AapService] opens the projection for [source].
     *
     * Connected opens it early so its surface is ready; HandshakeComplete only repeats that in case
     * the first launch did not bring the screen up. On a projection already in front the repeat
     * just re-delivers the intent, and the screen flickers (onPause, onNewIntent, onResume within
     * half a second, car log 2026-12-15), so it is skipped then and kept otherwise.
     */
    fun shouldLaunch(source: LaunchSource, projectionInFront: Boolean): Boolean =
        !(source == LaunchSource.HANDSHAKE_COMPLETE && projectionInFront)
}

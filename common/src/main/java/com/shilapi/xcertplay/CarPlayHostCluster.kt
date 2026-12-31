package com.shilapi.xcertplay

import android.os.Handler
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.orchestration.CarPlayController

/**
 * The CarPlay instrument-cluster stream (111) is only copied to the centre-screen map card and
 * to launcher maps (see MapMirrors). Lite has no instrument-cluster display of its own, so no
 * cluster surface is attached here.
 */
internal class CarPlayHostCluster(
    private val host: CarPlayHostActivity,
    private val currentController: () -> CarPlayController?,
    private val currentSink: () -> AndroidMediaSink?,
    private val streamActive: () -> Boolean,
    private val physicalStream: () -> Boolean,
    private val adbConfigured: () -> Boolean,
    private val nightMode: () -> Boolean,
    private val appendLog: (String) -> Unit,
    private val reconnectAfterLoss: (String) -> Unit,
) {
    fun register(mainHandler: Handler) = Unit

    fun syncMonitor() = Unit

    fun resume() = Unit

    fun stopListening() = Unit

    fun attachTo(renderer: AndroidMediaSink?) = Unit

    fun setStreamActive(active: Boolean) = Unit

    fun applyClusterTurnOverlay() = Unit

    fun dismissClusterPresentation() {
        currentController()?.setDashboardMapOutputVisible(false)
    }

    fun updateClusterMapShown() {
        currentController()?.setDashboardMapOutputVisible(false)
    }

    companion object {
        const val SCREEN_TYPE_ALT = 111
    }
}

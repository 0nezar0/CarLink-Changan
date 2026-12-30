package com.carlink.legacy.car

import android.app.Activity
import com.andrerinas.openheadunit.aap.AapProjectionActivity

/** The projection the driver looks at: told by the floating panel's lifecycle callbacks, read by the car's bars. */
object ProjectionFront {
    private var activity: Activity? = null
    internal var listener: (() -> Unit)? = null

    val showing: Boolean get() = activity != null
    val androidAuto: Boolean get() = activity is AapProjectionActivity

    fun resumed(projection: Activity) {
        activity = projection
        changed(projection)
    }

    fun paused(projection: Activity) {
        if (activity !== projection) return
        activity = null
        changed(projection)
    }

    private fun changed(projection: Activity) {
        listener?.invoke()
        // Without the accessibility service CarLink knows only about its own projections.
        if (!CarBarService.running) CarStatusBar.inFront(projection, projection.packageName.takeIf { showing })
    }
}

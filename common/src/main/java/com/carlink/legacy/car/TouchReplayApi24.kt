package com.carlink.legacy.car

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Hands a touch the closed edge strip received to the app below it. Android 7 and later only, and apart
 * so that older versions never load it.
 */
@RequiresApi(24)
internal object TouchReplayApi24 {
    private const val END_MS = 10L

    val maxDuration: Long get() = GestureDescription.getMaxGestureDuration()

    fun dispatch(service: AccessibilityService, plan: ReplayPlan, done: () -> Unit) {
        val first = plan.segments.first()
        if (Build.VERSION.SDK_INT >= 26 && plan.segments.size > 1) {
            HoldAndMoveApi26.dispatch(service, first, plan.segments[1], done)
            return
        }
        send(service, GestureDescription.StrokeDescription(path(first.points), 0, first.durationMillis.coerceAtLeast(1L)), done, done)
    }

    private fun send(service: AccessibilityService, stroke: GestureDescription.StrokeDescription, completed: () -> Unit, failed: () -> Unit) {
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gesture: GestureDescription?) = completed()
            override fun onCancelled(gesture: GestureDescription?) = failed()
        }
        val sent = runCatching {
            service.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), callback, null)
        }.getOrDefault(false)
        if (!sent) failed()
    }

    private fun path(points: List<TouchPoint>): Path = Path().apply {
        val xy = NavigationBarReplay.pathPoints(points)
        moveTo(xy[0].first.coerceAtLeast(0f), xy[0].second.coerceAtLeast(0f))
        for (i in 1 until xy.size) lineTo(xy[i].first.coerceAtLeast(0f), xy[i].second.coerceAtLeast(0f))
    }

    /** A rest, then a move, as one touch: Android 8 can continue a stroke. */
    @RequiresApi(26)
    private object HoldAndMoveApi26 {
        fun dispatch(service: AccessibilityService, hold: ReplaySegment, move: ReplaySegment, done: () -> Unit) {
            val down = GestureDescription.StrokeDescription(path(hold.points), 0, hold.durationMillis.coerceAtLeast(1L), true)
            send(service, down, failed = done, completed = {
                send(service, down.continueStroke(path(move.points), 0, move.durationMillis.coerceAtLeast(1L), false), done, failed = {
                    // No finger may stay down on the app below.
                    send(service, down.continueStroke(path(listOf(hold.points.first())), 0, END_MS, false), done, done)
                })
            })
        }
    }
}

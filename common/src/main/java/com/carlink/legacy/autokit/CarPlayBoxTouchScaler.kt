// Adapted from Open Headunit (AGPL-3.0), upstream commit 2b223f12fedef6498996c09b33b2d2bf1cc87739.
// See docs/AUTOKIT_TRIAL.md and docs/licenses/Open-Headunit-AGPL-3.0.txt.
package com.carlink.legacy.autokit

/** Scales a touch in box video pixels to the box's 0..10000 range on each axis. */
object CarPlayBoxTouchScaler {

    const val ACTION_DOWN = 14
    const val ACTION_MOVE = 15
    const val ACTION_UP = 16
    const val RANGE = 10000

    class BoxTouch(val x: Int, val y: Int)

    fun scale(x: Float, y: Float, videoWidth: Int, videoHeight: Int): BoxTouch {
        val w = videoWidth.coerceAtLeast(1)
        val h = videoHeight.coerceAtLeast(1)
        return BoxTouch(
            x = (x.toLong() * RANGE / w).toInt().coerceIn(0, RANGE),
            y = (y.toLong() * RANGE / h).toInt().coerceIn(0, RANGE),
        )
    }
}

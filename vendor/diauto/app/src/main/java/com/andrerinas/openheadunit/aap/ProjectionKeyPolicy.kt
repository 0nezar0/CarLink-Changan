package com.andrerinas.openheadunit.aap

import android.view.KeyEvent

object ProjectionKeyPolicy {

    /** CarLink: shared Back down/up pair used by the projection and navigation bar. */
    fun backKeyEvents(): List<Pair<Int, Boolean>> = listOf(
        KeyEvent.KEYCODE_BACK to true,
        KeyEvent.KEYCODE_BACK to false,
    )

    fun shouldRouteBackKeyToProjection(actionToPhysicalKeyCode: Map<Int, Int>, keyCode: Int): Boolean {
        return keyCode == KeyEvent.KEYCODE_BACK &&
                actionToPhysicalKeyCode.containsValue(KeyEvent.KEYCODE_BACK)
    }

    /** Keep the learned hardware/system Back rule; the navigation bar has a separate route. */
    fun shouldRouteBackActionToProjection(transportStarted: Boolean, actionToPhysicalKeyCode: Map<Int, Int>): Boolean =
        transportStarted && shouldRouteBackKeyToProjection(actionToPhysicalKeyCode, KeyEvent.KEYCODE_BACK)
}

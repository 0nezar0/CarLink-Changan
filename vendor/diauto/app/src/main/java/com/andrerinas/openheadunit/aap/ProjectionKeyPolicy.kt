package com.andrerinas.openheadunit.aap

import android.view.KeyEvent

object ProjectionKeyPolicy {

    fun shouldRouteBackKeyToProjection(actionToPhysicalKeyCode: Map<Int, Int>, keyCode: Int): Boolean {
        return keyCode == KeyEvent.KEYCODE_BACK &&
                actionToPhysicalKeyCode.containsValue(KeyEvent.KEYCODE_BACK)
    }

    /** A Back action while Android Auto owns the screen belongs to the phone, including the bar. */
    fun shouldRouteBackActionToProjection(transportStarted: Boolean, actionToPhysicalKeyCode: Map<Int, Int>): Boolean =
        transportStarted || shouldRouteBackKeyToProjection(actionToPhysicalKeyCode, KeyEvent.KEYCODE_BACK)
}

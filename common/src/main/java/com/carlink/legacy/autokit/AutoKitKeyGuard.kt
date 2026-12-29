package com.carlink.legacy.autokit

/**
 * CarLink 10174: on the CS75 Plus one wheel press reached the box twice while the AutoKit screen was in
 * front, once from the car's key service (FceWheelKeys) and once from the screen's own key event (car log
 * 2026-12-21 07:39:30: two `TX key 87 -> command 204` 10 ms apart), so Next could skip two tracks.
 * The same command again within [SAME_PRESS_MS] is the same press and is not sent.
 */
class AutoKitKeyGuard(private val windowMs: Long = SAME_PRESS_MS) {
    private var last: Int? = null
    private var lastAt = 0L

    @Synchronized fun allow(command: Int, now: Long): Boolean {
        val same = command == last && now - lastAt in 0 until windowMs
        if (!same) { last = command; lastAt = now }
        return !same
    }

    companion object { const val SAME_PRESS_MS = 150L }
}

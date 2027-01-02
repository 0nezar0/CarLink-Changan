package com.carlink.legacy.connection

/**
 * Keeps USB priority for [ABSENT_GRACE_MS] (20 s) after a recognized USB box or phone was seen,
 * so Bluetooth auto-connect does not cut in while an adapter restarts (~13 s re-enumeration).
 * Unknown inventory (null) never creates a hold and never proves departure.
 */
class UsbPriorityHold {
    private var held = false
    private var absentSinceMs: Long? = null

    fun clear() {
        held = false
        absentSinceMs = null
    }

    fun update(present: Boolean?, nowMs: Long): Boolean {
        when (present) {
            true -> {
                held = true
                absentSinceMs = null
            }
            false -> if (held) {
                val since = absentSinceMs ?: nowMs.also { absentSinceMs = it }
                if (nowMs - since >= ABSENT_GRACE_MS) {
                    held = false
                    absentSinceMs = null
                }
            }
            null -> absentSinceMs = null
        }
        return held
    }

    companion object {
        const val ABSENT_GRACE_MS = 20_000L
    }
}

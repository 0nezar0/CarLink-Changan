package com.carlink.core.connection

/**
 * A recognized USB projection device owns automatic connection selection until it has
 * been continuously absent. A box can disappear for about 13 s while re-enumerating.
 * Unknown inventory never creates a hold and cannot prove that a previously seen device left.
 */
internal class UsbPriorityHold {
    private var held = false
    private var absentSinceMs: Long? = null

    fun clear() { held = false; absentSinceMs = null }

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

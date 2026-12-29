package com.carlink.legacy.autokit

/**
 * CarLink 10186: the iPhone refusing the box's CarPlay (box phase 13) again and again. Car logs 2026-12-21
 * and 2026-12-22 show it 6 to 14 times across box sessions, with nothing telling the driver what to do;
 * it ended once the iPhone forgot the box and paired it again (owner, 10185). From the third refusal
 * without a picture between, Home tells the driver to pair again. Process-wide, because each refusal can
 * end a box session. A picture (phase 8) clears it. Display only: nothing is sent to the box.
 */
object AutoKitRefusals {
    const val PHASE_REFUSED = 13
    const val PHASE_STREAMING = 8
    const val HINT_AFTER = 3

    private var count = 0
    private var hint = false

    /** The new hint state when [phase] changes it, otherwise null. */
    @Synchronized fun phase(phase: Int?): Boolean? {
        when (phase) {
            PHASE_REFUSED -> count++
            PHASE_STREAMING -> count = 0
            else -> return null
        }
        val now = count >= HINT_AFTER
        if (now == hint) return null
        hint = now
        return now
    }

    @Synchronized fun refusals(): Int = count
}

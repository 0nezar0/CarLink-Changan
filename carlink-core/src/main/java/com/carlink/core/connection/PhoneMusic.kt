package com.carlink.core.connection

/**
 * Whether the driver started music on the phone while the car's radio (or another player of its own)
 * keeps the sound ([FceWheelKeys]). Only then does CarLink ask the car for the sound.
 *
 * The phone's reports do not say who pressed play, so what a phone does by itself is left out: music
 * already playing when CarLink began to wait, music that starts within [OWN_START_MS] of that (phones
 * resume by themselves when they connect or after a call, and "Resume music after reconnecting"
 * presses play in that time too), and a break shorter than [BREAK_MS] (the next song). Pausing and
 * playing again always counts as the driver's start once those [OWN_START_MS] are over. When the driver chose
 * the radio in the middle of a session, only [LATE_REPORT_MS] are left out: nothing resumes by itself then.
 */
internal class PhoneMusic(private val clock: () -> Long) {
    private var playing = false
    private var stoppedAt = Long.MIN_VALUE / 2
    private var waitingSince: Long? = null
    private var ownStartMs = OWN_START_MS

    /** The driver started music since CarLink began to wait, and it still plays. */
    @get:Synchronized
    var driverStarted = false
        private set

    /** CarLink wants the sound and the car keeps it: from now on a start counts. */
    @Synchronized
    fun onWaiting(midSession: Boolean = false) {
        waitingSince = clock()
        ownStartMs = if (midSession) LATE_REPORT_MS else OWN_START_MS
        driverStarted = false
    }

    /** The phone's play state, at each report. True when this one is the driver starting music. */
    @Synchronized
    fun onPlaying(now: Boolean): Boolean {
        if (now == playing) return false
        playing = now
        if (!now) {
            stoppedAt = clock()
            driverStarted = false
            return false
        }
        val since = waitingSince ?: return false
        driverStarted = clock() - since >= ownStartMs && clock() - stoppedAt >= BREAK_MS
        return driverStarted
    }

    /** The projection ended: nothing waits. The play state stays, as the engines report its end themselves. */
    @Synchronized
    fun onWaitOver() {
        waitingSince = null
        driverStarted = false
    }

    /** As new (tests). */
    @Synchronized
    fun reset() {
        onWaitOver()
        playing = false
        stoppedAt = Long.MIN_VALUE / 2
    }

    companion object {
        const val OWN_START_MS = 10_000L
        /** The phone's answer to a key pressed just before the radio came 4 s later (CS75 Plus, 2026-12-27). */
        const val LATE_REPORT_MS = 5_000L
        const val BREAK_MS = 1_500L
    }
}

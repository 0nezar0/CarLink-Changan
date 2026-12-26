package com.andrerinas.openheadunit.aap

/** CarLink: session-local proof of a granted protocol music focus request, not a USB identity. */
internal class AiBoxProtocolMediaFocus {
    private var generation = 0L
    private var media = false
    private var granted = false
    private var callbackGain: Boolean? = null

    @Synchronized fun begin(mediaGain: Boolean): Long {
        generation++
        media = mediaGain
        granted = false
        callbackGain = null
        return generation
    }
    @Synchronized fun result(token: Long, success: Boolean) {
        if (token == generation) granted = success && media
    }
    @Synchronized fun changed(token: Long, gain: Boolean) {
        if (token == generation) callbackGain = gain
    }
    @Synchronized fun held(): Boolean = media && granted && callbackGain != false
    @Synchronized fun reset() {
        begin(false)
    }
}

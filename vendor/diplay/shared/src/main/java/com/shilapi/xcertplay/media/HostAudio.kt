package com.shilapi.xcertplay.media

/**
 * CarLink: new file. Audio hooks a host app sets; standalone DiPlay leaves them unset and plays and
 * records exactly as upstream.
 */
object HostAudio {
    /**
     * Scales played PCM in place before it is written to the track. The first argument is the
     * stream's own channel (`AudioChannel` name: MEDIA, PHONE, ASSISTANT, NAVIGATION), also when a
     * call plays as media.
     */
    @Volatile
    @JvmStatic
    var playbackPcm: ((channel: String, data: ByteArray, offset: Int, length: Int) -> Unit)? = null

    /** Scales each microphone frame in place before it is encoded and sent to the iPhone. */
    @Volatile
    @JvmStatic
    var microphonePcm: ((data: ByteArray, offset: Int, length: Int) -> Unit)? = null

    /** CarLink: allocates a per-stream fixed gain for a confirmed AI Box (0 dB produces null). */
    @Volatile
    var aiBoxPcmGain: ((Int) -> ((ByteArray, Int, Int) -> Unit)?)? = null

    // CarLink: a neutral box call must not fall back to direct gain. Other output streams keep the
    // existing gain; microphone isolation is identical. The gain function is constructed once per stream.
    internal fun applySessionPlayback(channel: String, boxDb: Int?, boxGain: ((ByteArray, Int, Int) -> Unit)?, data: ByteArray, offset: Int, length: Int) {
        if (channel == "PHONE" && boxDb != null) boxGain?.invoke(data, offset, length)
        else playbackPcm?.invoke(channel, data, offset, length)
    }

    internal fun applySessionMicrophone(boxDb: Int?, boxGain: ((ByteArray, Int, Int) -> Unit)?, data: ByteArray, offset: Int, length: Int) {
        if (boxDb != null) boxGain?.invoke(data, offset, length)
        else microphonePcm?.invoke(data, offset, length)
    }

    /** Plays CarPlay calls as media (the path a BYD with its Bluetooth suspended already uses). */
    @Volatile
    @JvmStatic
    var callsAsMedia: Boolean = false

    /**
     * Legacy stream types by `AudioChannel` name, used where DiPlay's own stream choice is automatic (0).
     * Joying/QZD CarService sorts sources by stream type (CarLink).
     */
    @Volatile
    @JvmStatic
    var legacyStreamTypes: Map<String, Int> = emptyMap()

    /** Lowers CarPlay's own music while the iPhone ducks audio for a navigation prompt (CarLink #83). */
    @Volatile
    @JvmStatic
    var duckMediaForPrompts: Boolean = false
}

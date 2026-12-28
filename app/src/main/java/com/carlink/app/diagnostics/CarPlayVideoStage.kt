package com.carlink.app.diagnostics

/**
 * How far the main CarPlay picture got in one session, from DiPlay's own log lines:
 *  a: the screen stream was set up but no connection was accepted on its port,
 *  b: a connection was accepted but no codec config arrived,
 *  c: a codec config arrived but no encoded frame,
 *  d: an encoded frame arrived but no picture was shown.
 * Decoder failures are counted on their own and never read as "no frame".
 */
internal object CarPlayVideoStage {
    private const val MAIN = 110
    private val SCREEN_SET_UP = Regex("^airplay screen stream type=$MAIN dataPort=\\d+")
    private val ACCEPTED = Regex("^Video: screen port accepted a connection type=$MAIN\\b")
    private val CONFIG = Regex("^Video: codec config arrived codec=\\S+ type=$MAIN\\b")
    private val FRAME = Regex("^Video: first encoded frame arrived type=$MAIN\\b")
    private val DECODER_FAILED = Regex("^Video: decoder (?:configuration )?failed\\b")

    /** [texts] are one session's CarPlay lines, oldest first. */
    fun describe(texts: List<String>): String {
        var setUp = false
        var accepted = false
        var config = false
        var frame = false
        var rendered = false
        var decoderFailures = 0
        for (t in texts) {
            when {
                SCREEN_SET_UP.containsMatchIn(t) -> setUp = true
                ACCEPTED.containsMatchIn(t) -> accepted = true
                CONFIG.containsMatchIn(t) -> config = true
                FRAME.containsMatchIn(t) -> frame = true
                DECODER_FAILED.containsMatchIn(t) -> decoderFailures++
                t.startsWith("Video: first frame rendered") || "WIRELESS_TIMING first-frame" in t -> rendered = true
            }
        }
        val stage = when {
            rendered -> "picture shown"
            frame -> "d: an encoded frame arrived but no picture was shown"
            config -> "c: codec config arrived but no encoded frame"
            accepted -> "b: the screen port accepted a connection but no codec config arrived"
            setUp -> "a: no connection accepted on the screen port"
            else -> "no screen stream set up in this session"
        }
        return if (decoderFailures > 0) "$stage; decoder failures: $decoderFailures" else stage
    }
}

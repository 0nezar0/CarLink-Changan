package com.carlink.legacy.autokit

/** Audio channel IDs matching Open Headunit's routing contract. */
object AutoKitAudioChannel {
    const val ID_AUD = 3
    const val ID_AU1 = 4
    const val ID_AU2 = 5

    fun name(channel: Int): String = when (channel) {
        ID_AUD -> "MEDIA_AUDIO"
        ID_AU1 -> "SPEECH_AUDIO"
        ID_AU2 -> "SYSTEM_AUDIO"
        else -> "CHANNEL_$channel"
    }
}

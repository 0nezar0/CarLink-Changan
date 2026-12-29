package com.carlink.legacy.autokit

/** Audio channel IDs matching Open Headunit's routing contract. */
object AutoKitAudioChannel {
    const val MEDIA_AUDIO = 3
    const val SPEECH_AUDIO = 4
    const val SYSTEM_AUDIO = 5

    fun name(channel: Int): String = when (channel) {
        MEDIA_AUDIO -> "MEDIA_AUDIO"
        SPEECH_AUDIO -> "SPEECH_AUDIO"
        SYSTEM_AUDIO -> "SYSTEM_AUDIO"
        else -> "CHANNEL_$channel"
    }
}

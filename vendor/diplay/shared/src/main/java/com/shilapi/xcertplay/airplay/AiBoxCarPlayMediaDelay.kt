package com.shilapi.xcertplay.airplay

import android.content.Context
import android.hardware.usb.UsbDevice
import com.shilapi.xcertplay.transport.IphoneUsbMatcher

/** CarLink: private, opt-in CarPlay media jitter buffer for confirmed AI Box sessions. */
object AiBoxCarPlayMediaDelay {
    const val INHERIT = 0
    val CHOICES = listOf(INHERIT, 100, 300, 500)
    private const val PREFS = "carlink_aibox_carplay_delay"
    private const val KEY = "media_buffer_millis"

    fun read(context: Context): Int = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, INHERIT)
    }.getOrDefault(INHERIT).takeIf { it in CHOICES } ?: INHERIT

    fun write(context: Context, millis: Int) {
        if (millis !in CHOICES) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, millis).apply()
    }

    /** Only the actual selected device counts. Never infer from a USB inventory or Apple VID. */
    fun forSelectedDevice(context: Context, device: UsbDevice, wired: Boolean): Int? =
        if (wired && AiBoxVideoProfile.aiBoxEnabled(context) && IphoneUsbMatcher.isExperimentalAiBox(device))
            read(context).takeUnless { it == INHERIT }
        else null
}

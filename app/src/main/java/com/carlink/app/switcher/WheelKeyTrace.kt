package com.carlink.app.switcher

import android.view.KeyEvent

/**
 * Every hardware key the stereo hands to Android, as [FceBarAccessibilityService] sees it before any
 * app does (v2.0.16). Watch only: the service never consumes a key. With sound through CarLink, a
 * CS75 sent Next to CarPlay as a stop and Android Auto saw no wheel key at all (2026-12-10); these
 * lines show what the car sent, to which app in front, and whether music was playing then.
 */
object WheelKeyTrace {
    /** The system log tag; the full log's key section reads it ([com.carlink.app.diagnostics.ConnectionLog.KEY_TAGS]). */
    const val TAG = "CarLink-WheelKeys"

    /** The tag in CarLink's own event log, which the full log carries for hours (the system log on a CS75: about two minutes). */
    const val EVENT_TAG = "Keys"

    /**
     * One line: "key KEYCODE_MEDIA_NEXT down repeat=0 scan=163 device=3 (fce-keys) source=0x101 front=com.x music=true".
     * Plain values, so it is testable without Android.
     */
    fun describe(
        keyName: String,
        down: Boolean,
        repeat: Int,
        scanCode: Int,
        deviceId: Int,
        deviceName: String?,
        source: Int,
        front: String?,
        musicActive: Boolean?,
    ): String = buildString {
        append("key ").append(keyName).append(if (down) " down" else " up")
        append(" repeat=").append(repeat)
        append(" scan=").append(scanCode)
        append(" device=").append(deviceId)
        if (!deviceName.isNullOrBlank()) append(" (").append(deviceName).append(')')
        append(" source=0x").append(Integer.toHexString(source))
        append(" front=").append(front ?: "?")
        append(" music=").append(musicActive?.toString() ?: "?")
    }

    /** CarLink's log keeps a press and its release, not the repeats of a held key. */
    fun kept(repeat: Int): Boolean = repeat == 0

    /** Down and up only: Android sends nothing else for a key on a head unit, but a multiple event is not a press. */
    fun traced(action: Int): Boolean = action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP
}

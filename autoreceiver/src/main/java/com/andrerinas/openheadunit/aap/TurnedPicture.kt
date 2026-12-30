// CarLink
package com.andrerinas.openheadunit.aap

/** Whether the running picture and the screen are turned the same way. */
object TurnedPicture {
    /** What differs, for the log and to report it once; null when they agree or no size is known yet. */
    fun mismatch(videoWidth: Int, videoHeight: Int, screenLandscape: Boolean): String? {
        if (videoWidth <= 0 || videoHeight <= 0 || videoWidth == videoHeight) return null
        if ((videoWidth > videoHeight) == screenLandscape) return null
        return "picture=${videoWidth}x$videoHeight;screen=${if (screenLandscape) "landscape" else "portrait"}"
    }
}

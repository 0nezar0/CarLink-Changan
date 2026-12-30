package com.carlink.legacy.connection

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.host.R

/**
 * Lite mode for a slow head unit, as in modern CarLink: the picture is drawn straight to the screen and
 * CarLink's own effects stay simple. Automatic's picture is already 30 frames a second here, and the
 * sharpness is never lowered. It shapes the Automatic picture only.
 *
 * "Automatic" turns it on from the connection after a video decoder was seen falling behind. The
 * running one is left alone: a change there costs a black screen, worse than the stutter.
 */
object LiteMode {
    private const val CARPLAY_STALLS = 2
    private const val CARPLAY_WINDOW_MILLIS = 3 * 60_000L

    fun active(mode: String, engaged: Boolean, picture: String): Boolean = picture == LegacySettingsPrefs.PICTURE_AUTO &&
        (mode == LegacySettingsPrefs.LITE_ON || mode == LegacySettingsPrefs.LITE_AUTO && engaged)

    fun inEffect(c: Context): Boolean =
        active(LegacySettingsPrefs.liteMode(c), LegacySettingsPrefs.liteEngaged(c), LegacySettingsPrefs.picture(c))

    private val stalls = ArrayDeque<Long>()

    /** Counts a CarPlay stall; true once two fell within three minutes. */
    @Synchronized
    internal fun carPlayStall(now: Long): Boolean {
        stalls.addLast(now)
        while (now - stalls.first() > CARPLAY_WINDOW_MILLIS) stalls.removeFirst()
        return stalls.size >= CARPLAY_STALLS
    }

    /** Both engines tell when their decoder falls behind; called once for the process. */
    fun install(context: Context) {
        val app = context.applicationContext
        com.shilapi.xcertplay.media.CarLinkVideoStrain.listener = {
            if (carPlayStall(SystemClock.elapsedRealtime())) engage(app, "CarPlay")
        }
        com.andrerinas.openheadunit.decoder.VideoDecoder.onStrain = { engage(app, "Android Auto") }
    }

    internal fun engage(c: Context, engine: String) {
        if (LegacySettingsPrefs.liteMode(c) != LegacySettingsPrefs.LITE_AUTO || LegacySettingsPrefs.liteEngaged(c) ||
            LegacySettingsPrefs.picture(c) != LegacySettingsPrefs.PICTURE_AUTO) return
        LegacySettingsPrefs.setLiteEngaged(c)
        LegacyBoxLog.add("Connect", "$engine video decoder fell behind; Lite mode on from the next connection")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(c, c.getString(R.string.carlink_settings_lite_mode) + ": " +
                c.getString(R.string.carlink_settings_lite_mode_engaged), Toast.LENGTH_LONG).show()
        }
    }
}

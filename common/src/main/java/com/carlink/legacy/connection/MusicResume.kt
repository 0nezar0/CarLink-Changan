package com.carlink.legacy.connection

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.PhoneMusic
import com.andrerinas.openheadunit.connection.CommManager.ConnectionState
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.media.CarLinkPhoneMusic

/** Presses play on the phone after a reconnect or its assistant, as modern CarLink does. Both are off by default. */
object MusicResume {
    private const val TAG = "CarLink-Music"
    private val main = Handler(Looper.getMainLooper())
    private var carPlay: ResumeMusic? = null
    private var androidAuto: ResumeMusic? = null
    private val voice = VoiceResume { SystemClock.elapsedRealtime() }
    private var app: Context? = null
    private var shownSession: Any? = null

    /** Called once for the process. */
    fun install(context: Context) {
        val c = context.applicationContext
        app = c
        val iphone = ResumeMusic(c.getSharedPreferences("carlink_resume_music", Context.MODE_PRIVATE), "carplay_playing")
        carPlay = iphone
        CarLinkPhoneMusic.listener = { playing ->
            if (playing == null) iphone.onSessionEnded() else iphone.onPhonePlaying(playing)
        }
        val phone = ResumeMusic(c.getSharedPreferences("carlink_resume_music_aa", Context.MODE_PRIVATE), "aa_playing")
        androidAuto = phone
        PhoneMusic.playing = { playing ->
            phone.onPhonePlaying(playing)
            voice.onPhonePlaying(playing)
        }
        PhoneMusic.firstPicture = {
            phone.scheduleAfterFirstPicture(LegacySettingsPrefs.resumeMusic(c), { pressAndroidAuto(c) }, TAG)
        }
        PhoneMusic.voice = { started ->
            voice.onVoice(started)?.let { token ->
                main.postDelayed({
                    if (voice.check(token) && playsAfterAssistant(c) && !inCall(c)) {
                        Log.i(TAG, "the music was playing before the voice assistant; play sent=${pressAndroidAuto(c)}")
                    }
                }, VoiceResume.RESUME_DELAY_MS)
            }
        }
    }

    /** The CarPlay engine drew a picture of [session]; only its first one counts. */
    @JvmStatic fun carPlayPicture(session: Any, press: () -> Boolean) {
        val c = app ?: return
        if (shownSession === session) return
        shownSession = session
        carPlay?.scheduleAfterFirstPicture(LegacySettingsPrefs.resumeMusic(c), press, TAG)
    }

    /** The Android Auto link is gone. */
    fun androidAutoEnded() {
        androidAuto?.onSessionEnded()
        voice.onSessionEnded()
    }

    /** Only when the driver switched it on ("pause the music" would be undone too) and hears the music through CarLink. */
    internal fun playsAfterAssistant(c: Context): Boolean =
        LegacySettingsPrefs.resumeAfterAssistant(c) && !LegacySettingsPrefs.soundThroughCarBluetooth(c)

    /** A call holds the car's audio: music is not started then. */
    private fun inCall(c: Context): Boolean =
        (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode != AudioManager.MODE_NORMAL

    /** An explicit play key, straight to the phone: not a wheel key, so no keymap, Bluetooth routing or debounce. */
    private fun pressAndroidAuto(c: Context): Boolean {
        val comm = App.provide(c).commManager
        if (comm.connectionState.value !is ConnectionState.TransportStarted) return false
        comm.send(KeyEvent.KEYCODE_MEDIA_PLAY, true)
        comm.send(KeyEvent.KEYCODE_MEDIA_PLAY, false)
        return true
    }
}

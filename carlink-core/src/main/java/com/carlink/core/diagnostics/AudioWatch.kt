package com.carlink.core.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.HandlerThread

/**
 * Who plays sound on the head unit while a projection is connected, as [EventLog] lines tagged
 * "Audio". Watch only: nothing here takes audio focus or changes a stream.
 *
 * Why: on a CS75 (2026-12-10) the steering wheel's Next never reaches Android as a key; the car
 * sends it to the phone over Bluetooth itself. With CarPlay sound through CarLink the song then
 * stops. The likely cause is the car's own Bluetooth music taking the sound back from CarLink when
 * the phone starts the next song. These lines show, second by second, how many players were
 * playing media (CarLink's and the car's alike: Android hides which app a player belongs to),
 * and any Bluetooth music playing-state change the car announces through Android.
 */
object AudioWatch {
    const val TAG = "Audio"

    /** Android's (hidden) A2DP sink and AVRCP controller broadcasts; a car with its own Bluetooth stack may send none. */
    val BLUETOOTH_ACTIONS = listOf(
        "android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED",
        "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT",
    )

    /** One active player, as an app without system rights sees it. */
    data class Player(val usage: Int, val contentType: Int)

    /**
     * "playing: media x2, speech x1" or "playing: nothing"; players grouped by what they play, in a fixed
     * order, so the same set always reads the same.
     */
    fun describe(players: List<Player>): String {
        if (players.isEmpty()) return "playing: nothing"
        val counts = players.groupingBy { usageName(it.usage) }.eachCount()
        return "playing: " + counts.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} x${it.value}" }
    }

    fun usageName(usage: Int): String = when (usage) {
        AudioAttributes.USAGE_MEDIA -> "media"
        AudioAttributes.USAGE_GAME -> "game"
        AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> "navigation"
        AudioAttributes.USAGE_ASSISTANT -> "assistant"
        AudioAttributes.USAGE_VOICE_COMMUNICATION -> "call"
        AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING -> "call-signal"
        AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> "ringtone"
        AudioAttributes.USAGE_ALARM -> "alarm"
        AudioAttributes.USAGE_ASSISTANCE_SONIFICATION -> "system-sound"
        AudioAttributes.USAGE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_EVENT -> "notification"
        AudioAttributes.USAGE_UNKNOWN -> "unknown"
        else -> "usage$usage"
    }

    /** A Bluetooth broadcast as one line: the action's last word and the state numbers it carries. */
    fun describeBluetooth(action: String, state: Int?, previous: Int?): String {
        val name = action.substringAfter("profile.action.").lowercase().replace('_', '-')
        val profile = when {
            action.contains("a2dp-sink") -> "a2dp-sink"
            action.contains("avrcp-controller") -> "avrcp"
            else -> "bt"
        }
        return buildString {
            append("bluetooth ").append(profile).append(' ').append(name)
            if (state != null) append(" state=").append(state)
            if (previous != null) append(" from=").append(previous)
        }
    }

    private val lock = Any()
    private var thread: HandlerThread? = null
    private var audio: AudioManager? = null
    private var callback: Any? = null
    private var receiver: BroadcastReceiver? = null
    private var app: Context? = null
    private var last: String? = null

    /** A projection connected: start watching. [what] names it in the first line. Android 8+ (the player list). */
    fun start(context: Context, what: String) {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        runCatching {
            synchronized(lock) {
                stopLocked()
                val ctx = context.applicationContext
                val t = HandlerThread("carlink-audio-watch", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
                val handler = Handler(t.looper)
                val am = ctx.getSystemService(AudioManager::class.java) ?: run { t.quitSafely(); return }
                thread = t
                audio = am
                app = ctx
                last = null
                val cb = object : AudioManager.AudioPlaybackCallback() {
                    override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                        report(configs.orEmpty())
                    }
                }
                am.registerAudioPlaybackCallback(cb, handler)
                callback = cb
                val r = object : BroadcastReceiver() {
                    override fun onReceive(c: Context?, intent: Intent?) {
                        val action = intent?.action ?: return
                        val state = intent.getIntExtra("android.bluetooth.profile.extra.STATE", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }
                        val previous = intent.getIntExtra("android.bluetooth.profile.extra.PREVIOUS_STATE", Int.MIN_VALUE)
                            .takeIf { it != Int.MIN_VALUE }
                        EventLog.add(TAG, describeBluetooth(action, state, previous))
                    }
                }
                // Sent by the Bluetooth stack, another app: exported, as the other Bluetooth receivers in CarLink.
                androidx.core.content.ContextCompat.registerReceiver(ctx, r, IntentFilter().apply { BLUETOOTH_ACTIONS.forEach(::addAction) },
                    null, handler, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
                receiver = r
                EventLog.add(TAG, "$what: watching who plays sound (watch only)")
                handler.post { report(am.activePlaybackConfigurations) }
            }
        }
    }

    /** The projection left Connected. */
    fun stop() {
        runCatching { synchronized(lock) { stopLocked() } }
    }

    @androidx.annotation.RequiresApi(26)
    private fun report(configs: List<AudioPlaybackConfiguration>) {
        val line = runCatching { describe(configs.map { Player(it.audioAttributes.usage, it.audioAttributes.contentType) }) }
            .getOrNull() ?: return
        // The callback also fires when a player's volume or device changes; only a different set of players is news.
        if (line == last) return
        last = line
        EventLog.add(TAG, line)
    }

    private fun stopLocked() {
        if (android.os.Build.VERSION.SDK_INT >= 26) (callback as? AudioManager.AudioPlaybackCallback)?.let { cb -> runCatching { audio?.unregisterAudioPlaybackCallback(cb) } }
        receiver?.let { r -> runCatching { app?.unregisterReceiver(r) } }
        thread?.quitSafely()
        callback = null
        receiver = null
        audio = null
        app = null
        thread = null
        last = null
    }
}

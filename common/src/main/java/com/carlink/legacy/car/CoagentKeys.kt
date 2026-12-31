package com.carlink.legacy.car

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.carlink.legacy.autokit.LegacyBoxLog

/**
 * The wheel keys on Changan units with Coagent (ChinaTSP) firmware, the CS75 Plus 2020 among them. The
 * firmware keeps the keys from Android and sends them as the broadcast `KEY_CHANGED` (`Key_code` PRE or NEXT,
 * `Key_state` DOWN or UP), as modern CarLink's CoagentUnit reads it. While a projection runs, [send] gets
 * each press; the other firmware broadcasts, and names nothing maps, are only written to the log.
 */
internal object CoagentKeys {
    const val KEY_ACTION = "com.coagent.intent.action.KEY_CHANGED"
    private const val TAG = "Keys"

    private val WATCHED = listOf(
        "com.coagent.intent.action.KEY_CHANGED_TEST_MODE",
        "android.intent.action.C3_HARDKEY",
        "com.okl.android.MCU_KEY_IND_ACTION",
        "com.adayo.android.MCU_KEY_IND_ACTION",
        "com.nwd.action.ACTION_KEY_VALUE",
        "com.spd.system.key",
        "IKeyClick.KEY_CLICK",
    )
    private const val HELD_MILLIS = 300L
    private const val MAX_EXTRAS = 8
    private val plainText = Regex("[A-Za-z0-9_.-]{1,24}")

    private var thread: HandlerThread? = null
    private var receiver: BroadcastReceiver? = null
    private var app: Context? = null

    /**
     * The key for a Coagent name: Previous, Next, and the voice-assist key (VR) for the wheels that
     * have one, as modern CarLink's CoagentUnit maps it. Everything else is left to the car: the
     * OK/centre key (which arrives as PLAY_PAUSE) so it still chooses on the car's own screen without
     * pausing the projection, and Mute and volume so the car still mutes and sets its own volume. No
     * play/pause is sent, and a wheel with no voice-assist key never sends VR, so nothing fires for it.
     */
    fun mediaKey(code: String?): Int? = when (code?.trim()?.uppercase(java.util.Locale.US)) {
        "PRE", "PREV", "PREVIOUS" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
        "VR" -> KeyEvent.KEYCODE_VOICE_ASSIST
        else -> null
    }

    /** One press per key: a held key repeats its DOWN, and only the first one counts. */
    class Presses(private val clock: () -> Long) {
        private var last = 0
        private var at = Long.MIN_VALUE / 2

        fun take(code: String?, state: String?): Int? {
            val key = mediaKey(code) ?: return null
            if (state?.trim().equals("UP", ignoreCase = true)) { last = 0; return null }
            if (!state?.trim().equals("DOWN", ignoreCase = true)) return null
            val now = clock()
            val held = key == last && now - at < HELD_MILLIS
            last = key
            at = now
            return key.takeIf { !held }
        }
    }

    /** Numbers and short plain words are shown, anything else only by its type: no free text reaches the log. */
    fun describe(action: String, extras: Map<String, Any?>): String = "key $action" +
        extras.keys.sorted().take(MAX_EXTRAS).joinToString("") { name ->
            val value = extras[name]
            " $name=" + when {
                value == null || value is Number || value is Boolean -> value.toString()
                value is String && plainText.matches(value) -> value
                value is String -> "<text>"
                else -> "<${value.javaClass.simpleName}>"
            }
        }

    /** A projection connected; [send] presses the key there and says whether it went out. */
    @Synchronized fun start(context: Context, send: (Int) -> Boolean) {
        stop()
        val c = context.applicationContext
        val presses = Presses(SystemClock::elapsedRealtime)
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                runCatching {
                    val action = intent.action ?: return
                    @Suppress("DEPRECATION")
                    val extras = intent.extras?.let { b -> b.keySet().associateWith { b.get(it) } }.orEmpty()
                    LegacyBoxLog.add(TAG, describe(action, extras))
                    if (action != KEY_ACTION) return
                    val key = presses.take(extras["Key_code"]?.toString(), extras["Key_state"]?.toString()) ?: return
                    LegacyBoxLog.add(TAG, "wheel key $key sent=${send(key)}")
                }
            }
        }
        val t = HandlerThread("carlink-coagent-keys").apply { start() }
        runCatching {
            val filter = IntentFilter(KEY_ACTION).apply { WATCHED.forEach(::addAction) }
            // Sent by the firmware, another app: exported.
            ContextCompat.registerReceiver(c, r, filter, null, Handler(t.looper), ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { t.quit(); return }
        thread = t
        receiver = r
        app = c
    }

    @Synchronized fun stop() {
        receiver?.let { r -> runCatching { app?.unregisterReceiver(r) } }
        thread?.quit()
        receiver = null
        thread = null
        app = null
    }
}

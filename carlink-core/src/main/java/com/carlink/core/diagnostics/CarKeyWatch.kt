package com.carlink.core.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread

/**
 * Wheel-key broadcasts from the head unit's own firmware while a projection is connected, as
 * [EventLog] lines tagged "Keys". Watch only: nothing here consumes, aborts or answers a broadcast.
 *
 * Why: on a CS75 Plus 2023 the wheel's Next never reaches Android as a KeyEvent (2026-12-10), and
 * with CarPlay sound through CarLink the car's Bluetooth music then takes the sound and the song
 * stops. 75Play (CS75 Plus 2020, Coagent firmware) avoids that by taking the firmware's
 * `com.coagent.intent.action.KEY_CHANGED` broadcast in the firmware's key-test mode. These lines
 * show whether this screen sends such a broadcast at all, and with which key names. The actions are
 * the ones 75Play learns wheel keys from.
 */
object CarKeyWatch {
    const val TAG = "Keys"

    val ACTIONS = listOf(
        "com.coagent.intent.action.KEY_CHANGED",
        "com.coagent.intent.action.KEY_CHANGED_TEST_MODE",
        "android.intent.action.C3_HARDKEY",
        "com.okl.android.MCU_KEY_IND_ACTION",
        "com.adayo.android.MCU_KEY_IND_ACTION",
        "com.nwd.action.ACTION_KEY_VALUE",
        "com.spd.system.key",
        "IKeyClick.KEY_CLICK",
    )

    private const val MAX_EXTRAS = 8
    private const val MAX_TEXT = 24
    private val plainText = Regex("[A-Za-z0-9_.-]+")

    /**
     * One broadcast as "key com.coagent.intent.action.KEY_CHANGED Key_code=NEXT Key_state=DOWN".
     * Numbers, true/false and short plain words are shown; anything else only by its type, so no
     * free text the firmware may add reaches the log.
     */
    fun describe(action: String, extras: Map<String, Any?>): String = buildString {
        append("key ").append(action)
        extras.keys.sorted().take(MAX_EXTRAS).forEach { key ->
            append(' ').append(key).append('=').append(value(extras[key]))
        }
        if (extras.size > MAX_EXTRAS) append(" +").append(extras.size - MAX_EXTRAS).append(" more")
    }

    fun value(value: Any?): String = when (value) {
        null -> "null"
        is Number, is Boolean -> value.toString()
        is String -> if (value.length <= MAX_TEXT && plainText.matches(value)) value else "<text>"
        else -> "<${value.javaClass.simpleName}>"
    }

    private val lock = Any()
    private var thread: HandlerThread? = null
    private var receiver: BroadcastReceiver? = null
    private var app: Context? = null

    /** A projection connected: start watching. [what] names it in the first line. */
    fun start(context: Context, what: String) {
        runCatching {
            synchronized(lock) {
                stopLocked()
                val ctx = context.applicationContext
                val t = HandlerThread("carlink-key-watch", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
                val r = object : BroadcastReceiver() {
                    override fun onReceive(c: Context?, intent: Intent?) {
                        val action = intent?.action ?: return
                        val extras = runCatching {
                            intent.extras?.let { b -> b.keySet().associateWith { @Suppress("DEPRECATION") b.get(it) } }
                        }.getOrNull().orEmpty()
                        EventLog.add(TAG, describe(action, extras))
                    }
                }
                // Sent by the firmware, another app: exported.
                androidx.core.content.ContextCompat.registerReceiver(ctx, r, IntentFilter().apply { ACTIONS.forEach(::addAction) },
                    null, Handler(t.looper), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
                thread = t
                receiver = r
                app = ctx
                val coagent = com.carlink.core.settings.CoagentUnit.present(ctx)
                EventLog.add(TAG, "$what: watching the head unit's wheel-key broadcasts (watch only) coagent=$coagent")
                FceProbe.runOnce(ctx)
            }
        }
    }

    /** The projection left Connected. */
    fun stop() {
        runCatching { synchronized(lock) { stopLocked() } }
    }

    private fun stopLocked() {
        receiver?.let { r -> runCatching { app?.unregisterReceiver(r) } }
        thread?.quitSafely()
        receiver = null
        app = null
        thread = null
    }
}

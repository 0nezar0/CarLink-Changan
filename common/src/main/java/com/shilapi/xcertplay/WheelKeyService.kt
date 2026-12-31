package com.shilapi.xcertplay

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.atomic.AtomicBoolean
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb

/** CarLink: optional steering-wheel key that opens Siri while CarPlay is connected. Every other key passes on unchanged. */
class WheelKeyService : AccessibilityService() {
    private val keys = WheelZoomKeys()
    private val siriKey = WheelSiriKey()
    private val handler = Handler(Looper.getMainLooper())
    private var learning: WheelZoomSettings.Role? = null
    private var learnt: ((WheelZoomSettings.Role, WheelKey) -> Unit)? = null
    private var learningCancelled: (() -> Unit)? = null
    private var learningRefused: ((WheelZoomSettings.Role) -> Unit)? = null
    private val endLearning = Runnable { clearLearning() }
    internal var session: () -> Any? = { CarPlayBackgroundSession.snapshot()?.controller?.activeAirPlaySessionToken() }
    internal var requestSiri: () -> Boolean = { CarPlayBackgroundSession.snapshot()?.controller?.requestSiri() == true }

    private val pollEligibility = object : Runnable {
        override fun run() {
            if (running !== this@WheelKeyService) return
            refreshEligibility()
            handler.postDelayed(this, ELIGIBILITY_POLL_MILLIS)
        }
    }

    override fun onServiceConnected() {
        running = this
        refreshEligibility()
        handler.removeCallbacks(pollEligibility)
        handler.postDelayed(pollEligibility, ELIGIBILITY_POLL_MILLIS)
        Log.i(TAG, "wheel key service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (running === this) running = null
        clearLearning()
        handler.removeCallbacks(pollEligibility)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (running === this) running = null
        clearLearning()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() { settingsChanged() }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        val physicalKey = PhysicalWheelKey(event.deviceId, event.keyCode, event.scanCode)
        if (keys.hasConsumedPress(physicalKey)) {
            refreshEligibility()
            val calling = inCall(this)
            if (calling) clearLearning()
            keys.onKey(null, down, event.repeatCount == 0, physicalKey = physicalKey)
            return true
        }
        val key = WheelKey.of(event)
        refreshEligibility()
        val calling = inCall(this)
        if (calling) clearLearning()
        val role = if (WheelZoomSettings.isSiriKey(this, key)) WheelZoomSettings.Role.SIRI else null
        val action = keys.onKey(
            role = role,
            down = down,
            firstPress = event.repeatCount == 0,
            physicalKey = physicalKey,
            onFirstPress = {
                learning?.let { role ->
                    val done = learnt
                    val refused = learningRefused
                    clearLearning(notify = false)
                    val taken = WheelZoomSettings.conflict(this, role, key)
                    if (taken != null) {
                        Log.i(TAG, "$role key $key refused: it is the $taken key")
                        refused?.invoke(taken)
                    } else {
                        WheelZoomSettings.assign(this, role, key)
                        Log.i(TAG, "$role key is now $key")
                        done?.invoke(role, key)
                    }
                    WheelZoomKeys.Action.CONSUME
                } ?: siriPress(role, calling, event.eventTime)
            },
        )
        return action != WheelZoomKeys.Action.PASS
    }

    private fun refreshEligibility() {
        if (!WheelZoomSettings.anyEnabled(this)) clearLearning()
    }

    // Without a CarPlay session, or in a call, the key keeps the car's own action.
    private fun siriPress(role: WheelZoomSettings.Role?, calling: Boolean, eventTime: Long): WheelZoomKeys.Action? {
        if (role != WheelZoomSettings.Role.SIRI || calling || session() == null) return null
        if (siriKey.opens(eventTime)) Log.i(TAG, "Siri key sent=${requestSiri()}")
        return WheelZoomKeys.Action.CONSUME
    }

    private fun clearLearning(notify: Boolean = true) {
        val cancelled = learningCancelled.takeIf { learning != null && notify }
        learning = null
        learnt = null
        learningCancelled = null
        learningRefused = null
        handler.removeCallbacks(endLearning)
        cancelled?.invoke()
    }

    private fun settingsChanged() {
        clearLearning()
        refreshEligibility()
    }

    companion object {
        internal const val TAG = "DiPlay-WheelKeys"
        private const val ELIGIBILITY_POLL_MILLIS = 250L
        internal const val LEARNING_TIMEOUT_MILLIS = 10_000L
        private const val RESTORE_GRACE_MILLIS = 4_000L
        @Volatile private var running: WheelKeyService? = null
        private val restoring = AtomicBoolean(false)

        fun connected(): Boolean = running != null

        /** The next key pressed is assigned to [role]; [done] runs on the service's thread. */
        /** A key that another active role uses goes to [refused] with that role, unassigned. */
        fun learn(role: WheelZoomSettings.Role, cancelled: () -> Unit = {}, refused: (WheelZoomSettings.Role) -> Unit = {},
            done: (WheelZoomSettings.Role, WheelKey) -> Unit): Boolean {
            val service = running ?: return false
            if (!WheelZoomSettings.anyEnabled(service)) return false
            service.clearLearning()
            service.learnt = done
            service.learningCancelled = cancelled
            service.learningRefused = refused
            service.learning = role
            service.handler.postDelayed(service.endLearning, LEARNING_TIMEOUT_MILLIS)
            return true
        }

        fun cancelLearning() { running?.onMain { clearLearning() } }

        fun settingsChanged() { running?.onMain { settingsChanged() } }

        fun enabledInSettings(context: Context): Boolean {
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return component(context).flattenToString() in list.orEmpty().split(':')
        }

        /**
         * BYD's settings have no accessibility page, so the user can turn the service on through the car's
         * own adb (allowed once on the car screen). Services already in the list stay there.
         */
        fun enableOverAdb(context: Context, mayAsk: Boolean = true): LocalAdb.Access = LocalAdb(AdbKeys.load(context)).use { adb ->
            val access = adb.connect(mayAsk)
            if (access != LocalAdb.Access.READY) return@use access
            if (!mayAsk && !needsRestore(context)) return@use if (connected()) access else LocalAdb.Access.UNREACHABLE
            val allowed = applyServiceSettings(context, adb::shell) {
                mayAsk || wanted(context)
            }
            if (allowed) Log.i(TAG, "wheel key service allowed over adb")
            if (allowed) access else LocalAdb.Access.UNREACHABLE
        }

        private const val GRANT_EXIT = "DIPLAY_WHEEL_EXIT"
        private fun checkedShell(command: String, shell: (String) -> String?): String? {
            val lines = shell("( $command ); result=\$?; printf '\\n$GRANT_EXIT:%s\\n' \"\$result\"")
                ?.trimEnd()?.lines() ?: return null
            if (lines.lastOrNull() != "$GRANT_EXIT:0") return null
            return lines.dropLast(1).joinToString("\n").trim()
        }

        /** Failed reads and shell commands must not replace the accessibility list or claim success. */
        internal fun applyServiceSettings(context: Context, shell: (String) -> String?,
            shouldContinue: () -> Boolean = { true }): Boolean = synchronized(UsbPermissionSetup.accessibilityLock) {
            applyServiceSettingsLocked(context, shell, shouldContinue)
        }

        private fun applyServiceSettingsLocked(context: Context, shell: (String) -> String?,
            shouldContinue: () -> Boolean): Boolean {
            if (!shouldContinue()) return false
            val current = checkedShell("settings get secure enabled_accessibility_services", shell) ?: return false
            val lists = allowedServices(current, component(context).flattenToString()) ?: return false
            // Binding may finish after the read. Check again immediately before a destructive rebind,
            // after the continuation callback, without blocking the service's main-thread callback.
            lists.first?.let {
                if (!shouldContinue()) return false
                if (!connected() && checkedShell("settings put secure enabled_accessibility_services '$it'", shell) == null) return false
            }
            for (command in listOf(
                "settings put secure enabled_accessibility_services '${lists.second}'",
                "settings put secure accessibility_enabled 1",
            )) {
                if (!shouldContinue() || checkedShell(command, shell) == null) return false
            }
            return enabledInSettings(context) &&
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        }

        internal fun needsRestore(context: Context): Boolean = !connected() && wanted(context)

        /**
         * The call controls need the service too: outside the CarPlay screen the call key reaches DiPlay
         * only through it, and without it BYD's window manager opens its own phone app instead.
         */
        internal fun wanted(context: Context): Boolean = WheelZoomSettings.anyEnabled(context)

        /**
         * Android takes the service off the allowed list when the app is force-stopped (BYD's system does
         * that), and an update or a crash can leave it unbound. With a wheel key setting or the call controls on, DiPlay
         * puts it back over the car's adb, already allowed, when it is still not running a few seconds after
         * DiPlay starts, so the keys work without a visit to the settings.
         */
        fun restoreIfNeeded(context: Context) {
            val app = context.applicationContext
            if (!needsRestore(app) || !restoring.compareAndSet(false, true)) return
            Thread({
                try {
                    Thread.sleep(RESTORE_GRACE_MILLIS)
                    if (needsRestore(app)) Log.i(TAG, "wheel key service not running; restoring over adb: ${enableOverAdb(app, mayAsk = false)}")
                } catch (error: Exception) {
                    Log.w(TAG, "wheel key service restore failed", error)
                } finally {
                    restoring.set(false)
                }
            }, "diplay-wheel-keys-restore").start()
        }

        /**
         * The allowed-services setting without and with [ours]: the first is null when [ours] is not listed,
         * the second keeps every other service in its place.
         */
        internal fun allowedServices(current: String?, ours: String): Pair<String?, String>? {
            val value = current?.trim() ?: return null
            val component = Regex("[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+")
            if (!component.matches(ours)) return null
            val listed = value.takeUnless { it.isEmpty() || it == "null" }?.split(':').orEmpty()
            if (listed.any { !component.matches(it) }) return null
            val others = listed.filter { it != ours }
            val without = if (ours in listed) others.joinToString(":") else null
            return without to (others + ours).joinToString(":")
        }

        private fun component(context: Context) = ComponentName(context, WheelKeyService::class.java)
    }

    private fun onMain(action: WheelKeyService.() -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post { action() }
    }
}

// CarPlay's iAP2 call state can be active even when the head unit leaves Android's mode normal.
// Native Bluetooth calls also use a call/communication audio mode.
internal fun inCall(context: Context): Boolean =
(context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode.let { it != null && it != AudioManager.MODE_NORMAL }

/** Use the input-device ID for a held press; saved assignments still use the stable device name. */
private data class PhysicalWheelKey(val device: Int, val code: Int, val scan: Int)

/** Keep the system's key stream well-formed even if settings/calls/routes change mid-press. */
internal class WheelKeyPresses {
    private val consumed = mutableMapOf<Any, Boolean>()

    fun hasConsumedPress(key: Any): Boolean = consumed[key] == true

    fun filter(key: Any?, down: Boolean, firstPress: Boolean, decide: () -> WheelZoomKeys.Action): WheelZoomKeys.Action {
        key ?: return WheelZoomKeys.Action.PASS
        if (!down) return disposition(consumed.remove(key) ?: false)
        consumed[key]?.let { return disposition(it) }
        // A repeat whose DOWN was not seen is passed without starting a new action or capture.
        if (!firstPress) return WheelZoomKeys.Action.PASS
        return decide().also { consumed[key] = it != WheelZoomKeys.Action.PASS }
    }

    private fun disposition(consume: Boolean) = if (consume) WheelZoomKeys.Action.CONSUME else WheelZoomKeys.Action.PASS
}

/** A key as the head unit reports it; code, scan code and device name tell keys apart. */
data class WheelKey(val code: Int, val scan: Int, val device: String) {
    override fun toString(): String = "$code/$scan"

    fun encode(): String = "$code|$scan|$device"

    companion object {
        fun of(event: KeyEvent): WheelKey = WheelKey(event.keyCode, event.scanCode,
            runCatching { InputDevice.getDevice(event.deviceId)?.name }.getOrNull() ?: "?")

        fun decode(text: String?): WheelKey? = text?.split('|', limit = 3)?.takeIf { it.size == 3 }?.let {
            WheelKey(it[0].toIntOrNull() ?: return null, it[1].toIntOrNull() ?: return null, it[2])
        }
    }
}

/** CarLink: keeps each consumed Siri or learning press together with its repeats and release. */
class WheelZoomKeys {
    enum class Action { PASS, CONSUME }

    private val presses = WheelKeyPresses()

    internal fun hasConsumedPress(key: Any): Boolean = presses.hasConsumedPress(key)

    /** [role] is null for keys that have no role; [firstPress] is false for auto-repeats. */
    fun onKey(role: WheelZoomSettings.Role?, down: Boolean, firstPress: Boolean,
        physicalKey: Any? = role, onFirstPress: (() -> Action?)? = null): Action =
        presses.filter(physicalKey, down, firstPress) { onFirstPress?.invoke() ?: Action.PASS }
}

/** When the Siri key opens Siri; no Android types, so it is unit-tested. */
class WheelSiriKey {
    private var lastPressMillis: Long? = null

    enum class DoublePressAction { FIRST, REPEAT, CONFIRMED }

    /**
     * Some head units send a held key as a new press about every 100 ms. Presses closer together than
     * [REPEAT_GAP_MILLIS] belong to the press before them, so a hold opens Siri once.
     */
    fun opens(eventTimeMillis: Long): Boolean {
        val last = lastPressMillis
        lastPressMillis = eventTimeMillis
        return last == null || eventTimeMillis - last >= REPEAT_GAP_MILLIS
    }

    /**
     * Port of upstream #813: distinguishes the first press, held-key repeats and the second distinct
     * press inside [maximumGapMillis]. Very close presses move the hold boundary so a long stream of
     * repeats can never look like a double press.
     */
    fun onDoublePress(eventTimeMillis: Long, maximumGapMillis: Long): DoublePressAction {
        require(maximumGapMillis >= MIN_DOUBLE_PRESS_GAP_MILLIS)
        val last = lastPressMillis
        val gap = last?.let { eventTimeMillis - it }
        return when {
            gap == null || gap <= 0 || gap > maximumGapMillis -> {
                lastPressMillis = eventTimeMillis
                DoublePressAction.FIRST
            }
            gap < MIN_DOUBLE_PRESS_GAP_MILLIS -> {
                lastPressMillis = eventTimeMillis
                DoublePressAction.REPEAT
            }
            else -> {
                lastPressMillis = null
                DoublePressAction.CONFIRMED
            }
        }
    }

    fun reset() { lastPressMillis = null }

    companion object {
        const val REPEAT_GAP_MILLIS = 400L
        const val MIN_DOUBLE_PRESS_GAP_MILLIS = 120L
    }
}

/** CarLink: settings for the wheel's Siri key. Stored values of the removed BYD zoom and joystick roles are ignored. */
object WheelZoomSettings {
    private const val PREFS = "diplay_wheel_map_zoom"
    private const val KEY_SIRI = "siri_key"

    /** The Siri key has no default; the user assigns it. */
    enum class Role(val defaultKey: WheelKey?) {
        SIRI(null),
    }

    fun siriKey(context: Context): Boolean = prefs(context).getBoolean(KEY_SIRI, false)

    fun setSiriKey(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SIRI, enabled).apply()
        WheelKeyService.settingsChanged()
    }

    /** Whether any setting needs the key service. */
    fun anyEnabled(context: Context): Boolean = siriKey(context)

    fun isSiriKey(context: Context, key: WheelKey): Boolean = siriKey(context) && key(context, Role.SIRI) == key

    /** Only the Siri key remains, and it can be reassigned to itself. */
    @Suppress("UNUSED_PARAMETER")
    fun conflict(context: Context, role: Role, key: WheelKey): Role? = null

    fun key(context: Context, role: Role): WheelKey? =
        WheelKey.decode(prefs(context).getString("key_${role.name}", null)) ?: role.defaultKey

    fun assign(context: Context, role: Role, key: WheelKey) {
        prefs(context).edit().putString("key_${role.name}", key.encode()).apply()
        WheelKeyService.settingsChanged()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

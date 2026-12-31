package com.carlink.legacy.diagnostics

import android.content.Context
import android.os.SystemClock
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.CommManager
import com.carlink.legacy.car.FceWheelKeys
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.connection.MusicResume
import com.shilapi.xcertplay.DiagnosticRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** How far a connection has come, as modern CarLink's Diagnostics names it. */
enum class LinkStage { IDLE, WAITING, CONNECTING, CONNECTED, FAILED }

/** When the running session and the present attempt began (elapsedRealtime); null when nobody saw it. */
object LinkClock {
    @Volatile private var carPlaySince: Long? = null
    @Volatile private var androidAutoSince: Long? = null
    @Volatile private var watching = false

    /** When the last session ended, for the automatic start on Home. */
    @Volatile var endedAt = Long.MIN_VALUE / 2
        private set
    private var attemptSince: Long? = null
    @Volatile private var app: Context? = null

    /** Called once for the process. */
    fun install(context: Context) { app = context.applicationContext }

    /** Why the last Android Auto attempt ended, until the next one begins. */
    @Volatile var androidAutoError: String? = null
        private set

    fun connectedSince(androidAuto: Boolean): Long? = if (androidAuto) androidAutoSince else carPlaySince

    /** Told by the CarPlay engine when its session begins and ends; [byItself] when neither the driver nor CarLink ended it. */
    @JvmStatic fun carPlay(active: Boolean, byItself: Boolean) {
        if (active) PhoneHistory.connected() else if (byItself) PhoneHistory.lost(PhoneRecord.Kind.DROPPED)
        if (!active && carPlaySince != null) endedAt = SystemClock.elapsedRealtime()
        carPlaySince = if (active) SystemClock.elapsedRealtime() else null
        if (active) app?.let { FceWheelKeys.start(it, FceWheelKeys.Engine.CARPLAY) } else FceWheelKeys.stop(FceWheelKeys.Engine.CARPLAY)
    }

    /** Follows the Android Auto receiver from now on; a session already running then has no known start. */
    fun watchAndroidAuto(context: Context) {
        if (watching || !App.androidModeEnabled) return
        val states = runCatching { App.provide(context).commManager.connectionState }.getOrNull() ?: return
        watching = true
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            var first = true
            var showing = false
            states.collect { state ->
                val started = state is CommManager.ConnectionState.TransportStarted
                if (started != showing) {
                    showing = started
                    if (started) FceWheelKeys.start(app, FceWheelKeys.Engine.ANDROID_AUTO)
                    else FceWheelKeys.stop(FceWheelKeys.Engine.ANDROID_AUTO)
                }
                if (!started && androidAutoSince != null) endedAt = SystemClock.elapsedRealtime()
                if (state is CommManager.ConnectionState.Disconnected) MusicResume.androidAutoEnded()
                if (!started) androidAutoSince = null
                else if (!first && androidAutoSince == null) androidAutoSince = SystemClock.elapsedRealtime()
                if (state is CommManager.ConnectionState.Error) androidAutoError = DiagnosticRedactor.redact(state.message)
                else if (state !is CommManager.ConnectionState.Disconnected) androidAutoError = null
                if (!first && !AapService.selfMode) recordAndroidAuto(state)
                if (!first) when (state) {
                    is CommManager.ConnectionState.Disconnected ->
                        CarLinkConnector.onAndroidAutoDisconnected(app, state.isUserExit, state.isClean)
                    is CommManager.ConnectionState.Error -> {
                        CarLinkConnector.onAndroidAutoError()
                        // It took the connection and stays silent: only the driver can restart it, on the phone.
                        if (state.message == CommManager.ERROR_HANDSHAKE_PEER_SILENT && !AapService.selfMode &&
                            App.provide(app).commManager.lastAttemptedEndpoint?.endsWith(":5277") == true) {
                            android.widget.Toast.makeText(app, com.shilapi.xcertplay.host.R.string.carlink_home_error_hu_server_stuck_title,
                                android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    else -> Unit
                }
                first = false
            }
        }
    }

    private fun recordAndroidAuto(state: CommManager.ConnectionState) = when (state) {
        is CommManager.ConnectionState.TransportStarted -> PhoneHistory.connected()
        is CommManager.ConnectionState.Error -> PhoneHistory.lost(state.message.let {
            when {
                "permission" in it -> PhoneRecord.Kind.BLOCKED
                "never responded" in it -> PhoneRecord.Kind.NO_ANSWER
                else -> PhoneRecord.Kind.OTHER
            }
        })
        // The phone says goodbye when its owner ends the session.
        is CommManager.ConnectionState.Disconnected -> if (state.isClean || state.isUserExit) PhoneHistory.leave()
            else PhoneHistory.dropped()
        else -> Unit
    }

    /** When the attempt now under way was first seen; an idle, connected or failed link has none. */
    @Synchronized fun attempt(stage: LinkStage): Long? {
        attemptSince = if (stage == LinkStage.WAITING || stage == LinkStage.CONNECTING)
            attemptSince ?: SystemClock.elapsedRealtime() else null
        return attemptSince
    }
}

package com.shilapi.xcertplay.network

import android.net.wifi.p2p.WifiP2pManager
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal object WifiP2pLegacyChannels {

    const val LISTEN_CHANNEL = 6

    /**
     * CarLink: 8 s, upstream 2 s. On the CS75 Plus 2023 (Android 9) the P2P service answered the
     * channel request 3.4-4.4 s after it was sent (6 of 6 attempts, 2026-12-15 logs), after the 2 s
     * wait had given up; the answer then reached a quit thread ("sending message to a Handler on a
     * dead thread"). See docs/VENDOR_CHANGES.md.
     */
    internal const val CALLBACK_TIMEOUT_MILLIS = 8_000L

    fun operatingChannelFor(frequencyMHz: Int): Int? = when {
        frequencyMHz in 5180..5240 || frequencyMHz in 5745..5825 ->
            wifiFrequencyMhzToChannel(frequencyMHz)
        frequencyMHz in 2412..2472 -> wifiFrequencyMhzToChannel(frequencyMHz)?.takeIf { it in 1..13 }
        else -> null
    }

    fun bandLabelFor(channel: Int): String = if (channel in 1..14) "2.4 GHz" else "5 GHz"

    fun apply(
        manager: WifiP2pManager,
        channel: WifiP2pManager.Channel,
        operatingChannel: Int,
        diagnostic: (String) -> Unit,
        // CarLink: the caller's remaining startup time can shorten the wait.
        timeoutMillis: Long = CALLBACK_TIMEOUT_MILLIS,
    ): Boolean {
        val waitMillis = timeoutMillis.coerceIn(1L, CALLBACK_TIMEOUT_MILLIS) // CarLink
        val method = try {
            WifiP2pManager::class.java.getMethod(
                "setWifiP2pChannels",
                WifiP2pManager.Channel::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                WifiP2pManager.ActionListener::class.java,
            )
        } catch (missing: Throwable) {
            diagnostic("Wi-Fi P2P legacy channel selection unavailable failureClass=${failureClass(missing)}")
            return false
        }
        // CarLink: the answer is logged with its time from the request, also when it comes late.
        val reply = LegacyChannelReply(operatingChannel, diagnostic)
        val listener = object : WifiP2pManager.ActionListener {
            override fun onSuccess() = reply.onSuccess()

            override fun onFailure(reason: Int) = reply.onFailure(reason)
        }
        try {
            method.invoke(manager, channel, LISTEN_CHANNEL, operatingChannel, listener)
        } catch (failure: Throwable) {
            diagnostic("Wi-Fi P2P legacy channel call failed failureClass=${failureClass(failure)}")
            if (failure is InvocationTargetException) {
                throw LegacyChannelOutcomeUnknown("Wi-Fi Direct channel selection failed with an unknown outcome", failure.cause)
            }
            return false
        }
        val completed = try {
            reply.await(waitMillis) // CarLink
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw LegacyChannelOutcomeUnknown("Interrupted while selecting the Wi-Fi Direct channel", interrupted)
        }
        if (!completed) {
            diagnostic("Wi-Fi P2P legacy channel callback timeout requestedChannel=$operatingChannel " +
                "waitedMs=$waitMillis") // CarLink: waitedMs
            // The command may already have changed the shared supplicant state. A retry
            // cannot safely treat an unanswered asynchronous request as a rejection.
            throw LegacyChannelOutcomeUnknown("Wi-Fi Direct channel selection did not respond")
        }
        return completed && reply.accepted
    }

    private fun failureClass(failure: Throwable): String = (failure.cause ?: failure).javaClass.simpleName
}

/**
 * CarLink: one setWifiP2pChannels answer. Logs `Wi-Fi P2P legacy channel result=onSuccess elapsedMs=…`
 * or `rejected code=2 result=onFailure reason=BUSY elapsedMs=…`, with `late=true` when it came after the wait
 * gave up, so a report shows how long the P2P service took.
 */
internal class LegacyChannelReply(
    private val requestedChannel: Int,
    private val diagnostic: (String) -> Unit,
    private val nowNanos: () -> Long = System::nanoTime,
) {
    private val startedNanos = nowNanos()
    private val settled = CountDownLatch(1)
    private val answered = AtomicBoolean(false)
    @Volatile private var timedOut = false
    @Volatile var accepted = false
        private set

    fun onSuccess() = settle("result=onSuccess", ok = true)

    // "rejected code=" is upstream's wording, kept for the reports and tests that look for it.
    fun onFailure(reason: Int) = settle("rejected code=$reason result=onFailure reason=${reasonName(reason)}", ok = false)

    /** True when an answer came within [timeoutMillis]. */
    fun await(timeoutMillis: Long): Boolean {
        val completed = settled.await(timeoutMillis, TimeUnit.MILLISECONDS)
        if (!completed) timedOut = true
        return completed
    }

    private fun settle(result: String, ok: Boolean) {
        if (!answered.compareAndSet(false, true)) return
        val elapsedMs = (nowNanos() - startedNanos) / 1_000_000
        if (ok && !timedOut) accepted = true
        diagnostic("Wi-Fi P2P legacy channel $result elapsedMs=$elapsedMs requestedChannel=$requestedChannel" +
            if (timedOut) " late=true" else "")
        settled.countDown()
    }

    companion object {
        fun reasonName(reason: Int): String = when (reason) {
            WifiP2pManager.ERROR -> "ERROR"
            WifiP2pManager.P2P_UNSUPPORTED -> "P2P_UNSUPPORTED"
            WifiP2pManager.BUSY -> "BUSY"
            else -> "UNKNOWN"
        }
    }
}

internal class LegacyChannelOutcomeUnknown(message: String, cause: Throwable? = null) :
    IOException(message, cause)

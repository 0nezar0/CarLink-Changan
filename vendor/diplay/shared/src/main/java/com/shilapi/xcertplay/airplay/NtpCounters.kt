package com.shilapi.xcertplay.airplay

import java.util.concurrent.atomic.AtomicLong

/**
 * CarLink: counts of the AirPlay timing (NTP) exchange for the diagnostic log. Counting only:
 * nothing here changes what [NtpClock] sends, accepts or answers.
 */
internal class NtpCounters(private val nowNanos: () -> Long = System::nanoTime) {
    private val requestsSent = AtomicLong()
    private val repliesReceived = AtomicLong()
    private val requestsReceived = AtomicLong()
    private val repliesSent = AtomicLong()
    private val sendErrors = AtomicLong()
    @Volatile private var lastSendError: String? = null
    @Volatile private var startedNanos = 0L

    fun started() { startedNanos = nowNanos() }

    /** One of our timing requests left the socket. */
    fun requestSent() { requestsSent.incrementAndGet() }

    /** The iPhone answered one of our requests. */
    fun replyReceived() { repliesReceived.incrementAndGet() }

    /** The iPhone asked our clock. */
    fun requestReceived() { requestsReceived.incrementAndGet() }

    /** Our answer to the iPhone left the socket. */
    fun replySent() { repliesSent.incrementAndGet() }

    fun sendError(error: Throwable) {
        sendErrors.incrementAndGet()
        lastSendError = error.javaClass.simpleName.ifEmpty { "Exception" }
    }

    /** One log line, without addresses or ports. */
    fun summary(at: String): String {
        val started = startedNanos
        val uptimeSec = if (started == 0L) 0L else ((nowNanos() - started) / 1_000_000_000L).coerceAtLeast(0L)
        return "ntp-stats at=$at requestsSent=${requestsSent.get()} repliesReceived=${repliesReceived.get()} " +
            "requestsReceived=${requestsReceived.get()} repliesSent=${repliesSent.get()} " +
            "sendErrors=${sendErrors.get()} lastSendError=${lastSendError ?: "none"} uptimeSec=$uptimeSec"
    }

    companion object {
        /** Runs [action] once after [delayMillis] on its own daemon thread; never throws into the caller. */
        fun later(name: String, delayMillis: Long, action: () -> Unit) {
            runCatching {
                Thread({
                    try {
                        Thread.sleep(delayMillis)
                        runCatching { action() }
                    } catch (_: InterruptedException) {
                    }
                }, name).apply {
                    isDaemon = true
                    start()
                }
            }
        }
    }
}

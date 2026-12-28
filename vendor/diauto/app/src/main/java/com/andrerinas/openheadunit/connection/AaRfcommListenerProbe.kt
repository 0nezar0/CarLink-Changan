package com.andrerinas.openheadunit.connection

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID

// CarLink: diagnostics only; never used in connection policy.
internal object AaRfcommListenerProbe {
    const val WAIT_MS = 250
    const val POST_CLOSE_DELAY_MS = 1_000L

    enum class Outcome { OPEN_FAILED, ACCEPT_FAILED, OPEN_AT_DEADLINE, ACCEPTED, SKIPPED }

    data class Result(
        val outcome: Outcome,
        val openMs: Long = 0,
        val acceptMs: Long = 0,
        val error: String? = null,
        val close: String = "not-opened",
        val channel: Int? = null,
    ) {
        fun summary() = "${outcome.name} openMs=$openMs acceptMs=$acceptMs close=$close channel=${channel ?: "unreadable"}" +
            (error?.let { " error=($it)" } ?: "")
    }

    /** Runs on the native AA I/O worker. Never attempts another bind after an uncertain close. */
    fun run(
        aaUuid: UUID,
        randomUuid: UUID,
        now: () -> Long,
        canOpen: () -> Boolean,
        waitAfterClose: (Long) -> Unit,
        observed: (String, Result) -> Unit,
        open: (UUID, Boolean) -> Socket,
    ) {
        var previousCloseFailed = false
        for ((label, uuid, secure) in listOf(
            Triple("randomSecure", randomUuid, true),
            Triple("randomInsecure", randomUuid, false),
            Triple("aaInsecure", aaUuid, false),
            Triple("aaSecure", aaUuid, true),
        )) {
            val result = when {
                previousCloseFailed -> Result(Outcome.SKIPPED, error = "previous close failed")
                !canOpen() -> Result(Outcome.SKIPPED, error = "listener already present, adapter off, or start replaced")
                else -> sample(uuid, secure, now, open)
            }
            if (result.close == "failed") previousCloseFailed = true
            // CarLink: give Android time to remove the SDP record, including before the primary bind.
            if (result.close != "not-opened") waitAfterClose(POST_CLOSE_DELAY_MS)
            observed(label, result)
        }
    }

    interface Socket {
        fun channel(): Int? = null
        /** Accepts for a short fixed window. Any accepted peer is closed without reading/writing. */
        fun acceptAndClosePeer(timeoutMs: Int)
        fun close()
    }

    private fun sample(uuid: UUID, secure: Boolean, now: () -> Long, open: (UUID, Boolean) -> Socket): Result {
        val opening = now()
        val socket = try {
            open(uuid, secure)
        } catch (e: Exception) {
            return Result(Outcome.OPEN_FAILED, openMs = now() - opening, error = describe(e))
        }
        val opened = now()
        val channel = runCatching { socket.channel() }.getOrNull()
        val accepting = now()
        var result: Result
        var closeResult = "ok"
        var closeError: String? = null
        try {
            socket.acceptAndClosePeer(WAIT_MS)
            result = Result(Outcome.ACCEPTED, opened - opening, now() - accepting)
        } catch (e: Exception) {
            val waited = now() - accepting
            // CarLink: Android 9 LocalSocket can report SO_RCVTIMEO as a plain IOException/EAGAIN.
            // Do not treat the generic Bluetooth "closed or timeout, read ret: -1" text as a timeout.
            val outcome = if (isAcceptDeadline(e, waited)) Outcome.OPEN_AT_DEADLINE else Outcome.ACCEPT_FAILED
            result = Result(outcome, opened - opening, waited, describe(e))
        } finally {
            try {
                socket.close()
            } catch (e: Exception) {
                closeResult = "failed"
                closeError = "close: ${describe(e)}"
            }
        }
        return result.copy(
            close = closeResult,
            channel = channel,
            error = listOfNotNull(result.error, closeError).joinToString("; ").ifEmpty { null },
        )
    }

    internal fun isAcceptDeadline(error: Exception, waitedMs: Long): Boolean {
        if (waitedMs < WAIT_MS - 10L) return false
        if (error is SocketTimeoutException) return true
        if (error !is IOException) return false
        val message = error.message.orEmpty().trim()
        return message.equals("Resource temporarily unavailable", ignoreCase = true) ||
            message.equals("Try again", ignoreCase = true) ||
            message.equals("Connection timed out", ignoreCase = true)
    }

    private fun describe(error: Exception): String {
        val message = error.message.orEmpty().replace(Regex("[\\r\\n]"), " ").take(180)
        return "${error.javaClass.simpleName}: $message"
    }
}

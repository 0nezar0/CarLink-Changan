package com.carlink.core.connection.aa

import com.andrerinas.openheadunit.HostIntegration.EngineEvent

/**
 * The Android Auto keepalive lines of the persistent CarLink log (EventLog, carlink.log): the
 * session's first head unit ping and first reply, a summary every minute (pings sent, replies,
 * slowest round trip) and, when the read timeout ends a session, how old the last message was.
 * Engine events that are not for this log give null.
 */
object AaLinkLog {
    fun line(kind: String, detail: String?): String? {
        val d = AaProtocol.parseDetail(detail)
        return when (kind) {
            EngineEvent.LINK_PING.name -> when (d["event"]) {
                "first-sent" -> "Android Auto: first head unit ping sent"
                "first-reply" -> "Android Auto: first ping reply from the phone (round trip ${ms(d["rttMs"])})"
                "summary" -> "Android Auto pings this session: sent=${d["sent"] ?: "?"} replies=${d["replies"] ?: "?"} " +
                    "max round trip ${ms(d["maxRttMs"])}"
                else -> null
            }
            EngineEvent.LINK_READ_TIMEOUT.name -> "Android Auto read timeout: nothing from the phone for ${ms(d["millis"])}; " +
                "last message ${d["lastMessageAgeMs"]?.let { if (it == "none") "never" else "${it} ms ago" } ?: "unknown"}, " +
                "pings unanswered=${d["pingsUnanswered"] ?: "?"}"
            else -> null
        }
    }

    private fun ms(value: String?): String = when (value) {
        null -> "unknown"
        "none" -> "none"
        else -> "$value ms"
    }
}

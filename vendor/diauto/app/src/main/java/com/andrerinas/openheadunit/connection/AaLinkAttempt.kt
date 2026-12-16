package com.andrerinas.openheadunit.connection

// CarLink: immutable diagnostic snapshot. Not consulted by connection policy.
internal data class AaLinkAttempt(
    val origin: AaLinkOrigin,
    val session: Int?,
    val transport: String,
    val startedMs: Long,
) {
    fun detail() = "origin=${origin.label};session=${session?.let { "#s$it" } ?: "none"};transport=$transport"
    fun startDetail(connectionHash: Int, threadId: Long, nowMs: Long, lastBtPokeMs: Long?, lastAutoStart: String?) =
        "${detail()};connection=@${Integer.toHexString(connectionHash)};thread=$threadId;" +
            "lastBtPokeMsAgo=${lastBtPokeMs?.takeIf { it <= nowMs }?.let { nowMs - it } ?: "none"};" +
            "lastAutoStart=${lastAutoStart ?: "none"}"

    fun liveDetail(nowMs: Long) = "${detail()};elapsedMs=${(nowMs - startedMs).coerceAtLeast(0)}"
}

enum class AaLinkOrigin(val label: String) {
    HEAD_UNIT_SERVER("hu-server-autoconnect"), PHONE_INBOUND("phone-inbound-5288"), NEARBY("nearby"),
    USB("usb"), SELF("self"), MANUAL_TCP("manual-tcp"), UNKNOWN("unknown"),
}

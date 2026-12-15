package com.shilapi.xcertplay.network

/**
 * CarLink: logging only. When the Bonjour connect probe (the one outgoing TCP to the iPhone) ran,
 * relative to the AirPlay session SETUP, and its family. A 2xx is supporting evidence that an
 * outgoing TCP got through, not proof of the route. No probe means it was not probed, not a failure.
 */
internal class ConnectProbeTimeline(
    private val nowMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private var probes = 0
    private var succeeded = 0
    private var lastAt: Long? = null
    private var lastOk = false
    private var lastIpv6 = false
    private var setupAt: Long? = null
    private var probingIpv6: Boolean? = null

    @Synchronized fun reset() {
        probes = 0
        succeeded = 0
        lastAt = null
        lastOk = false
        lastIpv6 = false
        setupAt = null
        probingIpv6 = null
    }

    /** The Bonjour events: a line for a finished probe, null for everything else. */
    fun onEvent(event: CarPlayBonjourEvent): String? = when (event) {
        is CarPlayBonjourEvent.ProbeProgress -> {
            synchronized(this) { probingIpv6 = event.ipv6 }
            null
        }
        is CarPlayBonjourEvent.Probed -> {
            val status = event.statusLine?.let { STATUS.find(it)?.groupValues?.get(1) }
            val ipv6 = synchronized(this) { probingIpv6 } ?: (':' in event.endpoint.host)
            probed(status?.startsWith("2") == true, ipv6)
        }
        else -> null
    }

    @Synchronized fun probed(ok: Boolean, ipv6: Boolean): String {
        val now = nowMillis()
        probes += 1
        if (ok) succeeded += 1
        lastAt = now
        lastOk = ok
        lastIpv6 = ipv6
        val timing = setupAt?.let { "after+${now - it}ms" } ?: "pending"
        return "connect-probe result=${if (ok) "2xx" else "failed"} family=${family(ipv6)} setup=$timing" +
            if (ok) " evidence=supporting-only" else ""
    }

    /** The first SETUP of this run: what the probe had done by then. Null for later SETUPs. */
    @Synchronized fun setup(): String? {
        if (setupAt != null) return null
        val now = nowMillis()
        setupAt = now
        val last = lastAt ?: return "connect-probe at-setup probes=0 state=not-probed note=not-a-failure"
        return "connect-probe at-setup probes=$probes ok=$succeeded state=${if (succeeded > 0) "2xx-seen" else "no-2xx"} " +
            "last=${if (lastOk) "2xx" else "failed"} family=${family(lastIpv6)} lastProbe=before-${now - last}ms" +
            if (succeeded > 0) " evidence=supporting-only" else ""
    }

    private fun family(ipv6: Boolean) = if (ipv6) "IPv6" else "IPv4"

    private companion object {
        val STATUS = Regex("^HTTP/\\d(?:\\.\\d)? (\\d{3})")
    }
}

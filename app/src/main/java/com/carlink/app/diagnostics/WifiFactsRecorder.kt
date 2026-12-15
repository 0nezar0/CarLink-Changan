package com.carlink.app.diagnostics

import android.content.Context
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import com.carlink.core.diagnostics.EventLog
import java.net.NetworkInterface
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Writes one "CarLink: Wi-Fi facts <ENGINE> ..." line to [EventLog] when a wireless session
 * connects, so the exported "Last session facts" block can show the Wi-Fi standard of that
 * session later, even after it ended.
 *
 * - Same Wi-Fi / head unit server (the car is a Wi-Fi client): the station's WifiInfo gives the
 *   frequency and link speed, and on Android 11+ the standard itself (getWifiStandard). The scan
 *   result of the connected access point, when there is one, gives the channel width and the
 *   HT/VHT/HE flags it advertises.
 * - Car hotspot / Wi-Fi Direct (the car is the access point or group owner): WifiInfo describes
 *   the station, not this link, so it is not used. Only a cached scan result whose BSSID is one of
 *   the car's own AP or P2P interfaces counts; most devices do not list their own access point.
 *
 * Nothing here changes a connection: it only reads, on a background thread.
 */
internal object WifiFactsRecorder {
    private val CONNECTED = Regex("^(CARPLAY|ANDROID_AUTO) connected (?:on ([A-Z_]+)|via phone's head unit server)\\b.*?(?:#s(\\d+))?$")
    private val AP_INTERFACE = Regex("(?:ap|wlan|swlan|softap|p2p)[0-9]+|p2p-.*")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val seen = HashSet<String>()
            val installedAt = System.currentTimeMillis()
            EventLog.entries.collect { entries ->
                // Lines from before this recorder started are not sampled with today's radio.
                val fresh = entries.filter { seen.add("${it.timeMillis}|${it.tag}|${it.message}") && it.timeMillis >= installedAt }
                for (entry in fresh) {
                    if (entry.tag != "CarLink") continue
                    val m = CONNECTED.find(entry.message) ?: continue
                    val engine = m.groupValues[1]
                    val path = m.groupValues[2].ifEmpty { "PHONE_SERVER" }
                    val session = m.groupValues[3]
                    if (path == "USB" || path == "SELF_MODE") continue
                    val facts = runCatching { read(app, path) }.getOrElse { WifiFacts(sdk = Build.VERSION.SDK_INT, role = roleOf(path), error = it.javaClass.simpleName) }
                    EventLog.add("CarLink", "Wi-Fi facts $engine${if (session.isNotEmpty()) " #s$session" else ""} path=$path ${facts.encode()}")
                }
            }
        }
    }

    private fun roleOf(path: String): String = when (path) {
        "SAME_WIFI", "HEADUNIT_SERVER" -> "station"
        "CAR_HOTSPOT" -> "ap"
        "WIFI_DIRECT" -> "p2p"
        else -> "unknown"
    }

    @Suppress("DEPRECATION")
    private fun read(context: Context, path: String): WifiFacts {
        val role = roleOf(path)
        val wifi = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        var facts = WifiFacts(sdk = Build.VERSION.SDK_INT, role = role)
        if (wifi == null) return facts.copy(error = "no Wi-Fi service")
        val scans = runCatching { wifi.scanResults }.getOrNull().orEmpty()
        if (role == "station") {
            val info = runCatching { wifi.connectionInfo }.getOrNull()
            val bssid = info?.bssid?.takeUnless { it == "02:00:00:00:00:00" || it == "00:00:00:00:00:00" }
            val scan = bssid?.let { b -> scans.firstOrNull { it.BSSID.equals(b, ignoreCase = true) } }
            facts = facts.copy(
                frequencyMhz = info?.frequency?.takeIf { it > 0 } ?: scan?.frequency?.takeIf { it > 0 },
                linkSpeedMbps = info?.linkSpeed?.takeIf { it > 0 },
                standard = if (Build.VERSION.SDK_INT >= 30 && info != null) runCatching { info.wifiStandard }.getOrNull()?.takeIf { it > 0 } else null,
                scan = scan?.let(::scanOf),
            )
        } else if (role == "ap" || role == "p2p") {
            val own = ownInterfaceAddresses()
            val scan = scans.firstOrNull { r -> r.BSSID != null && own.any { it.equals(r.BSSID, ignoreCase = true) } }
            facts = facts.copy(scan = scan?.let(::scanOf), frequencyMhz = scan?.frequency?.takeIf { it > 0 })
        }
        return facts
    }

    private fun scanOf(scan: ScanResult): ScanFacts {
        val caps = scan.capabilities.orEmpty().uppercase()
        val width = if (Build.VERSION.SDK_INT >= 23) when (scan.channelWidth) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            else -> null
        } else null
        val standard = if (Build.VERSION.SDK_INT >= 30) runCatching { scan.wifiStandard }.getOrNull()?.takeIf { it > 0 } else null
        return ScanFacts(
            he = "[HE]" in caps || "[EHT]" in caps,
            vht = "[VHT]" in caps,
            ht = "[HT]" in caps,
            widthMhz = width,
            standard = standard,
        )
    }

    private fun ownInterfaceAddresses(): List<String> = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces()).filter { AP_INTERFACE.matches(it.name) && it.isUp }
            .mapNotNull { iface ->
                iface.hardwareAddress?.joinToString(":") { "%02x".format(it) }
            }
    }.getOrDefault(emptyList())
}

internal data class ScanFacts(
    val he: Boolean = false,
    val vht: Boolean = false,
    val ht: Boolean = false,
    val widthMhz: Int? = null,
    val standard: Int? = null,
)

internal data class WifiFacts(
    val sdk: Int,
    val role: String,
    val frequencyMhz: Int? = null,
    val linkSpeedMbps: Int? = null,
    val standard: Int? = null,
    val scan: ScanFacts? = null,
    val error: String? = null,
) {
    fun encode(): String = listOfNotNull(
        "sdk=$sdk",
        "role=$role",
        frequencyMhz?.let { "freq=$it" },
        linkSpeedMbps?.let { "link=$it" },
        standard?.let { "standard=$it" },
        scan?.let { s ->
            "scan=" + listOfNotNull(
                if (s.he) "he" else null, if (s.vht) "vht" else null, if (s.ht) "ht" else null,
            ).joinToString("+").ifEmpty { "none" } + (s.widthMhz?.let { "/$it" } ?: "") +
                (s.standard?.let { "/std$it" } ?: "")
        },
        error?.let { "error=$it" },
    ).joinToString(" ")
}

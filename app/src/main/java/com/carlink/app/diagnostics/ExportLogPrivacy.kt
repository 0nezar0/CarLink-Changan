package com.carlink.app.diagnostics

/**
 * The same export filter is used for Copy, Share and the local QR page. Use fixed masks so
 * exporting a log does not depend on a crypto provider or address resolution on the head unit.
 */
internal class ExportLogPrivacy {
    fun redact(line: String): String {
        if (line.length > MAX_LINE_LENGTH) return "[oversized log line omitted for privacy]"
        return try {
            val marker = location.find(line)
            if (marker != null) return line.substring(0, marker.range.first) + "Last known location: [removed]"
            val withoutFields = fields.replace(line) { it.groupValues[1] + "[removed]" }
            val withoutUuids = uuid.replace(withoutFields, "[uuid]")
            val withoutMacs = mac.replace(withoutUuids, "[address]")
            val withoutIpv6 = ipv6.replace(withoutMacs) {
                val address = it.value.substringBefore('%')
                if (address.contains("::") || address.count { char -> char == ':' } >= 6) "[address]" else it.value
            }
            ipv4.replace(withoutIpv6) {
                if (it.value.split('.').all { octet -> (octet.toIntOrNull() ?: -1) in 0..255 }) "[address]" else it.value
            }
        } catch (_: Exception) {
            // Never fall back to returning raw log content.
            "[log line omitted for privacy]"
        }
    }

    private companion object {
        const val MAX_LINE_LENGTH = 16_384
        // Consume a quoted value including escaped quotes, or a plain field value.
        const val VALUE = """("(?:[^"\\]++|\\.)*+(?:"|$)|'(?:[^'\\]++|\\.)*+(?:'|$)|[^\s,;}\]]+)"""
        val location = Regex("""(?i)\blast known location\b""")
        val fields = Regex(
            """(?i)(\b(?:ssl[\s_-]*session[\s_-]*id|passphrase|password|passwd|psk|pwd|seed|session[\s_-]*key|private[\s_-]*key|secret|token|mfi[\s_-]*(?:data|certificate|signature)|latitude|longitude|lat|lon|lng|altitude|speed|bearing|heading|coordinates|gps|phone[\s_-]*number|contact[\s_-]*name|message[\s_-]*body|track[\s_-]*title|song[\s_-]*name|artwork|ssid|bssid|networkName|device[\s_-]*name|phone[\s_-]*name|car[\s_-]*name|adapter[\s_-]*name|name|serial(?:[\s_-]*(?:no|number))?|session[\s_-]*id|rtsp[\s_-]*session|airplay[\s_-]*session|session)["']?\s*[=:]\s*)""" + VALUE,
        )
        val uuid = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
        val mac = Regex("""(?i)(?<![0-9a-f:])(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}(?![0-9a-f:])""")
        val ipv6 = Regex("""(?i)(?<![0-9a-f:.])(?=[0-9a-f:]*:[0-9a-f:]*:)(?:[0-9a-f]{0,4}:){2,7}(?:[0-9a-f]{0,4}(?:\.[0-9]{1,3}){3}|[0-9a-f]{0,4})(?:%[\w.-]+)?(?![0-9a-f:])""")
        val ipv4 = Regex("""(?<![0-9.])(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?![0-9.])""")
    }
}

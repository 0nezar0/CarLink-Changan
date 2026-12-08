package com.carlink.app.diagnostics

internal const val FULL_LOG_MASK = "****"

/** Translate placeholders in log lines that were already cleaned by the engines or report exporter. */
internal fun fullLogStars(text: String): String = text
    .replace("[hidden]", FULL_LOG_MASK)
    .replace("[removed]", FULL_LOG_MASK)
    .replace("[uuid]", FULL_LOG_MASK)
    .replace("[address]", FULL_LOG_MASK)

/**
 * The same export filter is used for Copy, Share and the local QR page. Use fixed masks so
 * exporting a log does not depend on a crypto provider or address resolution on the head unit.
 */
internal class ExportLogPrivacy {
    fun redact(line: String): String {
        if (line.length > MAX_LINE_LENGTH) return "[oversized log line omitted for privacy]"
        return try {
            val marker = location.find(line)
            if (marker != null) return fullLogStars(line.substring(0, marker.range.first)) + "Last known location: " + FULL_LOG_MASK
            val withoutNumbers = phoneNumber.replace(fullLogStars(line)) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutCoordinates = coordinatePair.replace(withoutNumbers) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutFields = fields.replace(withoutCoordinates) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutUuids = uuid.replace(withoutFields, FULL_LOG_MASK)
            val withoutMacs = mac.replace(withoutUuids, FULL_LOG_MASK)
            val withoutIpv6 = ipv6.replace(withoutMacs) {
                val address = it.value.substringBefore('%')
                if (address.contains("::") || address.count { char -> char == ':' } >= 6) FULL_LOG_MASK else it.value
            }
            ipv4.replace(withoutIpv6) {
                if (it.value.split('.').all { octet -> (octet.toIntOrNull() ?: -1) in 0..255 }) FULL_LOG_MASK else it.value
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
        val phoneNumber = Regex("""(?i)(\b(?:phone[\s_-]*number|msisdn|telephone|mobile[\s_-]*number)["']?\s*[=:]\s*)\+?[0-9(][0-9(). \t-]{3,26}[0-9)](?=\s|[,;}\]]|$)""")
        val coordinatePair = Regex("""(?i)(\b(?:location|coordinates|gps)["']?\s*[=:]\s*)[\[(]?\s*[-+]?[0-9]{1,3}(?:\.[0-9]+)?\s*[,/]\s*[-+]?[0-9]{1,3}(?:\.[0-9]+)?\s*[\])]?(?=\s|[,;}\]]|$)""")
        val fields = Regex(
            """(?i)(\b(?:ssl[\s_-]*session[\s_-]*id|passphrase|password|passwd|psk|pwd|seed|session[\s_-]*key|private[\s_-]*key|secret|token|mfi[\s_-]*(?:data|certificate|signature)|location|latitude|longitude|lat|lon|lng|altitude|speed|bearing|heading|coordinates|gps|phone[\s_-]*number|msisdn|telephone|mobile[\s_-]*number|contact[\s_-]*name|message[\s_-]*body|track[\s_-]*title|song[\s_-]*name|artwork|ssid|bssid|networkName|device[\s_-]*name|phone[\s_-]*name|car[\s_-]*name|adapter[\s_-]*name|name|imei|imsi|meid|iccid|android[\s_-]*id|device[\s_-]*id|serial(?:[\s_-]*(?:no|number))?|session[\s_-]*id|rtsp[\s_-]*session|airplay[\s_-]*session|session)["']?\s*[=:]\s*)""" + VALUE,
        )
        val uuid = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
        // Android ICU treats "[:", inside a character class, as POSIX syntax. Keep "-" first.
        val mac = Regex("""(?i)(?<![0-9a-f:])(?:[0-9a-f]{2}[-:]){5}[0-9a-f]{2}(?![0-9a-f:])""")
        val ipv6 = Regex("""(?i)(?<![0-9a-f:.])(?=[0-9a-f:]*:[0-9a-f:]*:)(?:[0-9a-f]{0,4}:){2,7}(?:[0-9a-f]{0,4}(?:\.[0-9]{1,3}){3}|[0-9a-f]{0,4})(?:%[\w.-]+)?(?![0-9a-f:])""")
        val ipv4 = Regex("""(?<![0-9.])(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?![0-9.])""")
    }
}

package com.carlink.app.diagnostics

import com.carlink.core.diagnostics.LogMasking

internal const val FULL_LOG_MASK = "****"

/** Translate placeholders in log lines that were already cleaned by the engines or report exporter. */
internal fun fullLogStars(text: String): String = text
    .replace("[hidden]", FULL_LOG_MASK)
    .replace("[removed]", FULL_LOG_MASK)
    .replace("[uuid]", FULL_LOG_MASK)
    .replace("[address]", FULL_LOG_MASK)
    .replace("[position]", FULL_LOG_MASK)

/**
 * The same export filter is used for Copy, Share and the local QR page. Use fixed masks so
 * exporting a log does not depend on a crypto provider or address resolution on the head unit.
 */
internal class ExportLogPrivacy(
    knownPrivateValues: List<String> = emptyList(),
    knownPrivateNames: List<String> = emptyList(),
) {
    // Secrets (passwords) are masked wherever they appear, in any letter case. Names (SSIDs) are
    // masked only as whole words, so a network called "Home" does not hide "HomeScreen".
    private val literals = (
        literalPatterns(knownPrivateValues) { Regex.escape(it) } +
            literalPatterns(knownPrivateNames) { """(?<![\p{L}\p{N}])${Regex.escape(it)}(?![\p{L}\p{N}])""" }
        ).sortedByDescending { it.second }.map { it.first }
    fun redact(line: String): String {
        if (line.length > MAX_LINE_LENGTH) return "[oversized log line omitted for privacy]"
        return try {
            // Strip opaque payloads before scanning individual values: their hex and string
            // representations can carry the same unlabelled secrets, including NMEA coordinates.
            val normalized = fullLogStars(line).replace("<redacted>", FULL_LOG_MASK)
            val withoutPayload = opaqueValue.find(normalized)?.let {
                normalized.substring(0, it.range.last + 1) + FULL_LOG_MASK
            } ?: normalized
            val marker = location.find(withoutPayload)
            // Do not feed this fixed diagnostic label back through the generic gps= field rule.
            // The prefix can still contain private fields and must be filtered on its own.
            if (marker != null) {
                return redact(withoutPayload.substring(0, marker.range.first)) +
                    "Last known location: " + FULL_LOG_MASK
            }
            val withoutNmea = nmea.replace(LogMasking.maskPrivatePositionAndPhone(withoutPayload), FULL_LOG_MASK)
            val withoutUrls = url.replace(withoutNmea) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutContacts = email.replace(internationalPhone.replace(withoutUrls, FULL_LOG_MASK), FULL_LOG_MASK)
            val withoutNumbers = phoneNumber.replace(withoutContacts) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutCoordinates = coordinatePair.replace(withoutNumbers) { it.groupValues[1] + FULL_LOG_MASK }
            val withoutTextFields = freeTextField.replace(withoutCoordinates, ::maskField)
            val fieldsMasked = fields.replace(withoutTextFields, ::maskField)
            val diagnosticSession = linkDiagnosticSession.find(fieldsMasked)?.groups?.get(1)?.range
            val withoutFields = session.replace(fieldsMasked) {
                if (it.range == diagnosticSession) it.value else maskField(it)
            }
            val withoutTransport = usbTransport.replace(vehicleId.replace(appleDeviceId.replace(withoutFields, FULL_LOG_MASK), FULL_LOG_MASK)) {
                it.groupValues[1] + FULL_LOG_MASK
            }
            val withoutUuids = uuid.replace(withoutTransport, FULL_LOG_MASK)
            val withoutMacs = partialMac.replace(mac.replace(withoutUuids, FULL_LOG_MASK), FULL_LOG_MASK)
            val withoutIpv6 = ipv6.replace(withoutMacs) {
                val address = it.value.substringBefore('%')
                if (address.contains("::") || address.count { char -> char == ':' } >= 6) FULL_LOG_MASK else it.value
            }
            val withoutIps = ipv4.replace(withoutIpv6) {
                if (it.value.split('.').all { octet -> (octet.toIntOrNull() ?: -1) in 0..255 }) FULL_LOG_MASK else it.value
            }
            // A subnet written as its first three parts and "*" ("Scanning subnet: a.b.c.*").
            val withoutSubnets = ipv4Subnet.replace(withoutIps) {
                if (it.value.removeSuffix(".*").split('.').all { octet -> (octet.toIntOrNull() ?: -1) in 0..255 }) FULL_LOG_MASK else it.value
            }
            literals.fold(withoutSubnets) { output, value -> value.replace(output, FULL_LOG_MASK) }
        } catch (_: Exception) {
            // Never fall back to returning raw log content.
            "[log line omitted for privacy]"
        }
    }

    private companion object {
        const val MAX_LINE_LENGTH = 16_384

        fun literalPatterns(values: List<String>, pattern: (String) -> String): List<Pair<Regex, Int>> =
            values.filter { it.isNotBlank() && it.length >= 4 }.distinct()
                .map { Regex(pattern(it), setOf(RegexOption.IGNORE_CASE)) to it.length }

        /**
         * Masks a field's value, except a state that cannot identify anyone: "location=true" or
         * "speed=disabled" is a setting, and "name=?" says the name is missing.
         */
        fun maskField(match: MatchResult): String {
            val key = match.groupValues[1]
            val value = match.value.substring(key.length).trim().trim('"', '\'')
            val keep = (sensorKey.containsMatchIn(key) && stateWord.matches(value)) || (nameKey.containsMatchIn(key) && value == "?")
            return if (keep) match.value else key + FULL_LOG_MASK
        }
        val sensorKey = Regex("""(?i)\b(?:location|gps|speed|bearing|heading|altitude|coordinates|latitude|longitude|lat|lon|lng)\b""")
        val stateWord = Regex("""(?i)true|false|on|off|yes|no|enabled|disabled|none|null|unknown|unavailable""")
        val nameKey = Regex("""(?i)name\b""")
        // Consume a quoted value including escaped quotes, a bracketed address such as host=[fe80::1],
        // or a plain field value.
        const val VALUE = """("(?:[^"\\]++|\\.)*+(?:"|$)|'(?:[^'\\]++|\\.)*+(?:'|$)|\[[^\]\s]{1,200}]|[^\s,;}\]]+)"""
        val location = Regex("""(?i)\blast known location\b""")
        // Keep the trace tag, parameter ID and field name, not the value. Frame direction, ID,
        // endpoint name and sizes remain available in the separate frame-summary line.
        val opaqueValue = Regex(
            """(?i)(?:\braw[-_]body\s*=\s*|\bNMEA\s*[=:]\s*|(?:^|:\s+|\b(?:CP|AA|CL)\s+[VDIWEFA-]\s+)\s*\[\d+]\s+[A-Za-z][\w .-]{0,100}:\s*)""",
        )
        val nmea = Regex("""(?i)\$(?:GP|GN|GL|GA|GB|BD|QZ|GI|P)[A-Z0-9]{2,12},[^\r\n]*""")
        val url = Regex("""(?i)\b((?:https?|ftp|rtsp|content|file)://)[^\s"'<>]+""")
        val internationalPhone = Regex("""(?<![\w+])\+[1-9][0-9]{0,2}(?:[ .()-]?[0-9]){7,14}(?![0-9])""")
        val email = Regex("""(?i)\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b""")
        val partialMac = Regex("""(?i)(?:…|\.{3})[0-9a-f]{4,12}\b""")
        val phoneNumber = Regex("""(?i)(\b(?:phone[\s_-]*number|msisdn|telephone|mobile[\s_-]*number)["']?\s*[=:]\s*)\+?[0-9(][0-9(). \t-]{3,26}[0-9)](?=\s|[,;}\]]|$)""")
        val coordinatePair = Regex("""(?i)(\b(?:location|coordinates|gps)["']?\s*[=:]\s*)[\[(]?\s*[-+]?[0-9]{1,3}(?:\.[0-9]+)?\s*[,/]\s*[-+]?[0-9]{1,3}(?:\.[0-9]+)?\s*[\])]?(?=\s|[,;}\]]|$)""")
        val freeTextField = Regex(
            """(?i)(\b(?:name|ssid|(?:device|phone|car|adapter|contact|network|owner|account|user|song)[\s_-]*name|(?:track|album)[\s_-]*title|artist[\s_-]*name|message[\s_-]*(?:body|text))\s*=\s*)(?!["'{\[\s*])[^,;}\]\r\n]*?(?=\s+[A-Za-z][\w.-]*\s*=|[,;}\]\r\n]|$)""",
        )
        val fields = Regex(
            """(?i)(\b(?:ssl[\s_.-]*session(?:[\s_.-]*id)?|passphrase|password|passwd|psk|pwd|seed|session[\s_-]*key|private[\s_-]*key|secret|token|mfi[\s_-]*(?:data|certificate|signature)|authorization|api[\s_-]*key|access[\s_-]*token|refresh[\s_-]*token|cookie|location|latitude|longitude|lat|lon|lng|altitude|speed|bearing|heading|coordinates|gps|phone[\s_-]*number|msisdn|telephone|mobile[\s_-]*number|(?:contact|subscriber|owner|account|user)[\s_-]*(?:name|id)|e[\s_-]*mail|message[\s_-]*(?:body|text)|track[\s_-]*title|song[\s_-]*name|album[\s_-]*title|artist[\s_-]*name|artwork|ssid|bssid|network[\s_-]*name|wifi[\s_-]*mac|mac[\s_-]*address|bt[\s_-]*address|addr(?:ess)?|hostname|host|device[\s_-]*name|phone[\s_-]*name|car[\s_-]*name|adapter[\s_-]*name|name|imei|imsi|meid|iccid|eid|vin|udid|bluetooth[\s_-]*id|client[\s_-]*uuid|(?:stream[\s_-]*)?connection[\s_-]*id|advertising[\s_-]*id|android[\s_-]*id|device[\s_-]*id|serial(?:[\s_-]*(?:no|number))?|session[\s_-]*id|rtsp[\s_.-]*session|airplay[\s_.-]*session)["']?\s*[=:]\s*)""" + VALUE,
        )
        // Exempt only the exact synthetic field immediately after the origin.
        val linkDiagnosticSession = Regex(
            """(?:^|\s)(?:CarLink-AA2: link (?:start|live|trigger) origin=[a-z0-9-]{1,36}|WifiDirectManager: p2p call=[a-zA-Z0-9]+ reason=[a-z0-9-]+) (session=(?:none|#s[1-9][0-9]{0,9}))(?=\s|$)"""
        )
        // A bare "session" is a field only as session=… or a quoted key. "CarLink-Session: start" (a
        // logcat tag) and "Route guidance this session: 0x5201=0" are prose; masking them hid the first word.
        val session = Regex("""(?i)((?:(?<![-\w.])session\s*=|["']session["']\s*[=:])\s*)""" + VALUE)
        // An iPhone reports its USB serial (its device ID) as "usb=" in the transport-identifier
        // message. Mask a serial-shaped value; keep states such as "usb=false" and "usb=[identifier]".
        val usbTransport = Regex("""(?i)(\busb(?:[\s_-]*transport)?(?:[\s_-]*id(?:entifier)?)?["']?\s*[=:]\s*)(?=[0-9a-f-]{12,})[0-9a-f-]+(?![\w-])""")
        // An Apple device ID anywhere, with or without its dash: 00008140-001E24C43EC2801C.
        // A vehicle identification number anywhere, whatever field carries it (a head unit stores it
        // as fce_vin_info=…): 17 capitals and digits without I, O or Q, with at least one of each.
        val vehicleId = Regex("""(?<![A-Za-z0-9])(?=[A-HJ-NPR-Z0-9]*[0-9])(?=[A-HJ-NPR-Z0-9]*[A-HJ-NPR-Z])[A-HJ-NPR-Z0-9]{17}(?![A-Za-z0-9])""")
        val appleDeviceId = Regex("""(?i)(?<![0-9a-f])0000[0-9a-f]{4}-?[0-9a-f]{16}(?![0-9a-f])""")
        val uuid = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
        // Android ICU treats "[:", inside a character class, as POSIX syntax. Keep "-" first.
        val mac = Regex("""(?i)(?<![0-9a-f:])(?:[0-9a-f]{2}[-:]){5}[0-9a-f]{2}(?![0-9a-f:])""")
        val ipv6 = Regex("""(?i)(?<![0-9a-f:.])(?=[0-9a-f:]*:[0-9a-f:]*:)(?:[0-9a-f]{0,4}:){2,7}(?:[0-9a-f]{0,4}(?:\.[0-9]{1,3}){3}|[0-9a-f]{0,4})(?:%[\w.-]+)?(?![0-9a-f:])""")
        val ipv4 = Regex("""(?<![0-9.])(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?![0-9.])""")
        val ipv4Subnet = Regex("""(?<![0-9.])(?:[0-9]{1,3}\.){3}\*""")
    }
}

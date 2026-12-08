package com.carlink.app.diagnostics

import java.net.InetAddress
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** One pseudonymization key for all sections of a report. */
internal class ExportLogPrivacy {
    private val mac = Mac.getInstance("HmacSHA256").apply {
        val key = ByteArray(32)
        SecureRandom().nextBytes(key)
        init(SecretKeySpec(key, "HmacSHA256"))
        key.fill(0)
    }

    fun redact(line: String): String {
        location.find(line)?.let {
            return line.substring(0, it.range.first) + "Last known location: [removed]"
        }
        val withoutSecrets = secret.replace(line) { "${it.groupValues[1]}=[removed]" }
        val withNames = name.replace(withoutSecrets) {
            val field = it.groupValues[1]
            val type = if (field.equals("ssid", true) || field.equals("networkName", true)) "wifi" else "device"
            "$field=${alias(type, it.groupValues[2].trim('\'', '\"'))}"
        }
        val withSessions = session.replace(withNames) {
            "${it.groupValues[1]}=${alias("session", it.groupValues[2].trim('\'', '\"'))}"
        }
        val withUuids = uuid.replace(withSessions) { alias("uuid", it.value.lowercase(Locale.ROOT)) }
        val withMacs = bt.replace(withUuids) { alias("mac", it.value.replace('-', ':').lowercase(Locale.ROOT)) }
        val withIpv6 = ipv6.replace(withMacs) {
            val address = it.value.substringBefore('%')
            if (!address.contains("::") && address.count { char -> char == ':' } < 6) return@replace it.value
            val normalized = runCatching { InetAddress.getByName(address).hostAddress }.getOrNull()
            if (normalized == null) it.value else alias("ip", normalized)
        }
        return ipv4.replace(withIpv6) {
            if (it.value.split('.').all { octet -> octet.toInt() in 0..255 }) alias("ip", it.value) else it.value
        }
    }

    private fun alias(type: String, value: String): String {
        val digest = mac.doFinal(value.toByteArray(Charsets.UTF_8))
        return "$type#" + digest.take(4).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    }

    private companion object {
        const val VALUE = """("[^"]*"|'[^']*'|[^\s,;}\]]+)"""
        val location = Regex("""(?i)\blast known location\b""")
        val secret = Regex(
            """(?i)\b(ssl[\s_-]*session[\s_-]*id|passphrase|password|passwd|psk|pwd|seed|session[\s_-]*key|private[\s_-]*key|secret|token|mfi[\s_-]*(?:data|certificate|signature)|latitude|longitude|lat|lon|lng|altitude|speed|bearing|heading|coordinates|gps|phone[\s_-]*number|contact[\s_-]*name|message[\s_-]*body|track[\s_-]*title|song[\s_-]*name|artwork)\s*[=:]\s*$VALUE""",
        )
        val name = Regex("""(?i)\b(ssid|networkName|device[\s_-]*name|phone[\s_-]*name|car[\s_-]*name|adapter[\s_-]*name|name)\s*[=:]\s*$VALUE""")
        val session = Regex("""(?i)\b(session[\s_-]*id|rtsp[\s_-]*session|airplay[\s_-]*session|session)\s*[=:]\s*$VALUE""")
        val uuid = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
        val bt = Regex("""(?i)(?<![0-9a-f:])(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}(?![0-9a-f:])""")
        val ipv6 = Regex("""(?i)(?<![0-9a-f:.])(?=[0-9a-f:]*:[0-9a-f:]*:)(?:[0-9a-f]{0,4}:){2,7}(?:[0-9a-f]{0,4}(?:\.\d{1,3}){3}|[0-9a-f]{0,4})(?:%[\w.-]+)?(?![0-9a-f:])""")
        val ipv4 = Regex("""(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])""")
    }
}

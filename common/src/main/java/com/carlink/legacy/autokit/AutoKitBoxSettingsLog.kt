package com.carlink.legacy.autokit

/**
 * CarLink 10180, diagnostic only: what the box says in its settings messages, without anything
 * personal. Car logs 2026-12-21 (10178): an iPhone that worked with this box before gets as far as
 * Bluetooth and phone type 3, then the box reports phase 13 and drops it, every time; the box's
 * 133-byte message before each try was logged by size only. Here each key is listed; numbers and
 * true/false are shown, text only for keys that name a type, mode or version (other text shows its
 * length), so names, addresses and serial numbers never reach the log.
 */
object AutoKitBoxSettingsLog {
    private val PAIR = Regex("\"([^\"\\\\]{1,40})\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|-?[0-9][0-9.eE+-]*|true|false|null|\\{|\\[)")
    private val SHOWN_TEXT = Regex("(?i)(type|mode|version|ver|state|status|phase)$")
    private val SAFE_TEXT = Regex("[A-Za-z0-9 ._-]{0,24}")

    fun summary(payload: ByteArray): String {
        val text = String(payload, Charsets.UTF_8)
        val parts = PAIR.findAll(text).take(MAX_KEYS).map { m ->
            val key = m.groupValues[1]
            val raw = m.groupValues[2]
            val value = when {
                raw == "{" -> "{...}"
                raw == "[" -> "[...]"
                !raw.startsWith("\"") -> raw
                else -> {
                    val inner = raw.substring(1, raw.length - 1)
                    if (SHOWN_TEXT.containsMatchIn(key) && SAFE_TEXT.matches(inner)) "\"" + inner + "\"" else "text(" + inner.length + ")"
                }
            }
            "$key=$value"
        }.toList()
        return if (parts.isEmpty()) "no keys" else parts.joinToString(" ")
    }

    private const val MAX_KEYS = 40
}

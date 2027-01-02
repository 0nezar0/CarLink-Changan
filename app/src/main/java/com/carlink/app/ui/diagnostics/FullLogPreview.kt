package com.carlink.app.ui.diagnostics

import com.carlink.app.diagnostics.GitHubIssueReport
import com.carlink.app.diagnostics.fullLogStars

private val connectionEntry = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}  (CP|AA|CL) .  ")
private val laterSections = setOf(
    "==== System log (CarLink processes) ====",
    "==== Wheel and media keys (system log, as far back as it goes) ====",
)

/**
 * Recent connection events for the full-log window, newest first. [cleaned] is what
 * exportCleanLog returned; it is cleaned again here before anything is shortened.
 * The phone page and Copy still receive the complete export.
 */
internal fun fullLogPreview(cleaned: String): String {
    val entries = ArrayDeque<MutableList<String>>()
    var current: MutableList<String>? = null
    for (line in cleaned.lineSequence()) {
        if (line in laterSections || line.startsWith("==== Bluetooth stack log (Android-authorized view) ====")) break
        if (connectionEntry.containsMatchIn(line)) {
            current = mutableListOf(line)
            entries.addLast(current)
            if (entries.size > 150) entries.removeFirst()
        } else if (current != null && line.isNotBlank()) {
            current.add(line)
        }
    }
    val selected = StringBuilder()
    var count = 0
    outer@ for (entry in entries.reversed()) {
        val clean = fullLogStars(GitHubIssueReport.clean(entry.joinToString("\n"), emptyList()))
        for (line in clean.lineSequence()) {
            if (count >= 150) break@outer
            val separator = if (selected.isEmpty()) "" else "\n"
            val remaining = 30_000 - selected.length - separator.length
            if (remaining <= 0) break@outer
            selected.append(separator)
            if (line.length > remaining) {
                selected.append(line.take(remaining))
                break@outer
            }
            selected.append(line)
            count++
        }
    }
    return selected.toString()
}

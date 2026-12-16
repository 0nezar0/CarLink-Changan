package com.carlink.core.diagnostics

/**
 * This process's id and short name for carlink.log lines: `pid=3632 proc=main` or `pid=3954 proc=aa`.
 *
 * A car log (CS75 Plus, 2026-12-16) showed two session counters (`#s2` connected, then `start … #s1`)
 * and two Bluetooth report counters after a quick boot, and Android's own log only keeps the newest
 * minute and can drop lines. The process id inside the line tells whether two processes wrote them.
 * Ids and process names only: nothing personal.
 */
object ProcessTag {
    /** Empty until [install] runs (unit tests, code before `Application.onCreate`): lines stay as they were. */
    @Volatile var current: String = ""
        private set

    /** Called once per process from `CarLinkCore.install`. */
    fun install(pid: Int, processName: String, packageName: String) {
        current = format(pid, processName, packageName)
    }

    /** `pid=<pid> proc=<main | the part after ':'>`. */
    fun format(pid: Int, processName: String, packageName: String): String {
        val name = processName.trim()
        val short = when {
            name.isEmpty() -> "unknown"
            name == packageName -> "main"
            name.startsWith("$packageName:") -> name.substringAfter(':')
            else -> name.substringAfterLast(':').replace(Regex("\\s+"), "_")
        }
        return "pid=$pid proc=$short"
    }

    /**
     * The first carlink.log line of a main process: a quick boot that keeps the old process writes
     * none, a new process does. [uptimeMillis] counts deep sleep (elapsedRealtime) and [bootCount]
     * (Settings.Global.BOOT_COUNT, -1 when unreadable) stays the same over a quick boot.
     */
    fun startLine(tag: String, processAgeMillis: Long, uptimeMillis: Long, bootCount: Int): String =
        "process started ${tag.ifEmpty { "pid=? proc=?" }} uptime=${uptimeMillis / 1000}s boot=$bootCount age=${processAgeMillis.coerceAtLeast(0)}ms"

    /** [line] followed by [tag] (after any `#s<n>`, so session parsers read the line as before). */
    fun append(line: String, tag: String = current): String = if (tag.isEmpty()) line else "$line $tag"
}

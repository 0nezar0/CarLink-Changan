package com.carlink.legacy.update

import com.shilapi.xcertplay.host.R
import java.io.File
import java.security.MessageDigest

internal enum class LegacyUpdateError(val message: Int, val canRetry: Boolean, val keepsApk: Boolean = false) {
    DOWNLOAD(R.string.carlink_update_error_download, true),
    CHECKSUM(R.string.carlink_update_error_checksum, false),
    UNREADABLE(R.string.carlink_update_error_unreadable, false),
    PACKAGE(R.string.carlink_update_error_package, false),
    NOT_NEWER(R.string.carlink_update_error_not_newer, false),
    SIGNER(R.string.carlink_update_error_signer, false),
    INSTALL(R.string.carlink_update_error_install, true, true),
}

internal class LegacyUpdateException(val error: LegacyUpdateError) : java.io.IOException(error.name)

/** Display and scheduling rules shared by Lite's updater and its About row. */
internal object LegacyUpdateRules {
    const val CHECK_INTERVAL = 6 * 60 * 60 * 1000L
    const val RETRY_INTERVAL = 5 * 60 * 1000L

    private val VERSION = Regex("""(?<![0-9.])[vV]?([0-9]+\.[0-9]+(?:\.[0-9]+)?)(?![0-9.])""")

    /** Only the number comes from a release title; the app name is always CarLinkBox Lite's own. */
    fun version(title: String, fallback: String): String {
        val m = VERSION.find(title) ?: return fallback
        return "v" + m.groupValues[1]
    }

    fun due(now: Long, lastSuccess: Long, lastAttempt: Long): Boolean {
        if (lastSuccess > 0 && lastAttempt <= lastSuccess) {
            return now < lastSuccess || now - lastSuccess >= CHECK_INTERVAL
        }
        if (lastAttempt <= 0) return true
        return now < lastAttempt || now - lastAttempt >= RETRY_INTERVAL
    }

    fun downloadError(error: Throwable): LegacyUpdateError {
        if (error is LegacyUpdateException) return error.error
        return when (error.message) {
            "Downloaded APK size or SHA-256 does not match the published release",
            "APK exceeds its declared size" -> LegacyUpdateError.CHECKSUM
            else -> LegacyUpdateError.DOWNLOAD
        }
    }

    fun checkError(error: Throwable): Int {
        val messages = generateSequence(error) { it.cause }.take(8).map { it.message.orEmpty() }.toList()
        return when {
            messages.any { it == "Update server returned HTTP 403" || it == "Update server returned HTTP 429" } ->
                R.string.carlink_about_updates_rate_limited
            messages.any { it == "Update server returned HTTP 404" } -> R.string.carlink_about_updates_not_found
            else -> R.string.carlink_about_updates_failed
        }
    }

    fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest()
    }

    fun plainNotes(markdown: String): String {
        val out = ArrayList<String>()
        for (raw in markdown.replace("\r\n", "\n").lines()) {
            if (raw.trim() == "<!-- more -->") break
            var line = raw.trim()
            if (line.startsWith("#")) {
                val rest = line.trimStart('#')
                if (rest.startsWith(" ")) line = rest.trim()
            }
            if (line.equals("What's new", true) || line.equals("What’s new", true)) {
                if (out.all { it.isBlank() }) continue
            }
            if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ")) {
                line = "• " + line.substring(2).trimStart()
            }
            line = line.replace(Regex("""\*\*(.+?)\*\*"""), "\$1")
                .replace(Regex("""__(.+?)__"""), "\$1")
                .replace(Regex("""!?\[([^\]]*)]\([^)]*\)"""), "\$1")
                .replace('\u0060'.toString(), "")
            if (line.isNotEmpty() || (out.isNotEmpty() && out.last().isNotEmpty())) out.add(line)
        }
        val text = out.joinToString("\n").trim()
        return if (text.length <= 4000) text else text.take(4000).trimEnd() + "…"
    }
}

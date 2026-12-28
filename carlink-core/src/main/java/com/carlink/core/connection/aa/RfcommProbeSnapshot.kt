package com.carlink.core.connection.aa

import android.content.Context
import android.provider.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Latest completed RFCOMM probe, independent of DiAuto rotation and process lifetime. */
object RfcommProbeSnapshot {
    private const val FILE = "aa-rfcomm-probe.txt"
    private const val MAX_BYTES = 32 * 1024

    internal fun capture(context: Context, detail: String?): String? {
        if (detail.isNullOrBlank() || detail.length > MAX_BYTES / 2) return null
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        val boot = bootCount(context)?.toString() ?: "unknown"
        return "captured=$stamp boot=$boot\n$detail"
    }

    internal fun save(dir: File, snapshot: String): Boolean = runCatching {
        require(snapshot.toByteArray(Charsets.UTF_8).size in 1..MAX_BYTES)
        val temp = File.createTempFile("rfcomm-probe-", ".tmp", dir)
        try {
            temp.writeText(snapshot)
            temp.renameTo(File(dir, FILE))
        } finally {
            temp.delete()
        }
    }.getOrDefault(false)

    internal fun read(dir: File): String? = runCatching {
        val file = File(dir, FILE)
        if (file.length() !in 1L..MAX_BYTES.toLong()) null else file.readText().takeIf { it.isNotBlank() }
    }.getOrNull()

    fun format(context: Context, advancedEnabled: Boolean = true): String {
        val saved = read(context.filesDir) ?: return missingResult(advancedEnabled)
        val capturedBoot = saved.lineSequence().first().substringAfter("boot=", "").toIntOrNull()
        val currentBoot = bootCount(context)
        val whenSaved = if (capturedBoot == null || currentBoot == null) "boot not verified"
            else if (capturedBoot == currentBoot) "this boot" else "earlier boot"
        val savedBlock = "RFCOMM listener probe ($whenSaved):\n$saved"
        return if (!advancedEnabled && whenSaved != "this boot") {
            missingResult(advancedEnabled = false) + "\n\n" + savedBlock
        } else savedBlock
    }

    internal fun missingResult(advancedEnabled: Boolean): String = if (advancedEnabled) {
        "RFCOMM listener probe: no saved result"
    } else "RFCOMM listener probe:\n(advanced diagnostics off: not run)"

    private fun bootCount(context: Context): Int? = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }
    }.getOrNull()
}

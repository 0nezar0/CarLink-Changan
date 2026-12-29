package com.carlink.legacy.diagnostics

import android.content.Context
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.LogExporter
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.autokit.LegacyBoxLog
import com.carlink.legacy.ui.LegacySettingsPrefs

/**
 * Diagnostics › Advanced diagnostics: from the next connection attempt the Android Auto receiver logs in
 * detail, and every attempt starts with a check of this device in CarLink's log. Off until switched on.
 */
object AdvancedDiagnostics {
    fun applyAndroidAuto(c: Context, settings: Settings) {
        settings.exporterLogLevel = if (LegacySettingsPrefs.advancedDiagnostics(c)) LogExporter.LogLevel.DEBUG else LogExporter.LogLevel.INFO
        AppLog.init(settings, c.applicationContext)
    }

    /** In CarLink's own log, off the main thread, so it never holds up the connection. */
    fun logStart(c: Context) {
        if (!LegacySettingsPrefs.advancedDiagnostics(c)) return
        Thread({
            runCatching {
                LegacyBoxLog.add("Check", "stereo Bluetooth: ${StereoBluetooth.probe(c)}")
                for (check in LegacyChecks.evaluate(c)) if (check.status != CheckStatus.PASS) LegacyBoxLog.add("Check", "${check.status}: ${check.title}")
            }
        }, "carlink-advanced-checks").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
}

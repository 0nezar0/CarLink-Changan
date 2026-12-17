package com.carlink.core.diagnostics

import android.content.Context
import android.net.Uri
import com.carlink.core.settings.AdvancedDiagnosticsStore

/**
 * A one-time description of the head unit's FCE firmware, as [EventLog] lines tagged "FCE". Read only:
 * nothing here calls a service method other than asking its interface name, and nothing is written.
 *
 * Why: on a CS75 Plus 2023 the wheel keys never reach Android (no KeyEvent, no broadcast, 2026-12-11)
 * and the car's Bluetooth music takes the sound from CarLink at every Next. The firmware has FCE
 * services such as `fce_misc_service_source_ctrl` (likely the audio-source manager) and
 * `fce_misc_service_input` (likely the keys). The car's own apps (radio, USB music) must register
 * with them to get the keys and the sound. These lines show the services' interface names, the
 * system apps that talk to them, and any setting named after a source, so a later change can follow
 * the car's own way instead of guessing.
 */
object FceProbe {
    const val TAG = "FCE"
    private const val MAX_COMPONENTS = 30
    private const val MAX_SETTINGS = 30

    val SERVICE_INTEREST = Regex("(?i)fce|source|input|swc|mcu|media|audio|key")
    val PACKAGE_INTEREST = Regex("(?i)fce|music|media|radio|bluetooth|\\.bt|source|carplay|carlife|usb|launcher|swc|mcu")
    val SETTING_INTEREST = Regex("(?i)source|fce|swc|media|music|audio_src|mcu")
    /** The settings the probe still prints: the source stack and its activate/deactivate markers. */
    val SETTING_SOURCE = Regex("(?i)source")
    /** A setting whose name says it identifies the car, the phone or a person: its value is never shown. */
    val SETTING_PRIVATE = Regex("(?i)vin|serial|imei|imsi|meid|iccid|uuid|mac|addr|phone|name|account|user|token|pass|ssid|plate|(^|[_.-])(sn|id)([_.-]|$)")

    /** A setting's value as the log shows it: hidden for a private name, else as [CarKeyWatch.value]. */
    fun settingValue(key: String, value: String?): String =
        if (SETTING_PRIVATE.containsMatchIn(key)) "****" else CarKeyWatch.value(value)

    /** "pkg.Service" becomes "Service"; a class outside the package keeps its full name. */
    fun shortName(packageName: String, className: String): String =
        if (className.startsWith("$packageName.")) className.removePrefix("$packageName.") else className

    /** "services: A, B, C" with at most [MAX_COMPONENTS] names, sorted, and a count of the rest. */
    fun components(kind: String, packageName: String, classNames: List<String>): String? {
        if (classNames.isEmpty()) return null
        val names = classNames.map { shortName(packageName, it) }.distinct().sorted()
        val shown = names.take(MAX_COMPONENTS).joinToString(", ")
        val more = if (names.size > MAX_COMPONENTS) " +${names.size - MAX_COMPONENTS} more" else ""
        return "$kind: $shown$more"
    }

    /** Once per activation, for an attempt that started with the option enabled. */
    fun runOnce(context: Context, activation: String) {
        val app = context.applicationContext
        if (!AdvancedDiagnosticsStore(app.filesDir).claim(AdvancedDiagnosticsStore.Probe.FCE, activation)) return
        Thread({ runCatching { report(app) } }, "carlink-fce-probe").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun report(app: Context) {
        // Interfaces first and nothing already known (service and app lists): the full log keeps only
        // CarLink's last 400 lines, and in 2.0.20 the app lists pushed the source commands out of it.
        EventLog.add(TAG, "describing the head unit's source and key commands (read only)")
        FceInterfaces.report(app)
        settings(app, "system")
        settings(app, "global")
        EventLog.add(TAG, "done")
    }

    private fun settings(app: Context, table: String) {
        val found = runCatching {
            app.contentResolver.query(Uri.parse("content://settings/$table"), arrayOf("name", "value"), null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val key = c.getString(0) ?: continue
                        if (SETTING_SOURCE.containsMatchIn(key)) add(key to c.getString(1))
                    }
                }
            }.orEmpty()
        }.getOrElse { EventLog.add(TAG, "settings $table unreadable ${it.javaClass.simpleName}"); return }
        found.sortedBy { it.first }.take(MAX_SETTINGS).forEach { (key, value) ->
            EventLog.add(TAG, "setting $table $key=${settingValue(key, value)}")
        }
        if (found.size > MAX_SETTINGS) EventLog.add(TAG, "settings $table +${found.size - MAX_SETTINGS} more")
    }
}

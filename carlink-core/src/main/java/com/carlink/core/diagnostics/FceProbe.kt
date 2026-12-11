package com.carlink.core.diagnostics

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import java.util.concurrent.atomic.AtomicBoolean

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
    private const val MAX_SERVICES = 40
    private const val MAX_PACKAGES = 30
    private const val MAX_COMPONENTS = 30
    private const val MAX_SETTINGS = 30

    val SERVICE_INTEREST = Regex("(?i)fce|source|input|swc|mcu|media|audio|key")
    val PACKAGE_INTEREST = Regex("(?i)fce|music|media|radio|bluetooth|\\.bt|source|carplay|carlife|usb|launcher|swc|mcu")
    val SETTING_INTEREST = Regex("(?i)source|fce|swc|media|music|audio_src|mcu")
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

    private val ran = AtomicBoolean(false)

    /** Once per process, on its own thread. */
    fun runOnce(context: Context) {
        if (!ran.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({ runCatching { report(app) } }, "carlink-fce-probe").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun report(app: Context) {
        EventLog.add(TAG, "describing the head unit's firmware (read only)")
        services()
        FceInterfaces.report(app)
        packages(app)
        settings(app, "system")
        settings(app, "global")
        EventLog.add(TAG, "done")
    }

    private fun services() {
        val manager = Class.forName("android.os.ServiceManager")
        val names = runCatching {
            (manager.getMethod("listServices").invoke(null) as? Array<*>)?.mapNotNull { it as? String }.orEmpty()
        }.getOrElse { EventLog.add(TAG, "services unreadable ${it.javaClass.simpleName}"); return }
        val get = manager.getMethod("getService", String::class.java)
        val picked = names.filter { SERVICE_INTEREST.containsMatchIn(it) }.sorted()
        picked.take(MAX_SERVICES).forEach { name ->
            val descriptor = runCatching { (get.invoke(null, name) as? IBinder)?.interfaceDescriptor }
                .fold({ it?.ifEmpty { "<none>" } ?: "<no binder>" }, { "<${it.javaClass.simpleName}>" })
            EventLog.add(TAG, "service $name -> $descriptor")
        }
        if (picked.size > MAX_SERVICES) EventLog.add(TAG, "services +${picked.size - MAX_SERVICES} more")
    }

    @Suppress("DEPRECATION")
    private fun packages(app: Context) {
        val pm = app.packageManager
        val all = runCatching { pm.getInstalledPackages(0) }.getOrElse { EventLog.add(TAG, "packages unreadable"); return }
        val picked = all.filter { info ->
            val system = (info.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
            system && PACKAGE_INTEREST.containsMatchIn(info.packageName)
        }.sortedBy { it.packageName }
        picked.take(MAX_PACKAGES).forEach { brief ->
            val name = brief.packageName
            val info = runCatching {
                pm.getPackageInfo(name, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)
            }.getOrNull()
            EventLog.add(TAG, "package $name ${brief.versionName ?: ""}".trimEnd())
            if (info == null) return@forEach
            components("services", name, info.services.orEmpty().map { it.name })?.let { EventLog.add(TAG, "  $it") }
            components("receivers", name, info.receivers.orEmpty().map { it.name })?.let { EventLog.add(TAG, "  $it") }
            components("providers", name, info.providers.orEmpty().mapNotNull { it.authority })?.let { EventLog.add(TAG, "  $it") }
        }
        if (picked.size > MAX_PACKAGES) EventLog.add(TAG, "packages +${picked.size - MAX_PACKAGES} more")
    }

    private fun settings(app: Context, table: String) {
        val found = runCatching {
            app.contentResolver.query(Uri.parse("content://settings/$table"), arrayOf("name", "value"), null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val key = c.getString(0) ?: continue
                        if (SETTING_INTEREST.containsMatchIn(key)) add(key to c.getString(1))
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

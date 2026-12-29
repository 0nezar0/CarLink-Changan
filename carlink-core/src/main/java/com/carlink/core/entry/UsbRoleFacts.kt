package com.carlink.core.entry

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.carlink.core.detect.SystemProps
import java.io.File

/**
 * What this stereo tells an ordinary app about its USB roles, for [AiBoxIphoneProbe]. Reads only: the
 * documented Type-C, usb_role and dual_role_usb files, system properties, the last USB_STATE broadcast and
 * names of system apps. No service is called and nothing is written.
 *
 * Allwinner's own `usbc*` folders are different: there, reading a file such as `usb_device` is reported to
 * switch the port. Whether `otg_role` is safe could not be verified, so for those folders only the
 * presence of `otg_role` is reported and no file in them is ever read.
 */
internal object UsbRoleFacts {
    private const val MAX_VALUE = 80
    private const val MAX_APPS = 15
    private const val MANAGE_USB = "android.permission.MANAGE_USB"

    /** Folder under /sys/class, and the files with a documented, passive read. */
    private val CLASSES = mapOf(
        "typec" to listOf("data_role", "power_role", "port_type"),
        "usb_role" to listOf("role"),
        "dual_role_usb" to listOf("supported_modes", "mode", "data_role", "power_role"),
        "udc" to listOf("state", "is_otg"),
    )
    private val ALLWINNER = listOf("devices/soc.0", "devices/soc", "devices/platform/soc", "devices/platform", "devices/platform/soc@03000000", "devices/platform/soc@3000000")
    private val PROPS = listOf("ro.board.platform", "ro.hardware", "sys.usb.controller", "sys.usb.configfs", "sys.usb.config", "sys.usb.state", "persist.sys.usb.config")
    private val APP = Regex("(?i)usb|otg|carplay|carlife|zlink|speedplay")

    fun report(context: Context): List<String> = buildList {
        val pm = context.packageManager
        add("PROVEN Android: usbHost=${pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)} usbAccessory=${pm.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)} " +
            "MANAGE_USB=${if (context.checkSelfPermission(MANAGE_USB) == PackageManager.PERMISSION_GRANTED) "granted" else "not granted"} (Android's port roles need it)")
        add("properties: " + PROPS.joinToString(" ") { "$it=${SystemProps.get(it) ?: "unset"}" })
        add(state(context))
        addAll(roles(File("/sys")))
        add(apps(pm))
    }

    private fun state(context: Context): String = runCatching {
        val last: Intent? = context.registerReceiver(null, IntentFilter("android.hardware.usb.action.USB_STATE"))
        last?.extras?.let { e -> "USB_STATE: " + listOf("connected", "host_connected", "configured").joinToString(" ") { "$it=${e.getBoolean(it)}" } }
    }.getOrNull() ?: "USB_STATE: not available"

    fun roles(sys: File): List<String> = buildList {
        for ((name, files) in CLASSES) {
            val folder = File(sys, "class/$name")
            val entries = folder.list()?.sorted()
            add("/sys/class/$name: " + when {
                entries == null -> if (folder.exists()) "present, not readable by apps" else "absent or hidden from apps"
                entries.isEmpty() -> "empty"
                else -> entries.joinToString("; ") { entry ->
                    entry + files.mapNotNull { f -> value(File(folder, "$entry/$f"))?.let { " $f=$it" } }.joinToString("")
                }
            })
        }
        val allwinner = ALLWINNER.flatMap { base -> File(sys, base).listFiles { f -> "usbc" in f.name }.orEmpty().map { it to "$base/${it.name}" } }
        add("Allwinner USB folders: " + if (allwinner.isEmpty()) "none visible to apps"
            else allwinner.joinToString("; ") { (dir, path) -> "$path otg_role=${if (File(dir, "otg_role").exists()) "present, not read" else "not seen"}" })
        val power = this.any { " power_role=" in it }
        add(if (power) "Type-C power role is listed above; keeping power on while the data role changes is NOT PROVEN by it"
            else "NOT CHECKABLE whether the port can keep powering the box while its data role changes: nothing readable says so")
    }

    /** The configuration and drivers the kernel has for the device at [deviceName] ("/dev/bus/usb/BBB/DDD"). */
    fun usbDevice(deviceName: String, sys: File = File("/sys")): List<String> {
        val (bus, dev) = deviceName.split('/').takeLast(2).map { it.toIntOrNull() }.let { it.getOrNull(0) to it.getOrNull(1) }
        val all = File(sys, "bus/usb/devices").listFiles() ?: return listOf("kernel's view of the device: not readable by apps")
        val dir = all.firstOrNull { ':' !in it.name && value(File(it, "busnum"))?.toIntOrNull() == bus && value(File(it, "devnum"))?.toIntOrNull() == dev }
            ?: return listOf("kernel's view of the device: not found")
        val interfaces = all.filter { it.name.startsWith(dir.name + ":") }.sortedBy { it.name }.map { i ->
            val driver = File(i, "driver").takeIf { it.exists() }?.let { runCatching { it.canonicalFile.name }.getOrNull() } ?: "none"
            "${i.name.substringAfter(':')} alt=${value(File(i, "bAlternateSetting")) ?: "?"} driver=$driver"
        }
        return listOf("kernel's view of the device: configuration=${value(File(dir, "bConfigurationValue")) ?: "?"} speed=${value(File(dir, "speed")) ?: "?"} interfaces=$interfaces")
    }

    private fun value(file: File): String? = runCatching {
        file.inputStream().use { s -> ByteArray(MAX_VALUE).let { b -> s.read(b).takeIf { it > 0 }?.let { String(b, 0, it) } } }
            ?.trim()?.replace(Regex("\\s+"), " ")?.ifEmpty { null }
    }.getOrNull()

    private fun apps(pm: PackageManager): String = runCatching {
        @Suppress("QueryPermissionsNeeded")
        val names = pm.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && APP.containsMatchIn(it.packageName) }
            .map { it.packageName }.sorted()
        "system apps with a USB or CarPlay name (names only, none was called): " + names.take(MAX_APPS).joinToString(", ").ifEmpty { "none" } +
            if (names.size > MAX_APPS) " +${names.size - MAX_APPS} more" else ""
    }.getOrElse { "system apps: not readable" }
}

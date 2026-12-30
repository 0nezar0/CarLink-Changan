package com.carlink.legacy.aibox

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.widget.Toast
import com.carlink.legacy.autokit.LegacyBoxLog
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb
import com.shilapi.xcertplay.host.R
import kotlin.system.exitProcess

/**
 * USB permission for an AI Box on head units that never show Android's question, as modern CarLink does:
 * through the head unit's own ADB, which the driver allowed once in Settings. A connection never asks for
 * that approval; without it the normal question is used.
 *
 * Android 8 and 9 let ADB grant this. Older versions do only where ADB runs as root, as on many cheap
 * head units, so it is tried there too. Android 10 and later refuse it.
 */
object AiBoxUsbGrant {
    internal const val HEADER = "CARLINK_AIBOX_GRANT"
    enum class Access { READY, NOT_APPROVED, UNAVAILABLE }

    private const val QUESTION_WAIT_MILLIS = 10_000L
    private val running = HashSet<String>()

    internal fun supported(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk <= Build.VERSION_CODES.P

    /** Whether CarLink's ADB key is trusted here. [ask], only for the driver's own tap, may raise Android's question. Blocking. */
    fun access(context: Context, ask: Boolean): Access {
        if (!supported()) return Access.UNAVAILABLE
        return when (runCatching { LocalAdb(AdbKeys.load(context.applicationContext)).use { it.connect(mayAsk = ask) } }.getOrNull()) {
            LocalAdb.Access.READY -> Access.READY
            LocalAdb.Access.NOT_APPROVED -> Access.NOT_APPROVED
            else -> Access.UNAVAILABLE
        }
    }

    /**
     * The Android Auto receiver needs permission for [device]: true when this takes care of it and calls
     * [done] on the main thread, false when it is no box or cannot be tried here.
     */
    fun request(context: Context, device: UsbDevice, done: (Boolean) -> Unit): Boolean {
        val app = context.applicationContext
        if (!supported() || !LegacyAiBoxMode.isEnabled(app) || !LegacyAiBoxMode.isCandidate(device.vendorId, device.productId)) return false
        if (!synchronized(running) { running.add(device.deviceName) }) return true // the first request answers
        Thread({
            val granted = runCatching { grant(app, device) }.getOrDefault(false)
            LegacyBoxLog.add("AiBox", "USB permission through ADB granted=$granted")
            synchronized(running) { running.remove(device.deviceName) }
            // Not a field: the tool below runs this class where there is no main thread yet.
            val main = Handler(Looper.getMainLooper())
            main.post { done(granted) }
            // Android's own question comes next. Where it never shows, only the driver can go on.
            if (!granted) main.postDelayed({ if (stillWithoutPermission(app, device.deviceName)) {
                LegacyBoxLog.add("AiBox", "no USB permission, Android's question had no answer")
                Toast.makeText(app, R.string.carlink_box_adb_needed, Toast.LENGTH_LONG).show()
            } }, QUESTION_WAIT_MILLIS)
        }, "carlink-aibox-grant").start()
        return true
    }

    private fun grant(app: Context, device: UsbDevice): Boolean {
        val usb = app.getSystemService(Context.USB_SERVICE) as UsbManager
        // The exact box: with two alike it is not clear which one is meant.
        if (usb.deviceList.values.count { it.vendorId == device.vendorId && it.productId == device.productId } != 1) return false
        LocalAdb(AdbKeys.load(app)).use { adb ->
            val access = adb.connect(mayAsk = false)
            if (access != LocalAdb.Access.READY) {
                LegacyBoxLog.add("AiBox", "ADB here: $access")
                return false
            }
            adb.shell(command(app.applicationInfo.sourceDir, app.packageName, app.applicationInfo.uid, device.vendorId, device.productId), 10_000)
        }
        return usb.hasPermission(device)
    }

    internal fun stillWithoutPermission(app: Context, name: String): Boolean {
        val usb = app.getSystemService(Context.USB_SERVICE) as UsbManager
        return usb.deviceList[name]?.let { !usb.hasPermission(it) } ?: false
    }

    internal fun command(apk: String, packageName: String, uid: Int, vendorId: Int, productId: Int): String {
        require(allowed(packageName, uid, vendorId, productId))
        return "CLASSPATH='" + apk.replace("'", "'\"'\"'") + "' app_process /system/bin ${AiBoxUsbGrantTool::class.java.name} " +
            "$packageName $uid $vendorId $productId"
    }

    internal fun allowed(packageName: String, uid: Int, vendorId: Int, productId: Int): Boolean =
        packageName.matches(Regex("com\\.carlink\\.app\\.legacy(\\.[a-zA-Z0-9_]+)*")) && uid >= Process.FIRST_APPLICATION_UID &&
            LegacyAiBoxMode.isCandidate(vendorId, productId)
}

/** Runs outside the app, as ADB's user: gives this app, and only it, the one attached box. */
object AiBoxUsbGrantTool {
    @JvmStatic
    fun main(args: Array<String>) {
        Thread({ Thread.sleep(9_000); exitProcess(2) }, "carlink-grant-deadline").apply { isDaemon = true; start() }
        val result = try {
            grant(args[0], args[1].toInt(), args[2].toInt(), args[3].toInt())
        } catch (error: Throwable) {
            error.javaClass.simpleName
        }
        println("${AiBoxUsbGrant.HEADER}|$result")
        exitProcess(0)
    }

    @SuppressLint("PrivateApi")
    private fun grant(packageName: String, uid: Int, vendorId: Int, productId: Int): String {
        if (Process.myUid() != 0 && Process.myUid() != 2000) return "NOT_ADB"
        if (!AiBoxUsbGrant.allowed(packageName, uid, vendorId, productId)) return "DENIED"
        runCatching { @Suppress("DEPRECATION") Looper.prepareMainLooper() }
        val thread = Class.forName("android.app.ActivityThread")
        val context = thread.getMethod("getSystemContext").invoke(thread.getMethod("systemMain").invoke(null)) as Context
        if (packageName !in context.packageManager.getPackagesForUid(uid).orEmpty()) return "DENIED"
        val box = (context.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values
            .filter { it.vendorId == vendorId && it.productId == productId }.singleOrNull() ?: return "NO_DEVICE"
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
            .invoke(null, Context.USB_SERVICE) as? IBinder ?: return "NO_SERVICE"
        val usb = Class.forName("android.hardware.usb.IUsbManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        Class.forName("android.hardware.usb.IUsbManager")
            .getMethod("grantDevicePermission", UsbDevice::class.java, Integer.TYPE).invoke(usb, box, uid)
        return "GRANTED"
    }
}

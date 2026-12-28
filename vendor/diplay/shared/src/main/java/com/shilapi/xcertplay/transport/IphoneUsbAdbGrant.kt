package com.shilapi.xcertplay.transport

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb
import java.lang.reflect.InvocationTargetException
import kotlin.system.exitProcess

private const val FIRST_APPLICATION_UID = 10_000

/** Grants iPhone USB access when Android 7.1 through 9 has no permission activity to show. */
internal object IphoneUsbAdbGrant {
    internal const val HEADER = "DIPLAY_USB_GRANT_V1"
    enum class Code { GRANTED, NO_DEVICE, ADB_UNAVAILABLE, UNSUPPORTED, DENIED, ERROR }

    data class Result(
        val code: Code,
        val attached: Int = 0,
        val granted: Int = 0,
    ) {
        val permissionGranted: Boolean get() = granted > 0
    }

    /** AOSP 8-9 shell has MANAGE_USB; Android 7.1 needs a root or vendor-authorized shell. */
    fun supported(sdk: Int = Build.VERSION.SDK_INT): Boolean =
        sdk in Build.VERSION_CODES.N_MR1..Build.VERSION_CODES.P

    fun grant(context: Context, device: UsbDevice): Result {
        if (device.vendorId != IphoneUsbMatcher.APPLE_VENDOR_ID) return Result(Code.DENIED)
        return grantDevice(context, device)
    }

    // CarLink: the isolated trial may use the existing, already-authorized shell for its observed
    // Android USB identity and the AOA identity reached by the same physical attach.
    internal fun isAiBoxIdentity(packageName: String, vendorId: Int, productId: Int): Boolean =
        // CarLink 10161: also the official package (owner's request); the app side runs only while the
        // driver's AI Box switch is on (AiBoxUsbAdbPermission), and only through an already-approved ADB shell.
        packageName in setOf("com.carlink.app.aiboxtest", "com.carlink.app", "com.carlink.app.hudtest") && vendorId == 0x18d1 &&
            productId in setOf(0x4ee1, 0x2d00, 0x2d01)

    internal fun allowedIdentity(packageName: String, vendorId: Int, productId: Int): Boolean =
        (vendorId == IphoneUsbMatcher.APPLE_VENDOR_ID && productId in 0..0xffff) ||
            isAiBoxIdentity(packageName, vendorId, productId)

    internal fun grantDevice(context: Context, device: UsbDevice): Result {
        if (!supported()) return Result(Code.UNSUPPORTED)
        val app = context.applicationContext
        if (!allowedIdentity(app.packageName, device.vendorId, device.productId)) return Result(Code.DENIED)
        return LocalAdb(AdbKeys.load(app)).use { adb ->
            // Never offer a new key here: a wired connection must not trigger an ADB approval prompt.
            if (adb.connect(mayAsk = false) != LocalAdb.Access.READY) return@use Result(Code.ADB_UNAVAILABLE)
            parse(
                adb.shell(
                    command(
                        app.applicationInfo.sourceDir,
                        app.packageName,
                        app.applicationInfo.uid,
                        device.vendorId,
                        device.productId,
                    ),
                    10_000,
                ),
            )
        }
    }

    internal fun command(
        apk: String,
        packageName: String,
        targetUid: Int,
        vendorId: Int,
        productId: Int,
    ): String {
        require(packageName.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+")))
        require(targetUid >= FIRST_APPLICATION_UID)
        require(allowedIdentity(packageName, vendorId, productId))
        val quotedApk = "'" + apk.replace("'", "'\"'\"'") + "'"
        return "CLASSPATH=$quotedApk app_process /system/bin ${IphoneUsbGrantTool::class.java.name} " +
            "$packageName $targetUid $vendorId $productId"
    }

    internal fun parse(output: String?): Result {
        val fields = output?.trim()?.lineSequence()?.lastOrNull()?.split('|') ?: return Result(Code.ERROR)
        if (fields.size != 4 || fields[0] != HEADER) return Result(Code.ERROR)
        val code = Code.entries.firstOrNull { it.name == fields[1] } ?: return Result(Code.ERROR)
        val counts = fields.drop(2).map { it.toIntOrNull() ?: return Result(Code.ERROR) }
        if (counts.any { it !in 0..16 } || counts[1] > counts[0]) return Result(Code.ERROR)
        if (code == Code.GRANTED && counts[1] == 0) return Result(Code.ERROR)
        return Result(code, counts[0], counts[1])
    }

    internal fun packageMatchesUid(
        packageName: String,
        targetUid: Int,
        packagesForUid: Array<String>?,
    ): Boolean = targetUid >= FIRST_APPLICATION_UID && packageName in packagesForUid.orEmpty()
}

/** Trial-only, narrowly scoped access through the owner's already-approved ADB connection. */
object AiBoxUsbAdbPermission {
    fun isInitialCandidate(context: Context, device: UsbDevice): Boolean =
        com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context) && // CarLink: AI Box switch
            IphoneUsbAdbGrant.isAiBoxIdentity(context.packageName, device.vendorId, device.productId) &&
            device.productId == 0x4ee1 && IphoneUsbAdbGrant.supported()

    fun inspectUi(context: Context): String = UsbPermissionActivityProbe.inspect(context).state.name

    /**
     * CarLink 10162: whether this app's own ADB key is trusted by the head unit, which the AI Box grant
     * needs when no permission dialog appears. [ask] is true only from the driver's explicit settings
     * action (it may show "Allow USB debugging?"); never from a connection. Call off the main thread.
     */
    fun adbAccess(context: Context, ask: Boolean): String {
        if (!IphoneUsbAdbGrant.supported()) return "UNSUPPORTED"
        return runCatching { LocalAdb(AdbKeys.load(context.applicationContext)).use { it.connect(mayAsk = ask).name } }
            .getOrDefault("UNREACHABLE")
    }

    fun tryGrant(context: Context, device: UsbDevice, afterAccessorySwitch: Boolean = false): String {
        if (!com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context)) return "DISABLED" // CarLink: AI Box switch
        if (!IphoneUsbAdbGrant.isAiBoxIdentity(context.packageName, device.vendorId, device.productId)) return "DENIED"
        if (!IphoneUsbAdbGrant.supported()) return "UNSUPPORTED"
        if (afterAccessorySwitch != (device.productId == 0x2d00 || device.productId == 0x2d01)) return "DENIED"
        val usb = context.getSystemService(UsbManager::class.java) ?: return "UNSUPPORTED"
        val selected = usb.deviceList.values.filter { it.vendorId == device.vendorId && it.productId == device.productId }
        if (selected.size != 1 || selected.single().deviceName != device.deviceName) return "AMBIGUOUS_OR_DETACHED"
        return runCatching { IphoneUsbAdbGrant.grantDevice(context, device).code.name }.getOrDefault("ERROR")
    }
}

/**
 * Runs under an already-approved adb shell UID. It grants only attached devices with the exact
 * requested VID/PID to its installed package, restricted to Apple or the isolated AI Box trial.
 */
object IphoneUsbGrantTool {
    private const val ROOT_UID = 0
    private const val SHELL_UID = 2000

    @JvmStatic
    fun main(args: Array<String>) {
        Thread({ Thread.sleep(12_000); exitProcess(2) }, "diplay-usb-grant-deadline")
            .apply { isDaemon = true; start() }
        val result = try {
            execute(args)
        } catch (error: Throwable) {
            IphoneUsbAdbGrant.Result(
                if (unwrap(error) is SecurityException) IphoneUsbAdbGrant.Code.DENIED
                else IphoneUsbAdbGrant.Code.ERROR,
            )
        }
        println("${IphoneUsbAdbGrant.HEADER}|${result.code}|${result.attached}|${result.granted}")
        exitProcess(0)
    }

    @SuppressLint("PrivateApi")
    private fun execute(args: Array<String>): IphoneUsbAdbGrant.Result {
        if (Process.myUid() != SHELL_UID && Process.myUid() != ROOT_UID) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.DENIED)
        }
        if (!IphoneUsbAdbGrant.supported() || args.size != 4) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.UNSUPPORTED)
        }
        val packageName = args[0]
        if (!packageName.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+"))) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.DENIED)
        }
        val targetUid = args[1].toIntOrNull()
        val vendorId = args[2].toIntOrNull()
        val productId = args[3].toIntOrNull()
        if (targetUid == null || targetUid < FIRST_APPLICATION_UID ||
            vendorId == null || productId == null || !IphoneUsbAdbGrant.allowedIdentity(packageName, vendorId, productId)) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.DENIED)
        }

        val context = systemContext()
        val packagesForUid = context.packageManager.getPackagesForUid(targetUid)
        if (!IphoneUsbAdbGrant.packageMatchesUid(
                packageName,
                targetUid,
                packagesForUid,
            )) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.DENIED)
        }
        val usb = context.getSystemService(UsbManager::class.java)
            ?: return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.UNSUPPORTED)
        val devices = usb.deviceList.values
            .filter { it.vendorId == vendorId && it.productId == productId }
            .take(16)
        if (devices.isEmpty()) return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.NO_DEVICE)
        // CarLink: never grant every matching Android device if the trial's USB identity is ambiguous.
        if (IphoneUsbAdbGrant.isAiBoxIdentity(packageName, vendorId, productId) && devices.size != 1) {
            return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.DENIED, attached = devices.size)
        }

        val service = usbService() ?: return IphoneUsbAdbGrant.Result(IphoneUsbAdbGrant.Code.UNSUPPORTED)
        val grant = Class.forName("android.hardware.usb.IUsbManager")
            .getMethod("grantDevicePermission", UsbDevice::class.java, Integer.TYPE)
        var granted = 0
        var denied = false
        for (device in devices) {
            try {
                invoke(grant, service, device, targetUid)
                granted++
            } catch (error: Throwable) {
                if (unwrap(error) is SecurityException) denied = true
            }
        }
        val code = when {
            granted > 0 -> IphoneUsbAdbGrant.Code.GRANTED
            denied -> IphoneUsbAdbGrant.Code.DENIED
            else -> IphoneUsbAdbGrant.Code.ERROR
        }
        return IphoneUsbAdbGrant.Result(code, devices.size, granted)
    }

    @SuppressLint("PrivateApi")
    private fun systemContext(): Context {
        runCatching { android.os.Looper.prepareMainLooper() }
        val activityThread = Class.forName("android.app.ActivityThread")
        val main = activityThread.getMethod("systemMain").invoke(null)
        return activityThread.getMethod("getSystemContext").invoke(main) as Context
    }

    @SuppressLint("PrivateApi")
    private fun usbService(): Any? {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, Context.USB_SERVICE) as? IBinder ?: return null
        val stub = Class.forName("android.hardware.usb.IUsbManager\$Stub")
        return stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
    }

    private fun invoke(method: java.lang.reflect.Method, target: Any, vararg args: Any?) {
        try {
            method.invoke(target, *args)
        } catch (error: InvocationTargetException) {
            throw error.targetException
        }
    }

    private fun unwrap(error: Throwable): Throwable =
        if (error is InvocationTargetException && error.targetException != null) error.targetException else error
}

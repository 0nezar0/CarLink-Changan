package com.carlink.core.autokit

import android.app.Activity
import android.app.PendingIntent
import android.content.*
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.carlink.core.connection.Connection
import com.carlink.core.connection.SessionState
import com.carlink.core.connection.SharedOwner
import com.carlink.core.connection.OwnerPhase
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.entry.UsbRouterActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/** Only reached for a confirmed AutoKit USB identity in the private app. */
object AutoKitRoute {
    private val recognized = mutableSetOf<String>()
    @Volatile private var open = false
    private fun enabled(context: Context) = context.packageName == "com.carlink.app.aiboxtest"
    fun known(context: Context, device: UsbDevice): Boolean =
        enabled(context) && (device.deviceName in recognized || AutoKitIdentity.matches(device))
    fun busy(context: Context): Boolean = runCatching {
        val owner = SharedOwner.get(context)
        val recorded = owner.read()
        Connection.get(context).state.value is SessionState.Active ||
            owner.live(recorded) || recorded.phase == OwnerPhase.STOPPING
    }.getOrDefault(true)
    fun holdsSession() = open
    @Synchronized fun acquire(context: Context): Boolean {
        if (!enabled(context) || open || busy(context)) return false
        open = true
        return true
    }
    @Synchronized fun release() { open = false }

    fun route(context: Context, device: UsbDevice): Boolean {
        if (!known(context, device)) return false
        if (!recognized.add(device.deviceName)) return true
        val id = "%04x:%04x".format(device.vendorId, device.productId)
        EventLog.add("AutoKit", "recognized "+id)
        if (open || busy(context)) {
            EventLog.add("AutoKit", "not opened: another projection owns the screen")
        } else if (!com.carlink.core.settings.CarLinkPreferences(context).autoConnectUsb) {
            EventLog.add("AutoKit", "automatic USB start is disabled")
        } else {
            runCatching {
                context.startActivity(Intent(context, AutoKitActivity::class.java)
                    .putExtra(UsbManager.EXTRA_DEVICE, device)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { EventLog.add("AutoKit", "open screen failed: "+it.javaClass.simpleName) }
        }
        return true
    }
    fun detached(context: Context, device: UsbDevice): Boolean {
        if (!known(context, device)) return false
        recognized.remove(device.deviceName)
        EventLog.add("AutoKit", "USB dongle detached")
        return true
    }
}

class AutoKitActivity : Activity(), SurfaceHolder.Callback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val inputQueue = java.util.concurrent.LinkedBlockingQueue<Runnable>(64)
    private val input = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, inputQueue)
    private lateinit var usb: UsbManager
    private lateinit var device: UsbDevice
    private lateinit var view: SurfaceView
    private lateinit var status: TextView
    private var manager: CarPlayBoxManager? = null
    private var surface: Surface? = null
    private var w = 0
    private var h = 0
    private var reserved = false
    private var registered = false
    private var permissionPending = false
    private val permissionAction get() = packageName + ".AUTOKIT_USB_PERMISSION"
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val received = UsbRouterActivity.usbDevice(intent) ?: return
            if (received.deviceName != device.deviceName) return
            when (intent.action) {
                permissionAction -> {
                    permissionPending = false
                    val granted = usb.hasPermission(device)
                    EventLog.add("AutoKit", "USB permission result granted="+granted)
                    if (granted) maybeStart() else { status.text = label("USB permission denied. Reconnect the dongle.", "لم يتم منح صلاحية USB. أعد توصيل القطعة.") }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> { shutdown("USB detached"); finish() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = UsbRouterActivity.usbDevice(intent)
        if (d == null || !AutoKitIdentity.matches(d) || !AutoKitRoute.acquire(this)) { finish(); return }
        reserved = true
        device = d
        usb = getSystemService(UsbManager::class.java) ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = 5894
        view = SurfaceView(this)
        status = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.BLACK)
            textSize = 20f
            text = label("Connecting AutoKit…", "جاري الاتصال بقطعة AutoKit…")
        }
        setContentView(FrameLayout(this).apply {
            addView(view, FrameLayout.LayoutParams(-1,-1))
            addView(status, FrameLayout.LayoutParams(-1,-1))
        })
        view.holder.addCallback(this)
        view.setOnTouchListener { _, e ->
            val box = manager ?: return@setOnTouchListener false
            val action = when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> CarPlayBoxTouchScaler.ACTION_DOWN
                MotionEvent.ACTION_MOVE -> CarPlayBoxTouchScaler.ACTION_MOVE
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> CarPlayBoxTouchScaler.ACTION_UP
                else -> return@setOnTouchListener true
            }
            val touch = CarPlayBoxTouchScaler.scale(e.x, e.y, view.width, view.height)
            // USB writes must never block the UI thread.
            if (!input.isShutdown) {
                if (action != CarPlayBoxTouchScaler.ACTION_MOVE || inputQueue.size < 2) {
                    runCatching { input.execute { box.sendTouch(action, touch) } }
                }
            }
            true
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(permissionAction).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        if (!usb.hasPermission(device)) {
            permissionPending = true
            EventLog.add("AutoKit", "requesting USB permission")
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(this, 15145, Intent(permissionAction).setPackage(packageName), flags)
            runCatching { usb.requestPermission(device, callback) }.onFailure {
                permissionPending = false
                EventLog.add("AutoKit", "USB permission request failed: "+it.javaClass.simpleName)
                status.text = label("USB permission unavailable", "صلاحية USB غير متاحة")
            }
        }
        scope.launch {
            while (isActive) {
                delay(300)
                if (AutoKitRoute.busy(this@AutoKitActivity)) { shutdown("normal CarLink session became active"); finish(); break }
                if (!usb.deviceList.containsKey(device.deviceName)) { shutdown("USB detached"); finish(); break }
            }
        }
    }

    private fun label(en: String, ar: String) = if (resources.configuration.locales[0].language == "ar") ar else en

    override fun surfaceCreated(holder: SurfaceHolder) { surface = holder.surface }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surface = holder.surface; w = width; h = height; maybeStart()
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { surface = null; if (manager != null) { shutdown("screen destroyed"); finish() } }

    private fun maybeStart() {
        if (!reserved || manager != null || permissionPending || !usb.hasPermission(device) || w <= 0 || h <= 0) return
        val target = surface ?: return
        if (AutoKitRoute.busy(this)) { finish(); return }
        val box = CarPlayBoxManager(CoroutineScope(scope.coroutineContext + Dispatchers.IO),
            AutoKitVideo(target, w, h), AutoKitAudio(this), AutoKitMic(this),
            { AutoKitRoute.busy(this) }, { w to h }, { resources.displayMetrics.densityDpi })
        manager = box
        val id = "%04x:%04x".format(device.vendorId, device.productId)
        if (!box.start(id, AutoKitUsbTransport(usb, device))) { finish(); return }
        scope.launch {
            var sawPhone = false
            box.state.collect { phase ->
                when (phase) {
                    is CarPlayBoxLinkSession.Phase.Linked -> {
                        if (phase.phoneConnected) {
                            sawPhone = true
                            status.text = label("Waiting for picture…", "بانتظار الصورة…")
                        } else if (sawPhone) {
                            shutdown("phone disconnected"); finish()
                        } else status.text = label("Connect phone to AutoKit via USB or Bluetooth", "اربط الجوال بقطعة AutoKit عبر USB أو البلوتوث")
                    }
                    is CarPlayBoxLinkSession.Phase.Ended -> { finish() }
                    else -> Unit
                }
            }
        }
        scope.launch {
            box.videoSize.collect { size -> if (size != null) status.visibility = View.GONE }
        }
        scope.launch {
            box.hostUiRequests.collect { if (it > 0) { shutdown("box requested home"); finish() } }
        }
        scope.launch {
            box.boxBtName.collect { name ->
                if (name != null && box.videoSize.value == null && (box.state.value as? CarPlayBoxLinkSession.Phase.Linked)?.phoneConnected != true)
                    status.text = label("Connect phone to AutoKit: ", "اربط الجوال بقطعة AutoKit: ") + name
            }
        }
        scope.launch(Dispatchers.IO) {
            // The link's reducer ignores a surface event until initialization has started.
            while (box.state.value is CarPlayBoxLinkSession.Phase.Idle && box.isLive) delay(50)
            if (box.isLive) box.onSurfaceReady(w, h)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val box = manager ?: return super.dispatchKeyEvent(event)
        if (AutoKitKeys.commandFor(event.keyCode, true) == null) return super.dispatchKeyEvent(event)
        if (!input.isShutdown && event.repeatCount == 0) runCatching { input.execute { box.sendKey(event.keyCode, event.action == KeyEvent.ACTION_DOWN) } }
        return true
    }
    private fun shutdown(reason: String) { manager?.stop(reason); manager = null }
    override fun onStop() {
        super.onStop()
        if (manager != null) { shutdown("screen closed"); finish() }
    }
    override fun onDestroy() {
        shutdown("user exit")
        scope.cancel(); input.shutdownNow()
        if (registered) runCatching { unregisterReceiver(receiver) }
        if (reserved) AutoKitRoute.release()
        super.onDestroy()
    }
}

package com.carlink.core.autokit

import android.app.PendingIntent
import android.content.*
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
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
    // CarLink: the driver's AutoKit switch (box-support packages only, see AiBoxVideoProfile.boxSupport).
    private fun enabled(context: Context) = com.shilapi.xcertplay.airplay.AiBoxVideoProfile.autoKitEnabled(context)
    fun known(context: Context, device: UsbDevice): Boolean =
        enabled(context) && (device.deviceName in recognized || AutoKitIdentity.matches(device))
    fun busy(context: Context): Boolean = runCatching {
        val owner = SharedOwner.get(context)
        val recorded = owner.read()
        Connection.get(context).state.value is SessionState.Active ||
            owner.live(recorded) || recorded.phase == OwnerPhase.STOPPING
    }.getOrDefault(true)
    fun holdsSession() = open

    // CarLink 10165: when the driver leaves the AutoKit screen the session closes and the dongle restarts
    // (detach, re-attach about 13 s later); the re-attach must not pull the driver back (car log
    // 2026-12-20: left at 14:33:01, reopened 14:33:14; left 14:33:27, reopened 14:33:41).
    @Volatile private var driverLeftAt = 0L
    const val DRIVER_LEFT_HOLD_MS = 60_000L
    fun driverLeft() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (restartedAt != 0L && now - restartedAt in 0L until DRIVER_LEFT_HOLD_MS) return // CarLink 10191
        driverLeftAt = now
    }
    /** CarLink 10191: the driver restarted the box (Apply now); its re-attach opens the box screen again. */
    @Volatile private var restartedAt = 0L
    fun boxRestarting() { restartedAt = android.os.SystemClock.elapsedRealtime(); driverLeftAt = 0L }
    internal fun heldAfterDriverLeft(now: Long, leftAt: Long) = leftAt != 0L && now - leftAt in 0L until DRIVER_LEFT_HOLD_MS

    /** Opens the AutoKit screen for an attached dongle on the driver's request; false if none is attached. */
    fun openAttached(context: Context): Boolean {
        if (!enabled(context)) return false
        val device = context.getSystemService(UsbManager::class.java)?.deviceList?.values?.firstOrNull { AutoKitIdentity.matches(it) }
            ?: return false
        driverLeftAt = 0L
        EventLog.add("AutoKit", "opened by the driver")
        return runCatching {
            context.startActivity(Intent(context, AutoKitActivity::class.java)
                .putExtra(UsbManager.EXTRA_DEVICE, device).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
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
        BoxLink.attached(BoxKind.AUTOKIT) // CarLink 10168: Home shows the box and its Connect button
        if (open || busy(context)) {
            EventLog.add("AutoKit", "not opened: another projection owns the screen")
        } else if (heldAfterDriverLeft(android.os.SystemClock.elapsedRealtime(), driverLeftAt)) {
            EventLog.add("AutoKit", "not opened: the driver left AutoKit " +
                (android.os.SystemClock.elapsedRealtime() - driverLeftAt) / 1000 + " s ago (open it from Settings)")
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
        if (!recognized.remove(device.deviceName) && !known(context, device)) return false
        EventLog.add("AutoKit", "USB dongle detached")
        AutoKitRecovery.phoneLeft() // CarLink 10174: the box left, so its phone's type is no longer known
        BoxLink.detached(BoxKind.AUTOKIT)
        return true
    }
}

class AutoKitActivity : androidx.activity.ComponentActivity(), SurfaceHolder.Callback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val inputQueue = java.util.concurrent.LinkedBlockingQueue<Runnable>(64)
    private val input = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, inputQueue)
    private class PendingMove(private val send: Runnable) : Runnable { override fun run() = send.run() }
    private var activePointer = -1
    private var lastTouch = CarPlayBoxTouchScaler.BoxTouch(0, 0)
    @Volatile private var androidAutoFill = false // CarLink 10164: the picture is filled (touch from the screen, scaled by the frame since 10172)
    private var touchesLogged = 0 // CarLink 10171: up to TOUCH_LOG_LIMIT touch-downs per stream (was 3)
    private val TOUCH_LOG_LIMIT = 40
    private lateinit var usb: UsbManager
    private lateinit var device: UsbDevice
    private lateinit var view: SurfaceView
    private lateinit var container: FrameLayout
    private lateinit var status: TextView
    private var waiting: View? = null // CarLink 10168: Home's connecting screen over the box picture
    private var manager: CarPlayBoxManager? = null
    private var surface: Surface? = null
    private var w = 0
    private var h = 0
    private var reserved = false
    private var registered = false
    private var permissionPending = false
    private var requestedDevice: String? = null
    private var absentSince = 0L // CarLink 10200: see waitBehind
    private var sessionJob: Job? = null
    private var recoveryUntil = 0L
    private var retryAt = 0L
    private var retries = 0
    private var shownAt = 0L
    private var foreground = false
    private var closing = false
    private var stopping = false
    private var video: AutoKitVideo? = null // CarLink 10166: kept to move the picture between screens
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
                    if (granted) maybeStart() else {
                        status.text = label("USB permission denied. Reconnect the dongle.", "لم يتم منح صلاحية USB. أعد توصيل القطعة.")
                        BoxLink.permissionRefused(BoxKind.AUTOKIT) // CarLink 10173: shown on Home's waiting screen
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> { permissionPending = false; requestedDevice = null; recover("USB detached") }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = UsbRouterActivity.usbDevice(intent)
        if (d == null || !AutoKitIdentity.matches(d) || !AutoKitRoute.acquire(this)) { finish(); return }
        reserved = true
        device = d
        // CarLink 10186: Back with a live session goes to CarLink's Home and the session keeps running, as direct
        // CarPlay's Back (owner's report: Back did not leave the box screen as direct does). With no session, as before.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (manager == null || closing) { finish(); return }
                EventLog.add("AutoKit", "Back: CarLink Home; session continues")
                runCatching {
                    startActivity(com.shilapi.xcertplay.CarPlayHostIntegration.homeIntent(this@AutoKitActivity)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }.onFailure { EventLog.add("AutoKit", "Back: Home not opened: ${it.javaClass.simpleName}"); moveTaskToBack(true) }
            }
        })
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
        container = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(view, FrameLayout.LayoutParams(-1,-1, Gravity.CENTER))
            addView(status, FrameLayout.LayoutParams(-1,-1))
            waiting = runCatching { BoxLink.waitingView?.invoke(this@AutoKitActivity) }.getOrNull()
            waiting?.let { addView(it, FrameLayout.LayoutParams(-1,-1)) }
        }
        // CarLink 10188: day/night from the box's floating button, off the main thread as keys are
        BoxLink.restart = { manager?.let { box -> if (!input.isShutdown) runCatching { input.execute { AutoKitRoute.boxRestarting(); if (box.restartBox()) EventLog.add("AutoKit", "box restart asked by the driver") } } } } // CarLink 10191
        BoxLink.nightMode = { mode -> manager?.let { box -> if (!input.isShutdown) runCatching { input.execute { box.setNightMode(mode) } } } }
        BoxLink.cancel = { runOnUiThread { if (!isFinishing) { AutoKitRoute.driverLeft(); EventLog.add("AutoKit", "cancelled from Home"); finish() } } }
        BoxLink.step(BoxKind.AUTOKIT, 1)
        setContentView(container)
        view.holder.addCallback(this)
        view.setOnTouchListener { _, e ->
            val box = manager ?: return@setOnTouchListener false
            if (!box.isLive || view.width <= 0 || view.height <= 0) return@setOnTouchListener false
            val action = when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointer = e.getPointerId(0)
                    CarPlayBoxTouchScaler.ACTION_DOWN
                }
                MotionEvent.ACTION_MOVE -> if (activePointer >= 0) CarPlayBoxTouchScaler.ACTION_MOVE else return@setOnTouchListener true
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                    if (activePointer != e.getPointerId(e.actionIndex)) return@setOnTouchListener true
                    CarPlayBoxTouchScaler.ACTION_UP
                }
                MotionEvent.ACTION_CANCEL -> if (activePointer >= 0) CarPlayBoxTouchScaler.ACTION_UP else return@setOnTouchListener true
                else -> return@setOnTouchListener true
            }
            val index = e.findPointerIndex(activePointer)
            val touch = if (index >= 0) AutoKitRecovery.touch(e.getX(index), e.getY(index), view.left, view.top,
                view.width, view.height, container.width, container.height, androidAutoFill) else lastTouch
            if (action == CarPlayBoxTouchScaler.ACTION_DOWN && index >= 0 && touchesLogged < TOUCH_LOG_LIMIT) {
                touchesLogged++
                EventLog.add("AutoKit", "touch down view=${e.getX(index).toInt()},${e.getY(index).toInt()} offset=${view.left},${view.top} " +
                    "sent=${touch.x},${touch.y} mode=${if (androidAutoFill) "fill-screen-over-frame" else "view"}")
            }
            lastTouch = touch
            if (action == CarPlayBoxTouchScaler.ACTION_UP) activePointer = -1
            // Coalesce pending moves, never queue a long trail of obsolete coordinates.
            // Down/up remain ordered and release uses the newest location.
            if (!input.isShutdown) {
                inputQueue.removeIf { it is PendingMove }
                val task = Runnable {
                    if (box.isLive) box.sendTouch(action, touch)
                }
                if (action == CarPlayBoxTouchScaler.ACTION_MOVE) runCatching { input.execute(PendingMove(task)) }
                else runCatching { input.execute(task) }.onFailure { EventLog.add("AutoKit", "touch control queue full") }
            }
            true
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(permissionAction).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        requestPermissionIfNeeded()
        scope.launch {
            while (isActive) {
                delay(300)
                if (!foreground && !closing && manager == null) { if (waitBehind()) break else continue } // CarLink 10200
                if (!foreground || closing) continue
                if (AutoKitRoute.busy(this@AutoKitActivity)) { finish(); break }
                val now = SystemClock.elapsedRealtime()
                if (shownAt != 0L && now - shownAt >= 10_000L) {
                    recoveryUntil = 0L; retries = 0; shownAt = 0L
                }
                if (!usb.deviceList.containsKey(device.deviceName)) {
                    if (manager != null || recoveryUntil == 0L) recover("USB detached")
                    if (closing) break
                }
                if (recoveryUntil != 0L && !AutoKitRecovery.canRetry(now, recoveryUntil, retries) && manager == null) {
                    EventLog.add("AutoKit", "recovery exhausted attempts="+retries)
                    finish(); break
                }
                if (manager == null && now >= retryAt) {
                    val candidates = usb.deviceList.values.filter { it.vendorId == device.vendorId && it.productId == device.productId && AutoKitIdentity.matches(it) }
                    if (candidates.size == 1) {
                        val attached = candidates.single()
                        if (attached.deviceName != device.deviceName) {
                            EventLog.add("AutoKit", "dongle re-enumerated; reopening exact USB identity")
                            device = attached; permissionPending = false; requestedDevice = null
                        }
                        if (usb.hasPermission(device)) { permissionPending = false; maybeStart() }
                        else requestPermissionIfNeeded()
                    }
                }
            }
        }
    }

    /** CarLink 10200: behind another screen with no session, see [AutoKitRecovery.behind]; true when this screen closes. */
    private fun waitBehind(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val back = usb.deviceList.values.filter { it.vendorId == device.vendorId && it.productId == device.productId && AutoKitIdentity.matches(it) }.singleOrNull()
        // Gone, or already back under a new name.
        if (absentSince == 0L && back?.deviceName != device.deviceName) absentSince = now
        when (AutoKitRecovery.behind(now, absentSince, back != null, com.carlink.core.settings.CarLinkPreferences(this).autoConnectUsb)) {
            AutoKitRecovery.Behind.WAIT -> return false
            AutoKitRecovery.Behind.SHOW -> {
                EventLog.add("AutoKit", "box is back while its screen was behind another; shown again")
                device = back!!; absentSince = 0L
                permissionPending = false; requestedDevice = null
                recoveryUntil = 0L; retries = 0; retryAt = 0L
                runCatching {
                    startActivity(Intent(this, AutoKitActivity::class.java).putExtra(UsbManager.EXTRA_DEVICE, device)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { EventLog.add("AutoKit", "open screen failed: " + it.javaClass.simpleName) }
                return false
            }
            AutoKitRecovery.Behind.CLOSE -> {
                EventLog.add("AutoKit", "screen behind another without a session; closed (box ${if (back != null) "back" else "away"})")
                closing = true; finish()
                return true
            }
        }
    }

    private fun requestPermissionIfNeeded() {
        if (!usb.hasPermission(device) && requestedDevice != device.deviceName) {
            requestedDevice = device.deviceName
            permissionPending = true
            EventLog.add("AutoKit", "requesting USB permission")
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(this, 15145, Intent(permissionAction).setPackage(packageName), flags)
            runCatching { usb.requestPermission(device, callback) }.onFailure {
                permissionPending = false
                EventLog.add("AutoKit", "USB permission request failed: "+it.javaClass.simpleName)
                status.text = label("USB permission unavailable", "صلاحية USB غير متاحة")
                BoxLink.permissionRefused(BoxKind.AUTOKIT) // CarLink 10173
            }
        }
    }

    /** The black status text, or Home's connecting screen when the app supplies one (10168). */
    private fun showStatus(shown: Boolean) {
        val v = if (shown) View.VISIBLE else View.GONE
        status.visibility = if (waiting != null) View.GONE else v
        waiting?.visibility = v
    }

    private fun label(en: String, ar: String) = if (resources.configuration.locales[0].language == "ar") ar else en

    override fun surfaceCreated(holder: SurfaceHolder) { surface = holder.surface }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surface = holder.surface; w = width; h = height
        // CarLink 10166: back from the background: the running session gets the new screen.
        if (manager != null && video?.attachSurface(holder.surface) == true) EventLog.add("AutoKit", "screen shown; session continues")
        maybeStart()
    }
    // CarLink 10166: hiding the screen no longer ends the session (car log 2026-12-20: each "screen destroyed"
    // closed it and the dongle restarted); the picture pauses, sound and the link go on.
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surface = null
        if (manager != null && !closing) { video?.detachSurface(); EventLog.add("AutoKit", "screen hidden; session continues in the background") }
    }

    private fun maybeStart() {
        if (!reserved || !foreground || closing || manager != null || permissionPending || !usb.hasPermission(device) || w <= 0 || h <= 0 || SystemClock.elapsedRealtime() < retryAt) return
        if (recoveryUntil != 0L && !AutoKitRecovery.canRetry(SystemClock.elapsedRealtime(), recoveryUntil, retries)) return
        val target = surface?.takeIf { it.isValid } ?: return
        if (AutoKitRoute.busy(this)) { finish(); return }
        if (recoveryUntil != 0L) { retries++; EventLog.add("AutoKit", "recovery attempt "+retries) }
        sessionJob?.cancel()
        val job = SupervisorJob(scope.coroutineContext[Job])
        sessionJob = job
        val sessionScope = CoroutineScope(scope.coroutineContext + job)
        lateinit var box: CarPlayBoxManager
        box = CarPlayBoxManager(CoroutineScope(sessionScope.coroutineContext + Dispatchers.IO),
            AutoKitVideo(target, { AutoKitRecovery.phoneTypeOrRemembered(runCatching { box.phoneType.value }.getOrNull()) == AutoKitCarPlayFrames.CARPLAY }) { scope.launch { if (manager === box) { showStatus(false); BoxLink.connected(BoxKind.AUTOKIT); shownAt = SystemClock.elapsedRealtime(); carSound(box) } } }.also { video = it }, AutoKitAudio(this), AutoKitMic(this),
            { AutoKitRoute.busy(this) }, { container.width.coerceAtLeast(2) to container.height.coerceAtLeast(2) }, { AutoKitAndroidAutoDpi.forSession(this, resources.displayMetrics.densityDpi, w, h) }, // CarLink 10186, 10187: Android Auto size, Automatic as direct
            requestedFps = if (com.shilapi.xcertplay.airplay.AiBoxVideoProfile.boxSupport(this)) com.shilapi.xcertplay.airplay.AiBoxVideoProfile.fps(this, autoKit = true) else 30,
            callLevelDb = { AutoKitBoxAudio.callLevelDb(this) },
            micGainDb = { AutoKitBoxAudio.micGainDb(this) }, // CarLink 10181: the box's own levels
            carPlayWidthMm = { AutoKitCarPlaySize.takeForSession(this) }, // CarLink 10186: CarPlay size
            nightModeChosen = { AutoKitNightMode.command(AutoKitNightMode.mode(this)) }) // CarLink 10188
        manager = box
        activePointer = -1
        inputQueue.clear()
        stopping = false
        val id = "%04x:%04x".format(device.vendorId, device.productId)
        if (!box.start(id, AutoKitUsbTransport(usb, device))) { manager = null; finish(); return }
        BoxLink.step(BoxKind.AUTOKIT, 1)
        sessionScope.launch {
            var sawPhone = false
            box.state.collect { phase ->
                when (phase) {
                    is CarPlayBoxLinkSession.Phase.Linked -> {
                        BoxLink.step(BoxKind.AUTOKIT, if (phase.phoneConnected) 3 else 2)
                        if (phase.phoneConnected) {
                            sawPhone = true
                            status.text = label("Waiting for picture…", "بانتظار الصورة…")
                        } else if (sawPhone) {
                            showStatus(true)
                            status.text = label("Waiting for phone to reconnect…", "بانتظار إعادة اتصال الجوال…")
                            sawPhone = false
                        } else status.text = label("Connect phone to AutoKit via USB or Bluetooth", "اربط الجوال بقطعة AutoKit عبر USB أو البلوتوث")
                    }
                    is CarPlayBoxLinkSession.Phase.Ended -> { if (manager === box) { manager = null; carSoundEnded(); stopping = false; if (AutoKitRecovery.recoverable(phase.reason) && foreground && !closing) recover(phase.reason) else { if (!foreground) AutoKitRoute.driverLeft(); finish() } } }
                    else -> Unit
                }
            }
        }
        sessionScope.launch {
            kotlinx.coroutines.flow.combine(box.videoSize, box.phoneType) { size, reported -> size to reported }.collect { (size, reported) ->
                // CarLink 10173: reopened mid-session the box sends no phone type; use the last one.
                val type = AutoKitRecovery.phoneTypeOrRemembered(reported)
                if (size != null && manager === box) {
                    val cw = container.width; val ch = container.height
                    val (fw, fh) = AutoKitRecovery.layout(cw, ch, size.first, size.second, type)
                    view.layoutParams = FrameLayout.LayoutParams(fw, fh, Gravity.CENTER)
                    androidAutoFill = AutoKitRecovery.cropsAndroidAutoBars(cw, ch, size.first, size.second, type)
                    BoxLink.engine(BoxKind.AUTOKIT, BoxLink.engineForPhoneType(type))
                    touchesLogged = 0
                    val mode = if (androidAutoFill) "android-auto-fill" else "aspect fit"
                    EventLog.add("AutoKit", "$mode source=${size.first}x${size.second} phoneType=$type${if (reported == null && type != null) " (remembered)" else ""} screen=${cw}x$ch view=${fw}x$fh")
                }
            }
        }
        sessionScope.launch {
            box.hostUiRequests.collect { if (it > 0) { AutoKitRoute.driverLeft(); finish() } }
        }
        sessionScope.launch(Dispatchers.IO) {
            box.boxVersion.collect { AutoKitBoxInfo.saveVersion(this@AutoKitActivity, it) } // CarLink 10175
        }
        sessionScope.launch(Dispatchers.IO) {
            box.boxDetails.collect { AutoKitBoxInfo.saveDetails(this@AutoKitActivity, it) } // CarLink 10186
        }
        sessionScope.launch {
            box.boxBtName.collect { name ->
                BoxLink.boxName(BoxKind.AUTOKIT, name)
                if (name != null && box.videoSize.value == null && (box.state.value as? CarPlayBoxLinkSession.Phase.Linked)?.phoneConnected != true)
                    status.text = label("Connect phone to AutoKit: ", "اربط الجوال بقطعة AutoKit: ") + name
            }
        }
        sessionScope.launch(Dispatchers.IO) {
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
    /**
     * CarLink 10173: on the FCE car (CS75 Plus) the car plays no app sound and keeps the wheel keys on its
     * Bluetooth until CarLink takes its app source, as CarPlay and Android Auto do (FceWheelKeys); without it
     * the box's sound and Next/Previous worked only over the phone's Bluetooth (owner's report). Once per
     * session from the first picture; the wheel's media keys go to the box. Nothing on other head units.
     */
    private var carSoundOn = false
    private fun carSound(box: CarPlayBoxManager) {
        if (carSoundOn) return
        carSoundOn = true
        val engine = BoxLink.state.value.engine ?: com.carlink.core.core.Engine.ANDROID_AUTO
        runCatching {
            com.carlink.core.connection.FceWheelKeys.start(this, engine, boxKey = { key ->
                box.isLive.also { live -> if (live) box.sendKey(key, true) }
            })
        }.onFailure { EventLog.add("AutoKit", "car sound source not started: ${it.javaClass.simpleName}") }
    }
    private fun carSoundEnded() {
        if (!carSoundOn) return
        carSoundOn = false
        runCatching { com.carlink.core.connection.FceWheelKeys.stopBox() }
    }

    private fun recover(reason: String) {
        if (closing || !foreground) return
        val now = SystemClock.elapsedRealtime()
        if (recoveryUntil == 0L) { recoveryUntil = now + AutoKitRecovery.WINDOW_MS; retries = 0 }
        shownAt = 0L
        retryAt = now + AutoKitRecovery.RETRY_MS
        showStatus(true)
        BoxLink.step(BoxKind.AUTOKIT, 1)
        status.text = label("Reconnecting AutoKit…", "جاري إعادة الاتصال بالقطعة…")
        val box = manager
        if (box != null && box.isLive && !stopping) {
            stopping = true
            EventLog.add("AutoKit", "recovering: "+reason)
            scope.launch(Dispatchers.IO) { box.stop(reason) }
        }
    }
    override fun onStart() {
        super.onStart()
        foreground = true
        absentSince = 0L
        if (reserved && ::usb.isInitialized) maybeStart()
    }
    override fun onStop() {
        // CarLink 10165/10166: closing AutoKit (Back) ends the session and the dongle restarts; its re-attach must
        // not reopen the screen over the driver (Settings → Open AutoKit does). Leaving with Home keeps it running.
        if (isFinishing && manager != null && !closing) { AutoKitRoute.driverLeft(); EventLog.add("AutoKit", "closed by the driver") }
        foreground = false
        super.onStop()
        // CarLink 10166: a live session keeps running in the background; only a pending recovery ends here.
        if (manager == null && recoveryUntil != 0L && !permissionPending) { closing = true; finish() }
    }
    override fun onDestroy() {
        closing = true
        if (reserved) {
            BoxLink.cancel = null
            BoxLink.nightMode = null
            BoxLink.restart = null
            BoxLink.ended(BoxKind.AUTOKIT, runCatching { usb.deviceList.values.any { AutoKitIdentity.matches(it) } }.getOrDefault(false))
        }
        val box = manager
        manager = null
        carSoundEnded() // CarLink 10173: the car's source is given back with the session
        input.shutdownNow()
        if (registered) runCatching { unregisterReceiver(receiver) }
        // Keep the ownership gate until USB and media resources have actually been released.
        if (reserved) {
            if (box == null) AutoKitRoute.release()
            else Thread({
                try {
                    box.stop("user exit")
                    val deadline = SystemClock.elapsedRealtime() + 2500L
                    while (box.state.value !is CarPlayBoxLinkSession.Phase.Ended && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
                } finally { AutoKitRoute.release() }
            }, "autokit-close").start()
        }
        scope.cancel()
        super.onDestroy()
    }
}

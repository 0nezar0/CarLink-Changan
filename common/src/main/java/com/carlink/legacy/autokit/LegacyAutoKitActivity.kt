package com.carlink.legacy.autokit

import com.carlink.legacy.ui.LegacySettingsPrefs

import com.andrerinas.openheadunit.aap.AapService
import com.carlink.legacy.car.FceWheelKeys
import com.carlink.legacy.connection.CarLinkConnector
import com.shilapi.xcertplay.autoreceiver.DiAutoReceiver
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.carlink.legacy.ui.CarLinkBoxWaiting
import com.shilapi.xcertplay.host.R

/**
 * Fullscreen AutoKit USB dongle projection screen for Android 4.4.2+ (API 19).
 * Uses Android Views and SurfaceView so it works without Compose or API 21+ graphics APIs.
 */
class LegacyAutoKitActivity : Activity() {
    companion object {
        private const val ACTION_USB_PERMISSION = "com.carlink.legacy.autokit.USB_PERMISSION"
        private const val PREFS = "carlink_boxes"
        private const val KEY_AUTOKIT_ENABLED = "autokit_enabled"
        private const val KEY_AUTOKIT_NIGHT = "autokit_night_mode"
        private const val KEY_AUTOKIT_FPS = "autokit_fps"

        fun isEnabled(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTOKIT_ENABLED, true)

        fun setEnabled(context: Context, enabled: Boolean) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AUTOKIT_ENABLED, enabled).apply()
        }

        fun savedNightMode(context: Context): Int =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_AUTOKIT_NIGHT, AutoKitNightMode.AUTO)

        fun setSavedNightMode(context: Context, mode: Int) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_AUTOKIT_NIGHT, mode).apply()
        }

        val FPS_CHOICES = listOf(30, 60)

        fun savedFps(context: Context): Int =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_AUTOKIT_FPS, 30).takeIf { it in FPS_CHOICES } ?: 30

        fun setSavedFps(context: Context, fps: Int) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_AUTOKIT_FPS, fps).apply()
        }

        fun findAttachedBox(context: Context): UsbDevice? {
            val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
            return usb.deviceList.values.firstOrNull { AutoKitIdentity.matches(it) }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val input = AutoKitTouchQueue()
    private lateinit var root: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var waiting: CarLinkBoxWaiting
    private var shownInFront = false
    /** While a lost box may still come back: until when, and the starts made meanwhile. */
    private var recoverUntil = 0L
    private var attempts = 0
    private var videoSink: AutoKitVideo? = null
    private var manager: LegacyCarPlayBoxManager? = null
    private var activeDevice: UsbDevice? = null
    private var pendingDevice: UsbDevice? = null
    private var surface: Surface? = null
    private var surfaceW = 0
    private var surfaceH = 0
    private var receiverRegistered = false
    private var videoSize: Pair<Int, Int>? = null
    private var androidAutoFill = false
    private var pictureLogged: String? = null
    private var activePointer = -1
    private var lastTouch = CarPlayBoxTouchScaler.BoxTouch(0, 0)

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (granted && device != null && AutoKitIdentity.matches(device)) {
                        CarLinkConnector.noteUsbBoxSeen()
                        startBoxSession(device)
                    } else {
                        AutoKitLink.permissionRefused()
                        waiting.show(true)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (device != null && device.deviceName == activeDevice?.deviceName) {
                        CarLinkConnector.noteUsbBoxSeen()
                        manager?.stop("USB detached")
                        manager?.onBoxDetached()
                        AutoKitRecovery.phoneLeft()
                        activeDevice = null
                        pendingDevice = null
                        waiting.show(true)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (device != null && AutoKitIdentity.matches(device) && manager?.isLive != true && !CarLinkConnector.otherSessionRunning(this@LegacyAutoKitActivity)) {
                        requestOrStart(device)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val attached = intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED
        if (attached && (!isEnabled(this) || AutoKitLink.held(SystemClock.elapsedRealtime()) || CarLinkConnector.otherSessionRunning(this))) {
            val reason = when {
                !isEnabled(this) -> "switched off"
                CarLinkConnector.otherSessionRunning(this) -> "another session is running"
                else -> "the driver has just left it"
            }
            LegacyBoxLog.add("AutoKit", "box attached; not opened: $reason")
            finish()
            return
        }
        AutoKitLink.openedByDriver()
        AutoKitLink.cancel = cancel
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fullScreen()
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK) // around a picture of another shape
            addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (r - l != or - ol || b - t != ob - ot) post { layoutPicture() }
            }
        }

        surfaceView = SurfaceView(this).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    surface = holder.surface
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    surface = holder.surface
                    surfaceW = width
                    surfaceH = height
                    if (manager != null && videoSink?.attachSurface(holder.surface) == true) {
                        LegacyBoxLog.add("AutoKit", "screen shown; session continues")
                    }
                    maybeStartSession()
                }
                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    surface = null
                    if (manager != null && !isFinishing) {
                        videoSink?.detachSurface()
                        LegacyBoxLog.add("AutoKit", "screen hidden; session continues in the background")
                    }
                }
            })
            setOnTouchListener { v, event -> handleTouch(v, event) }
        }
        root.addView(surfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))

        waiting = CarLinkBoxWaiting(this, ::leave)
        root.addView(waiting, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        setContentView(root)
        registerUsbReceiver()
        probeAndConnect()
    }

    private var carSoundOn = false
    private val cancel: () -> Unit = { runOnUiThread { if (!isFinishing) leave() } }

    override fun onResume() {
        super.onResume()
        shownInFront = true
    }

    override fun onStop() {
        shownInFront = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (manager?.isLive != true) probeAndConnect()
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(usbReceiver) }
        }
        main.removeCallbacksAndMessages(null)
        input.shutdown()
        carSoundEnded()
        manager?.stop("activity destroyed")
        if (AutoKitLink.cancel === cancel) {
            AutoKitLink.cancel = null
            AutoKitLink.ended()
        }
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            leave()
            return true
        }
        if (AutoKitKeys.commandFor(keyCode, true) != null) {
            val mgr = manager
            if (mgr != null && (event?.repeatCount ?: 0) == 0) {
                input.submitControl(Runnable { if (mgr.isLive) mgr.sendKey(keyCode, true) })
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (AutoKitKeys.commandFor(keyCode, false) != null) {
            val mgr = manager
            if (mgr != null && (event?.repeatCount ?: 0) == 0) {
                input.submitControl(Runnable { if (mgr.isLive) mgr.sendKey(keyCode, false) })
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter(ACTION_USB_PERMISSION).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(this, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private fun probeAndConnect() {
        @Suppress("DEPRECATION")
        val fromIntent = intent?.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            ?.takeIf { AutoKitIdentity.matches(it) }
        val target = fromIntent ?: findAttachedBox(this)
        if (target == null) {
            Toast.makeText(this, R.string.carlink_autokit_no_box, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        requestOrStart(target)
    }

    private fun requestOrStart(device: UsbDevice) {
        val usb = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (usb.hasPermission(device)) {
            startBoxSession(device)
        } else {
            AutoKitLink.step(1)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION), flags)
            runCatching { usb.requestPermission(device, pi) }.onFailure {
                LegacyBoxLog.add("AutoKit", "USB permission could not be asked: ${it.javaClass.simpleName}")
                AutoKitLink.permissionRefused()
            }
        }
    }

    private fun startBoxSession(device: UsbDevice) {
        pendingDevice = device
        maybeStartSession()
    }

    /** Starts the box session once a valid surface and layout size exist, matching modern AutoKitActivity. */
    private fun maybeStartSession() {
        if (isFinishing || manager?.isLive == true) return
        val device = pendingDevice ?: return
        val target = surface?.takeIf { it.isValid } ?: return
        if (surfaceW <= 0 || surfaceH <= 0) return
        val usb = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (!usb.hasPermission(device)) return
        pendingDevice = null
        activeDevice = device
        // A receiver that only waits for a phone would keep restarting Wi-Fi Direct next to the box.
        if (AapService.running && !CarLinkConnector.androidAutoRunning(this)) DiAutoReceiver.stop(this)
        AutoKitLink.step(1)
        waiting.show(true)

        lateinit var sink: AutoKitVideo
        sink = AutoKitVideo(
            surface = target,
            holdUntilFullFrame = { AutoKitRecovery.phoneTypeOrRemembered(manager?.phoneType) == AutoKitCarPlayFrames.CARPLAY },
            onPicture = { main.post { onPicture(sink) } },
        )
        videoSink = sink
        val audio = AutoKitAudio(this)
        val mic = AutoKitMic(this)
        val mgr = LegacyCarPlayBoxManager(
            videoSink = sink,
            audioSink = audio,
            mic = mic,
            displaySize = { root.width.coerceAtLeast(2) to root.height.coerceAtLeast(2) },
            densityDpi = {
                val w = root.width.coerceAtLeast(2)
                val h = root.height.coerceAtLeast(2)
                AutoKitAndroidAutoDpi.effectiveDpi(
                    AutoKitAndroidAutoDpi.savedDpi(this),
                    resources.displayMetrics.densityDpi, w, h,
                    LegacySettingsPrefs.androidAutoPercent(this),
                )
            },
            onPhaseChanged = { p -> main.post { if (videoSink === sink) onPhase(p) } },
            onVideoSizeChanged = { size -> main.post { videoSize = size; layoutPicture() } },
            onPhoneTypeChanged = { type -> main.post { AutoKitLink.phoneType(type); layoutPicture() } },
            onHostUiRequested = { main.post { leave() } },
            requestedFps = savedFps(this),
            callLevelDb = { AutoKitBoxAudio.callLevelDb(this) },
            micGainDb = { AutoKitBoxAudio.micGainDb(this) },
            carPlayWidthMm = { AutoKitCarPlaySize.takeForSession(this) },
            nightModeChosen = { AutoKitNightMode.command(savedNightMode(this)) },
            appContext = applicationContext, // CarLink: keeps the box information for Settings
        )
        manager = mgr
        val transport = AutoKitUsbTransport(usb, device)
        if (!mgr.start(device.deviceName, transport)) {
            manager = null
            return
        }
        mgr.onSurfaceReady(surfaceW, surfaceH)
    }

    /**
     * The picture as official CarLink Box shows it: never stretched. Android Auto comes in a frame of its
     * own shape with bars above and below; the view grows past the screen so that only the bars are lost.
     */
    private fun layoutPicture() {
        val (vw, vh) = videoSize ?: return
        val cw = root.width
        val ch = root.height
        if (cw <= 0 || ch <= 0) return
        val type = AutoKitRecovery.phoneTypeOrRemembered(manager?.phoneType)
        val (fw, fh) = AutoKitRecovery.layout(cw, ch, vw, vh, type)
        androidAutoFill = AutoKitRecovery.cropsAndroidAutoBars(cw, ch, vw, vh, type)
        val now = surfaceView.layoutParams
        if (now.width != fw || now.height != fh) surfaceView.layoutParams = FrameLayout.LayoutParams(fw, fh, Gravity.CENTER)
        val line = "${if (androidAutoFill) "android-auto-fill" else "aspect fit"} source=${vw}x$vh phoneType=$type screen=${cw}x$ch view=${fw}x$fh"
        if (line != pictureLogged) { pictureLogged = line; LegacyBoxLog.add("AutoKit", line) }
    }

    @Suppress("DEPRECATION")
    private fun fullScreen() {
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) fullScreen()
    }

    private fun handleTouch(view: View, event: MotionEvent): Boolean {
        val mgr = manager ?: return false
        if (!mgr.isLive) return false
        // The box knows one finger: the first one down, until that one is lifted.
        val action = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointer = event.getPointerId(0)
                CarPlayBoxTouchScaler.ACTION_DOWN
            }
            MotionEvent.ACTION_MOVE -> if (activePointer >= 0) CarPlayBoxTouchScaler.ACTION_MOVE else return true
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP ->
                if (activePointer == event.getPointerId(event.actionIndex)) CarPlayBoxTouchScaler.ACTION_UP else return true
            MotionEvent.ACTION_CANCEL -> if (activePointer >= 0) CarPlayBoxTouchScaler.ACTION_UP else return true
            else -> return true
        }
        val index = event.findPointerIndex(activePointer)
        if (index >= 0) lastTouch = AutoKitRecovery.touch(event.getX(index), event.getY(index), view.left, view.top,
            view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), root.width, root.height, androidAutoFill)
        val touch = lastTouch
        if (action == CarPlayBoxTouchScaler.ACTION_UP) activePointer = -1
        val task = Runnable { if (mgr.isLive) mgr.sendTouch(action, touch) }
        if (action == CarPlayBoxTouchScaler.ACTION_MOVE) input.submitMove(task)
        else if (!input.submitControl(task)) LegacyBoxLog.add("AutoKit", "touch control queue full")
        return true
    }

    private fun onPicture(from: AutoKitVideo) {
        if (videoSink !== from || manager?.isLive != true) return
        AutoKitLink.phoneType(AutoKitRecovery.phoneTypeOrRemembered(manager?.phoneType))
        AutoKitLink.picture(SystemClock.elapsedRealtime())
        recoverUntil = 0L
        attempts = 0
        waiting.show(false)
        carSound()
    }

    /**
     * On FCE firmware the car plays no app sound and keeps the wheel keys on its Bluetooth until CarLink takes
     * its app source; the wheel's media keys then go to the box. Nothing on other head units.
     */
    private fun carSound() {
        if (carSoundOn) return
        carSoundOn = true
        val iphone = AutoKitRecovery.phoneTypeOrRemembered(manager?.phoneType) == AutoKitCarPlayFrames.CARPLAY
        FceWheelKeys.start(this, if (iphone) FceWheelKeys.Engine.CARPLAY else FceWheelKeys.Engine.ANDROID_AUTO,
            boxKey = { key -> manager?.takeIf { it.isLive }?.let { it.sendKey(key, true); true } ?: false })
    }

    private fun carSoundEnded() {
        if (!carSoundOn) return
        carSoundOn = false
        FceWheelKeys.stopBox()
    }

    private fun onPhase(phase: CarPlayBoxLinkSession.Phase) {
        AutoKitLink.boxName(manager?.boxBtName)
        AutoKitLink.phase(phase)
        when (phase) {
            is CarPlayBoxLinkSession.Phase.Linked -> if (!phase.phoneConnected) waiting.show(true)
            is CarPlayBoxLinkSession.Phase.Ended -> {
                carSoundEnded()
                if (!isFinishing) ended(phase.reason)
            }
            else -> Unit
        }
    }

    /** As in the official app: a lost box gets a few tries within 25 seconds, then Home is back. */
    private fun ended(reason: String) {
        if (!shownInFront || !AutoKitRecovery.recoverable(reason)) return finish()
        val now = SystemClock.elapsedRealtime()
        if (recoverUntil == 0L) { recoverUntil = now + AutoKitRecovery.WINDOW_MS; attempts = 0 }
        AutoKitLink.step(1)
        waiting.show(true)
        main.removeCallbacks(recover)
        main.postDelayed(recover, AutoKitRecovery.RETRY_MS)
    }

    private val recover = object : Runnable {
        override fun run() {
            if (isFinishing || manager?.isLive == true || recoverUntil == 0L) return
            if (!AutoKitRecovery.canRetry(SystemClock.elapsedRealtime(), recoverUntil, attempts)) return finish()
            val device = findAttachedBox(this@LegacyAutoKitActivity)
            if (device != null) {
                attempts++
                requestOrStart(device)
                // Android's question is open now; its answer goes on, and asking again would only repeat it.
                if ((getSystemService(Context.USB_SERVICE) as? UsbManager)?.hasPermission(device) != true) { recoverUntil = 0L; return }
            }
            main.postDelayed(this, AutoKitRecovery.RETRY_MS)
        }
    }

    /** Day or night from the floating panel: in the running session at once, and kept for the next ones. */
    fun changeNightMode(mode: Int) {
        setSavedNightMode(this, mode)
        // A write to the box can take a second. The last choice is read there, so quick taps end on it.
        toBox { it.setNightMode(savedNightMode(this)) }
    }

    /** The size chosen in the floating panel, now: the box restarts and its session starts anew. */
    fun applySize(): Boolean = toBox { it.restartBox() }

    private fun toBox(send: (LegacyCarPlayBoxManager) -> Unit): Boolean {
        val box = manager?.takeIf { it.isLive } ?: return false
        Thread({ runCatching { send(box) } }, "autokit-panel").apply { isDaemon = true }.start()
        return true
    }

    /** The driver ends the box session: Back, Cancel, the floating panel, or the box's own "back to the car". */
    fun leave() {
        AutoKitLink.driverLeft(SystemClock.elapsedRealtime())
        CarLinkConnector.clearUsbPriorityHold()
        manager?.stop("user exit")
        finish()
    }
}

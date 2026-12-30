package com.carlink.legacy.autokit

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.settings.SettingsTheme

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
    private lateinit var root: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var waitingOverlay: LinearLayout
    private lateinit var statusText: TextView
    private var videoSink: AutoKitVideo? = null
    private var manager: LegacyCarPlayBoxManager? = null
    private var activeDevice: UsbDevice? = null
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
                        startBoxSession(device)
                    } else {
                        updateStatus(getString(R.string.carlink_autokit_permission_denied))
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (device != null && device.deviceName == activeDevice?.deviceName) {
                        manager?.stop("USB detached")
                        manager?.onBoxDetached()
                        AutoKitRecovery.phoneLeft()
                        activeDevice = null
                        showWaiting(getString(R.string.carlink_autokit_waiting))
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (device != null && AutoKitIdentity.matches(device) && manager?.isLive != true) {
                        requestOrStart(device)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val theme = SettingsTheme.resolveForApp(this)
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
                    videoSink?.attachSurface(holder.surface)
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    videoSink?.attachSurface(holder.surface)
                    manager?.onSurfaceReady(width, height)
                }
                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    videoSink?.attachSurface(null)
                }
            })
            setOnTouchListener { v, event -> handleTouch(v, event) }
        }
        root.addView(surfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))

        waitingOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(theme.background)
            val pad = theme.dp(this@LegacyAutoKitActivity, 28)
            setPadding(pad, pad, pad, pad)
        }
        val title = TextView(this).apply {
            text = getString(R.string.carlink_autokit_button)
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        statusText = TextView(this).apply {
            text = getString(R.string.carlink_autokit_waiting)
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(0, theme.dp(this@LegacyAutoKitActivity, 12), 0, theme.dp(this@LegacyAutoKitActivity, 24))
        }
        val exitBtn = TextView(this).apply {
            text = getString(R.string.carlink_autokit_exit)
            setTextColor(theme.buttonText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            val h = theme.dp(this@LegacyAutoKitActivity, 28)
            val v = theme.dp(this@LegacyAutoKitActivity, 12)
            setPadding(h, v, h, v)
            background = GradientDrawable().apply {
                setColor(theme.accent)
                cornerRadius = theme.dp(this@LegacyAutoKitActivity, 24).toFloat()
            }
            setOnClickListener {
                manager?.stop("user exit")
                finish()
            }
        }
        waitingOverlay.addView(title)
        waitingOverlay.addView(statusText)
        waitingOverlay.addView(exitBtn)
        root.addView(waitingOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        setContentView(root)
        registerUsbReceiver()
        probeAndConnect()
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(usbReceiver) }
        }
        manager?.stop("activity destroyed")
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            manager?.stop("user exit")
            finish()
            return true
        }
        if (AutoKitKeys.commandFor(keyCode, true) != null) {
            manager?.sendKey(keyCode, true)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (AutoKitKeys.commandFor(keyCode, false) != null) {
            manager?.sendKey(keyCode, false)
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
            updateStatus(getString(R.string.carlink_autokit_no_box))
            return
        }
        requestOrStart(target)
    }

    private fun requestOrStart(device: UsbDevice) {
        val usb = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (usb.hasPermission(device)) {
            startBoxSession(device)
        } else {
            updateStatus(getString(R.string.carlink_autokit_connecting))
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION), flags)
            usb.requestPermission(device, pi)
        }
    }

    private fun startBoxSession(device: UsbDevice) {
        val usb = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        activeDevice = device
        updateStatus(getString(R.string.carlink_autokit_connecting))

        val sink = AutoKitVideo(
            surface = surfaceView.holder.surface?.takeIf { it.isValid },
            holdUntilFullFrame = { AutoKitRecovery.phoneTypeOrRemembered(manager?.phoneType) == AutoKitCarPlayFrames.CARPLAY },
            onPicture = { main.post { waitingOverlay.visibility = View.GONE } },
        )
        videoSink = sink
        val audio = AutoKitAudio(this)
        val mic = AutoKitMic(this)
        val mgr = LegacyCarPlayBoxManager(
            videoSink = sink,
            audioSink = audio,
            mic = mic,
            displaySize = {
                val w = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                val h = root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                w to h
            },
            densityDpi = {
                val w = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                val h = root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                AutoKitAndroidAutoDpi.effectiveDpi(
                    AutoKitAndroidAutoDpi.savedDpi(this),
                    resources.displayMetrics.densityDpi, w, h
                )
            },
            onPhaseChanged = { p ->
                main.post {
                    when (p) {
                        is CarPlayBoxLinkSession.Phase.Linked -> {
                            statusText.text = getString(R.string.carlink_autokit_connected)
                        }
                        is CarPlayBoxLinkSession.Phase.Ended -> {
                            showWaiting(getString(R.string.carlink_autokit_waiting))
                        }
                        else -> {}
                    }
                }
            },
            onVideoSizeChanged = { size -> main.post { videoSize = size; layoutPicture() } },
            onPhoneTypeChanged = { main.post { layoutPicture() } },
            onHostUiRequested = { main.post { manager?.stop("user exit"); finish() } },
            requestedFps = savedFps(this),
            callLevelDb = { AutoKitBoxAudio.callLevelDb(this) },
            micGainDb = { AutoKitBoxAudio.micGainDb(this) },
            carPlayWidthMm = { AutoKitCarPlaySize.takeForSession(this) },
            nightModeChosen = { AutoKitNightMode.command(savedNightMode(this)) },
        )
        manager = mgr
        val transport = AutoKitUsbTransport(usb, device)
        if (!mgr.start(device.deviceName, transport)) return
        // A box plugged in again finds this screen already drawn: Android reports no new surface, and the
        // session ended after 16 seconds with "no screen" (car log 2026-12-30 20:15:09).
        val drawn = surfaceView.holder
        if (drawn.surface?.isValid == true && surfaceView.width > 0) {
            drawn.surfaceFrame.let { mgr.onSurfaceReady(it.width(), it.height()) }
        }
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
        if (action == CarPlayBoxTouchScaler.ACTION_UP) activePointer = -1
        mgr.sendTouch(action, lastTouch)
        return true
    }

    private fun updateStatus(msg: String) = main.post { statusText.text = msg }
    private fun showWaiting(msg: String) = main.post {
        statusText.text = msg
        waitingOverlay.visibility = View.VISIBLE
    }
}

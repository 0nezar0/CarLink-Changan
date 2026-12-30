package com.carlink.legacy.car

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.connection.CommManager
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.carlink.legacy.ui.carLinkIconDrawable
import com.shilapi.xcertplay.host.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Modern CarLink's navigation bar for head units without one: a 6 dp strip on the screen's edge, a swipe
 * inward opens Back, Home, the installed apps, CarLink and Android's settings; the same swipe closes it.
 *
 * Android 7 and later hand any other touch on the strip to the app below. Older versions cannot, so the
 * strip covers only the middle half of the edge there.
 */
internal class EdgeNavigationBar(private val service: AccessibilityService) {
    private val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = LegacySettingsPrefs.navigationBarPreferences(service)
    // SharedPreferences keeps listeners weakly.
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in LegacySettingsPrefs.NAVIGATION_BAR_KEYS) refresh()
    }
    internal val shown = ArrayList<View>()
    private var openRight: Boolean? = null

    fun start() {
        prefs.registerOnSharedPreferenceChangeListener(changed)
        ProjectionFront.listener = ::refresh
        refresh()
    }

    fun stop() {
        prefs.unregisterOnSharedPreferenceChangeListener(changed)
        ProjectionFront.listener = null
        remove()
    }

    private fun refresh() {
        openRight = null
        render()
    }

    private fun render() {
        remove()
        for (right in listOf(false, true)) {
            if (wanted(LegacySettingsPrefs.navigationBar(service), LegacySettingsPrefs.navigationBarSide(service), right,
                    ProjectionFront.showing, LegacySettingsPrefs.navigationBarHiddenInProjection(service))) add(right)
        }
    }

    private fun add(right: Boolean) {
        val open = openRight == right
        val metrics = DisplayMetrics().also { @Suppress("DEPRECATION") windows.defaultDisplay.getRealMetrics(it) }
        lateinit var params: WindowManager.LayoutParams
        lateinit var column: EdgeColumn
        column = EdgeColumn(service, right, replays = !open && Build.VERSION.SDK_INT >= 24, onSwipe = {
            openRight = if (open) null else right
            render()
        }, onReplay = { plan -> replay(column, params, plan) })
        val width = if (open) (minOf(metrics.widthPixels, metrics.heightPixels) * 0.115f).roundToInt() else dp(6)
        if (open) {
            column.background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = NavigationBarPill.radius(width)
            }
            val end = NavigationBarPill.endPadding(width, dp(4))
            column.setPadding(0, end, 0, end)
            addButtons(column)
        } else {
            column.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val height = when {
            open -> NavigationBarPill.height(metrics.heightPixels, NavigationBarPill.gap(statusBarHeight(), metrics.density), width)
            Build.VERSION.SDK_INT < 24 -> metrics.heightPixels / 2
            ProjectionFront.showing -> (metrics.heightPixels * 0.7f).roundToInt()
            else -> WindowManager.LayoutParams.MATCH_PARENT
        }
        params = WindowManager.LayoutParams(width, height, windowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                (if (open) WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else 0),
            PixelFormat.TRANSLUCENT).apply {
            @Suppress("RtlHardcoded")
            gravity = Gravity.CENTER_VERTICAL or if (right) Gravity.RIGHT else Gravity.LEFT
            title = service.getString(R.string.carlink_cs75_nav_title)
        }
        try {
            windows.addView(column, params)
            shown.add(column)
        } catch (error: RuntimeException) { // no permission or no token: the bar stays away, CarLink goes on
            Log.w(TAG, "navigation bar unavailable", error)
        }
    }

    /** The strip takes no touches while the app below gets this one. */
    private fun replay(column: View, params: WindowManager.LayoutParams, plan: ReplayPlan) {
        if (Build.VERSION.SDK_INT < 24) return
        fun touchable(on: Boolean) {
            if (column !in shown) return
            params.flags = if (on) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { windows.updateViewLayout(column, params) }
        }
        touchable(false)
        TouchReplayApi24.dispatch(service, plan) { touchable(true) }
    }

    private fun addButtons(column: LinearLayout) {
        button(column, carIcon(R.drawable.carlink_ic_arrow_back), R.string.carlink_cs75_nav_back) { back() }
        button(column, carIcon(R.drawable.carlink_ic_home), R.string.carlink_cs75_nav_home) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }
        button(column, carIcon(R.drawable.carlink_ic_dashboard), R.string.carlink_cs75_nav_apps) {
            open(Intent(service, InstalledAppsActivity::class.java))
        }
        button(column, service.packageManager.getApplicationIcon(service.applicationInfo), R.string.app_name) {
            service.packageManager.getLaunchIntentForPackage(service.packageName)?.let(::open)
        }
        button(column, carIcon(R.drawable.carlink_ic_settings), R.string.carlink_cs75_nav_settings) {
            open(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun carIcon(icon: Int) = service.carLinkIconDrawable(icon, Color.WHITE)

    private fun button(column: LinearLayout, icon: android.graphics.drawable.Drawable?, label: Int, action: () -> Unit) {
        column.addView(object : ImageView(service) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                val size = minOf(dp(32), w, h)
                setPadding((w - size) / 2, (h - size) / 2, (w - size) / 2, (h - size) / 2)
            }
        }.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(icon)
            contentDescription = service.getString(label)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(0x33FFFFFF))
            }
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** Over Android Auto, Back goes a step back on the phone; everywhere else it is Android's own. */
    private fun back() {
        val comm = if (ProjectionFront.androidAuto) App.provide(service).commManager else null
        if (comm != null && comm.connectionState.value is CommManager.ConnectionState.TransportStarted) {
            comm.send(KeyEvent.KEYCODE_BACK, true)
            comm.send(KeyEvent.KEYCODE_BACK, false)
        } else {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    private fun open(intent: Intent) {
        val opened = runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (opened) refresh()
    }

    private fun remove() {
        shown.forEach { runCatching { windows.removeViewImmediate(it) } }
        shown.clear()
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).roundToInt()

    private fun statusBarHeight(): Int {
        val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) service.resources.getDimensionPixelSize(id) else 0
    }

    companion object {
        private const val TAG = "CarLinkNavBar"

        fun wanted(enabled: Boolean, side: String, right: Boolean, projection: Boolean, hideInProjection: Boolean): Boolean =
            enabled && !(projection && hideInProjection) && when (side) {
                LegacySettingsPrefs.SIDE_LEFT -> !right
                LegacySettingsPrefs.SIDE_RIGHT -> right
                else -> true
            }

        /** An accessibility window needs Android 5.1; older versions use the overlay permission given at install. */
        @Suppress("DEPRECATION")
        fun windowType(sdk: Int = Build.VERSION.SDK_INT): Int =
            if (sdk >= 22) TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

        private const val TYPE_ACCESSIBILITY_OVERLAY = 2032
    }
}

/** One edge: a swipe inward toggles the bar, any other touch goes to [onReplay] or the buttons. */
private class EdgeColumn(
    context: Context,
    private val right: Boolean,
    private val replays: Boolean,
    private val onSwipe: () -> Unit,
    private val onReplay: (ReplayPlan) -> Unit,
) : LinearLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val threshold = maxOf(2 * slop, (24 * resources.displayMetrics.density).roundToInt())
    private val recorder = TouchRecorder()
    private var downX = 0f
    private var downY = 0f

    init { orientation = VERTICAL }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.rawX
            downY = event.rawY
        }
        val x = abs(event.rawX - downX)
        return event.actionMasked == MotionEvent.ACTION_MOVE && x > slop && x > abs(event.rawY - downY)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                recorder.down(event.rawX, event.rawY, event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> recorder.move(event.rawX, event.rawY, event.x, event.y, event.eventTime, event.historySize,
                { event.getHistoricalX(it) }, { event.getHistoricalY(it) }, { event.getHistoricalEventTime(it) })
            MotionEvent.ACTION_UP -> {
                recorder.up(event.rawX, event.rawY, event.eventTime)
                val x = event.rawX - downX
                val inward = if (right) -x else x
                if (inward >= threshold && abs(x) > abs(event.rawY - downY)) post { onSwipe() }
                else if (replays) replayPlan()?.let { post { onReplay(it) } }
            }
            MotionEvent.ACTION_CANCEL -> recorder.cancel()
        }
        return true
    }

    private fun replayPlan(): ReplayPlan? = if (Build.VERSION.SDK_INT < 24) null else NavigationBarReplay.plan(
        recorder.points.toList(), slop.toFloat(), ViewConfiguration.getLongPressTimeout().toLong(),
        minOf(10_000L, TouchReplayApi24.maxDuration), NavigationBarReplay.usesContinuingStrokes(Build.VERSION.SDK_INT))
}

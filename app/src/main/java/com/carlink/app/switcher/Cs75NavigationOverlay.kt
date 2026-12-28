package com.carlink.app.switcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.DisplayMetrics
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import com.carlink.app.R
import com.andrerinas.openheadunit.contract.NavigationBarBackIntent
import com.carlink.core.core.Engine
import com.carlink.core.settings.CarBrandStore
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The navigation bar switch, stored separately for each chosen car. On by default for every car
 * (it needs CarLink's accessibility service to show anything). A car with nothing stored takes the
 * default, unless the driver already switched the bar off on another entry and never on anywhere:
 * an explicit Off is not undone by choosing a different car brand.
 */
internal object NavigationBarPreference {
    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("cs75_navigation_overlay", Context.MODE_PRIVATE)

    private fun key(context: Context): String = KEY_PREFIX + (CarBrandStore(context).chosen()?.name ?: "AUTO")
    private fun sideKey(context: Context): String = SIDE_PREFIX + (CarBrandStore(context).chosen()?.name ?: "AUTO")
    private fun hideDuringProjectionKey(context: Context): String = HIDE_PROJECTION_PREFIX + (CarBrandStore(context).chosen()?.name ?: "AUTO")

    enum class Side { LEFT, RIGHT, BOTH;
        companion object {
            fun fromStored(value: String?): Side = entries.firstOrNull { it.name == value } ?: Side.BOTH
        }
    }

    /**
     * The saved switch for the current car. Earlier trials kept a single `enabled` or `side`
     * (LEFT/RIGHT/OFF); that value moves once onto this car's key.
     */
    fun enabled(context: Context): Boolean = with(preferences(context)) {
        val key = key(context)
        if (contains("enabled") || contains("side")) {
            val previous = getBoolean("enabled", getString("side", null) in setOf("LEFT", "RIGHT"))
            edit().putBoolean(key, previous).remove("enabled").remove("side").apply()
        }
        if (contains(key)) getBoolean(key, DEFAULT_ENABLED) else defaultFor(all.filterKeys { it.startsWith(KEY_PREFIX) }.values)
    }

    const val DEFAULT_ENABLED = true
    private const val KEY_PREFIX = "enabled_"

    /** [stored]: what the other cars saved. The default, unless every saved value is an explicit Off. */
    internal fun defaultFor(stored: Collection<Any?>): Boolean {
        val values = stored.filterIsInstance<Boolean>()
        return if (values.isNotEmpty() && values.none { it }) false else DEFAULT_ENABLED
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(key(context), enabled).apply()
    }

    fun side(context: Context): Side = Side.fromStored(preferences(context).getString(sideKey(context), null))

    fun setSide(context: Context, side: Side) {
        preferences(context).edit().putString(sideKey(context), side.name).apply()
    }

    fun hideDuringProjection(context: Context): Boolean =
        preferences(context).getBoolean(hideDuringProjectionKey(context), DEFAULT_HIDE_DURING_PROJECTION)

    fun setHideDuringProjection(context: Context, hide: Boolean) {
        preferences(context).edit().putBoolean(hideDuringProjectionKey(context), hide).apply()
    }

    private const val SIDE_PREFIX = "edge_side_"
    private const val HIDE_PROJECTION_PREFIX = "hide_during_projection_"
    /** Shown over CarPlay and Android Auto unless the driver hides it there (every car). */
    const val DEFAULT_HIDE_DURING_PROJECTION = false
}

/** Pure edge-selection rule, shared with the unit tests. */
internal object NavigationBarEdgePolicy {
    fun isEnabled(side: NavigationBarPreference.Side, onRight: Boolean): Boolean = when (side) {
        NavigationBarPreference.Side.BOTH -> true
        NavigationBarPreference.Side.RIGHT -> onRight
        NavigationBarPreference.Side.LEFT -> !onRight
    }

    fun shouldAttach(enabled: Boolean, side: NavigationBarPreference.Side, onRight: Boolean): Boolean =
        enabled && isEnabled(side, onRight)
}

/**
 * When the 6 dp edge strips are attached. They stay up during CarPlay and Android Auto
 * ([projectionInFront] true): removing them in v1.6.6 made it impossible to swipe the bar
 * open to go back.
 */
internal object NavigationBarStrips {
    fun shouldAttach(enabled: Boolean, projectionInFront: Boolean, hideDuringProjection: Boolean): Boolean =
        enabled && (!projectionInFront || !hideDuringProjection)
}

/** Route the bar's Back to the active Android Auto transport, without changing CarPlay/system Back. */
internal object NavigationBarBackPolicy {
    fun shouldSendToAndroidAuto(projections: Set<Engine>): Boolean = Engine.ANDROID_AUTO in projections

    fun shouldFallBackToSystemBack(resultCode: Int, projections: Set<Engine>): Boolean =
        resultCode != Activity.RESULT_OK && shouldSendToAndroidAuto(projections)
}

/**
 * The CS75 Plus navigation bar: a 6 dp strip on each screen edge; an inward swipe from an edge
 * opens the bar on that edge, the same swipe again closes it.
 *
 * An overlay window cannot hand a touch it has received to the app below, so a touch on a closed
 * strip that is not an inward swipe (a tap, a long press, a vertical drag) is replayed to the app
 * underneath with [AccessibilityService.dispatchGesture] while the strip is briefly untouchable.
 * The strips stay up while CarPlay or Android Auto is on screen, so an inward swipe can still
 * open the bar to go back. v1.6.6 removed them during projection, which blocked that swipe.
 */
internal class Cs75NavigationOverlay(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val preferences = NavigationBarPreference.preferences(service)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
    private val vehicle = service.getSharedPreferences(CarBrandStore.PREFS, Context.MODE_PRIVATE)
    private val brandListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == CarBrandStore.KEY_BRAND) refresh()
    }
    private val roots = mutableListOf<View>()
    private var expandedRight: Boolean? = null
    private var projectionInFront = false

    fun start() {
        NavigationBarPreference.enabled(service) // Migrate before observing changes.
        vehicle.registerOnSharedPreferenceChangeListener(brandListener)
        preferences.registerOnSharedPreferenceChangeListener(listener)
        refresh()
    }

    fun stop() {
        vehicle.unregisterOnSharedPreferenceChangeListener(brandListener)
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
        remove()
        expandedRight = null
    }

    /**
     * CarPlay or Android Auto came to the front (true) or left it (false). An open bar is
     * closed so it does not sit on the new session; the edge strips stay attached.
     */
    fun setProjectionInFront(inFront: Boolean) {
        if (inFront == projectionInFront) return
        projectionInFront = inFront
        refresh()
    }

    private fun refresh() {
        expandedRight = null
        render()
    }

    private fun render() {
        remove()
        if (!NavigationBarStrips.shouldAttach(
                enabled = NavigationBarPreference.enabled(service),
                projectionInFront = projectionInFront,
                hideDuringProjection = NavigationBarPreference.hideDuringProjection(service),
            )) return
        val side = NavigationBarPreference.side(service)
        if (NavigationBarEdgePolicy.shouldAttach(NavigationBarPreference.enabled(service), side, onRight = false)) addEdge(onRight = false)
        if (NavigationBarEdgePolicy.shouldAttach(NavigationBarPreference.enabled(service), side, onRight = true)) addEdge(onRight = true)
    }

    private fun addEdge(onRight: Boolean) {
        val manager = windows ?: return
        val expanded = expandedRight == onRight
        lateinit var params: WindowManager.LayoutParams
        lateinit var view: GestureColumn
        view = GestureColumn(
            service,
            onRight,
            passThrough = !expanded,
            onSwipe = {
                expandedRight = if (expandedRight == onRight) null else onRight
                render()
            },
            onReplay = { plan -> replay(manager, view, params, plan) },
        )
        if (expanded) {
            val width = (service.resources.displayMetrics.heightPixels * 0.115f).roundToInt()
            view.background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = NavigationBarPill.radius(width) // CarLink: half-circle ends.
            }
            // CarLink: keep the buttons off the rounded ends.
            val endPadding = NavigationBarPill.endPadding(width, dp(4))
            view.setPadding(0, endPadding, 0, endPadding)
            addNavigationButtons(view)
        } else {
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val width = if (expanded) (service.resources.displayMetrics.heightPixels * 0.115f).roundToInt() else dp(6)
        // CarLink: the open bar spans the real screen less the same gap above and below, instead of the full height.
        val height = if (expanded) {
            NavigationBarPill.height(realScreenHeight(manager), NavigationBarPill.gap(statusBarHeight(), density()), width)
        } else {
            NavigationBarReplay.stripHeight(
                expanded = false,
                projectionInFront = projectionInFront,
                realScreenHeight = if (projectionInFront) realScreenHeight(manager) else 0,
                fraction = PROJECTION_EDGE_HEIGHT_FRACTION,
            )
        }
        // CarLink: the open bar is laid out on the whole screen, so centring leaves equal gaps above and below.
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            if (expanded) WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else 0
        params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or if (onRight) Gravity.RIGHT else Gravity.LEFT
            y = 0 // CENTER_VERTICAL centres the strip only with no vertical offset.
            title = service.getString(R.string.carlink_cs75_nav_title)
        }
        attach(manager, view, params)
    }

    /** The screen height including the system bars: the strip's height is a share of it. */
    @Suppress("DEPRECATION")
    private fun realScreenHeight(manager: WindowManager): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.currentWindowMetrics.bounds.height()
        } else {
            DisplayMetrics().also { manager.defaultDisplay.getRealMetrics(it) }.heightPixels
        }

    /**
     * Sends a touch the closed strip received to the app below: the strip stops taking touches,
     * the recorded path is dispatched, and the strip takes touches again when the last part ends.
     * A rest at the start (long press, then drag) goes as a stationary stroke that the move
     * continues, so the app sees the long press.
     */
    private fun replay(
        manager: WindowManager,
        view: View,
        params: WindowManager.LayoutParams,
        plan: ReplayPlan,
    ) {
        if (view !in roots) return
        fun setTouchable(touchable: Boolean) {
            if (view !in roots) return
            params.flags = if (touchable) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            try {
                manager.updateViewLayout(view, params)
            } catch (error: IllegalArgumentException) {
                Log.w(TAG, "navigation strip already removed", error)
            }
        }
        fun dispatch(gesture: GestureDescription, callback: AccessibilityService.GestureResultCallback): Boolean = try {
            service.dispatchGesture(gesture, callback, null)
        } catch (error: IllegalStateException) {
            Log.w(TAG, "touch replay unavailable", error)
            false
        }
        setTouchable(false)
        val restore = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = setTouchable(true)
            override fun onCancelled(gestureDescription: GestureDescription?) = setTouchable(true)
        }
        if (NavigationBarReplay.usesContinuingStrokes(Build.VERSION.SDK_INT)) {
            Api26NavigationBarReplay.dispatch(plan, ::toPath, ::dispatch, restore, ::setTouchable)
            return
        }
        // API 25 has only the 3-argument StrokeDescription. The plan is a single segment there (supportsContinue = false).
        val first = plan.segments.first()
        val stroke = GestureDescription.StrokeDescription(toPath(first.points), 0, first.durationMillis.coerceAtLeast(1L))
        if (!dispatch(GestureDescription.Builder().addStroke(stroke).build(), restore)) setTouchable(true)
    }

    private fun toPath(points: List<TouchPoint>): Path = Path().apply {
        val xy = NavigationBarReplay.pathPoints(points)
        moveTo(xy[0].first.coerceAtLeast(0f), xy[0].second.coerceAtLeast(0f))
        for (i in 1 until xy.size) lineTo(xy[i].first.coerceAtLeast(0f), xy[i].second.coerceAtLeast(0f))
    }

    private fun performNavigationBarBack() {
        if (!NavigationBarBackPolicy.shouldSendToAndroidAuto(ProjectionVisibility.front.value.projections)) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            return
        }

        // The projection can be visible before its transport is ready to accept a key.
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (NavigationBarBackPolicy.shouldFallBackToSystemBack(
                        resultCode, ProjectionVisibility.front.value.projections,
                    )) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                }
            }
        }
        service.sendOrderedBroadcast(
            NavigationBarBackIntent().setPackage(service.packageName),
            null, resultReceiver, null, Activity.RESULT_CANCELED, null, null,
        )
    }

    internal fun addNavigationButtons(view: LinearLayout) {
        NavigationBarButtons.populate(
            view, service,
            onBack = ::performNavigationBarBack,
            onHome = { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) },
            onApps = { openDestination(Intent(service, InstalledAppsActivity::class.java)) },
            onCarLink = { NavigationBarDestinations.carLinkHome(service)?.let { openDestination(it) } },
            onAndroidSettings = { openDestination(Intent(Settings.ACTION_SETTINGS)) },
        )
    }

    private fun attach(windows: WindowManager, view: View, params: WindowManager.LayoutParams) {
        try {
            windows.addView(view, params)
            roots.add(view)
        } catch (error: WindowManager.BadTokenException) {
            Log.w(TAG, "Accessibility overlay unavailable", error)
        }
    }

    private fun openDestination(intent: Intent): Boolean {
        try {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            return false
        } catch (_: SecurityException) {
            return false
        }
        expandedRight = null
        render()
        return true
    }

    private fun remove() {
        for (view in roots) {
            try {
                windows?.removeViewImmediate(view)
            } catch (error: IllegalArgumentException) {
                // The system already dropped the window (for example when the service disconnected).
                Log.w(TAG, "navigation overlay already removed", error)
            }
        }
        roots.clear()
    }

    private fun dp(value: Int): Int = (value * density()).roundToInt()

    private fun density(): Float = service.resources.displayMetrics.density

    /** The status bar height registered in the system; it stays the same while the status bar is hidden. */
    private fun statusBarHeight(): Int {
        val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) service.resources.getDimensionPixelSize(id) else 0
    }

    /**
     * One edge. Closed ([passThrough]): an inward horizontal swipe toggles the bar and anything
     * else is handed to [onReplay]. Open: the buttons get their clicks and an inward swipe on the
     * bar closes it.
     */
    private class GestureColumn(
        context: Context,
        private val onRight: Boolean,
        private val passThrough: Boolean,
        private val onSwipe: () -> Unit,
        private val onReplay: (plan: ReplayPlan) -> Unit,
    ) : LinearLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val threshold = maxOf(2 * slop, (24 * resources.displayMetrics.density).roundToInt())
        private var downX = 0f
        private var downY = 0f
        private val recorder = TouchRecorder()
        private var intercepting = false

        init { orientation = VERTICAL }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    intercepting = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = abs(event.rawX - downX)
                    val y = abs(event.rawY - downY)
                    if (x > slop && x > y) intercepting = true
                }
                MotionEvent.ACTION_CANCEL -> intercepting = false
            }
            return intercepting
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    recorder.down(event.rawX, event.rawY, event.eventTime)
                }
                MotionEvent.ACTION_MOVE -> recorder.move(
                    rawX = event.rawX, rawY = event.rawY, x = event.x, y = event.y, eventTime = event.eventTime,
                    historySize = event.historySize,
                    historicalX = { event.getHistoricalX(it) },
                    historicalY = { event.getHistoricalY(it) },
                    historicalTime = { event.getHistoricalEventTime(it) },
                )
                MotionEvent.ACTION_UP -> {
                    recorder.up(event.rawX, event.rawY, event.eventTime)
                    val x = event.rawX - downX
                    val y = event.rawY - downY
                    val towardCenter = if (onRight) -x else x
                    if (towardCenter >= threshold && abs(x) > abs(y)) {
                        post { onSwipe() }
                    } else if (passThrough) {
                        val plan = NavigationBarReplay.plan(
                            points = recorder.points.toList(),
                            touchSlop = slop.toFloat(),
                            longPressMillis = ViewConfiguration.getLongPressTimeout().toLong(),
                            maxDurationMillis = minOf(MAX_REPLAY_MILLIS, GestureDescription.getMaxGestureDuration()),
                            supportsContinue = NavigationBarReplay.usesContinuingStrokes(Build.VERSION.SDK_INT),
                        )
                        if (plan != null) post { onReplay(plan) }
                    }
                    intercepting = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    recorder.cancel()
                    intercepting = false
                }
            }
            return true
        }
    }

    private companion object {
        const val TAG = "Cs75NavigationOverlay"
        const val MAX_REPLAY_MILLIS = 10_000L
        /** A closed strip during projection covers this share of the screen height, in the middle of the edge. */
        const val PROJECTION_EDGE_HEIGHT_FRACTION = 0.70f
    }
}

/**
 * Where the navigation bar's buttons go.
 *
 * The CarLink icon opens CarLink's launcher screen (Home) through
 * [android.content.pm.PackageManager.getLaunchIntentForPackage]. In v1.7.15 it briefly opened
 * CarLink's Settings ([com.carlink.app.ui.HomeActivity.carSettingsIntent]); that was reverted at
 * the driver's request.
 */
internal object NavigationBarDestinations {
    fun carLinkHome(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
}

/** The bar's five buttons, built the same way for the live overlay and for the screenshot gallery. */
internal object NavigationBarButtons {
    fun populate(
        view: LinearLayout,
        context: Context,
        onBack: () -> Unit,
        onHome: () -> Unit,
        onApps: () -> Unit,
        onCarLink: () -> Unit,
        onAndroidSettings: () -> Unit,
    ) {
        view.button(context, R.drawable.carlink_ic_arrow_back, R.string.carlink_cs75_nav_back, action = onBack)
        view.button(context, R.drawable.carlink_ic_home, R.string.carlink_cs75_nav_home, action = onHome)
        view.button(context, R.drawable.carlink_ic_dashboard, R.string.carlink_cs75_nav_apps, action = onApps)
        view.button(context, R.mipmap.carlink_box_launcher, R.string.app_name, tintWhite = false, action = onCarLink)
        view.button(context, R.drawable.carlink_ic_settings, R.string.carlink_cs75_nav_settings, action = onAndroidSettings)
    }

    private fun LinearLayout.button(context: Context, icon: Int, label: Int, tintWhite: Boolean = true, action: () -> Unit) {
        fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
        val button = object : ImageButton(context) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                val iconSize = minOf(dp(32), w, h)
                val left = (w - iconSize) / 2
                val top = (h - iconSize) / 2
                setPadding(left, top, w - iconSize - left, h - iconSize - top)
            }
        }.apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setImageResource(icon)
            if (tintWhite) setColorFilter(Color.WHITE)
            contentDescription = context.getString(label)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), null,
                GradientDrawable().apply { setColor(Color.WHITE) },
            )
            setOnClickListener { action() }
        }
        addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }
}

/**
 * The replay on API 26 and up, where a stroke can continue another ([GestureDescription.StrokeDescription.continueStroke]).
 * Kept in its own class so that API 25 never loads a reference to these API-26-only calls while verifying
 * [Cs75NavigationOverlay]; the caller reaches it only after checking the SDK level.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
internal object Api26NavigationBarReplay {
    fun dispatch(
        plan: ReplayPlan,
        toPath: (List<TouchPoint>) -> Path,
        dispatch: (GestureDescription, AccessibilityService.GestureResultCallback) -> Boolean,
        restore: AccessibilityService.GestureResultCallback,
        setTouchable: (Boolean) -> Unit,
    ) {
        val first = plan.segments.first()
        val firstStroke = GestureDescription.StrokeDescription(
            toPath(first.points), 0, first.durationMillis.coerceAtLeast(1L), first.willContinue,
        )
        val last = plan.segments.getOrNull(1)
        if (last == null) {
            if (!dispatch(GestureDescription.Builder().addStroke(firstStroke).build(), restore)) setTouchable(true)
            return
        }
        // The finger is down after the first part: if the move cannot go, a short stroke at the same
        // point lifts it, so no finger stays stuck on the app below.
        fun endTouchAtStart() {
            val end = try {
                firstStroke.continueStroke(toPath(listOf(first.points.first())), 0, FALLBACK_END_MILLIS, false)
            } catch (error: IllegalArgumentException) {
                Log.w(TAG, "touch replay could not end the held touch", error)
                setTouchable(true)
                return
            }
            if (!dispatch(GestureDescription.Builder().addStroke(end).build(), restore)) setTouchable(true)
        }
        val afterHold = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                val move = try {
                    GestureDescription.Builder()
                        .addStroke(firstStroke.continueStroke(toPath(last.points), 0, last.durationMillis.coerceAtLeast(1L), false))
                        .build()
                } catch (error: IllegalArgumentException) {
                    Log.w(TAG, "touch replay move rejected", error)
                    return endTouchAtStart()
                }
                if (!dispatch(move, restore)) endTouchAtStart()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) = setTouchable(true)
        }
        if (!dispatch(GestureDescription.Builder().addStroke(firstStroke).build(), afterHold)) setTouchable(true)
    }

    private const val TAG = "Cs75NavigationOverlay"
    private const val FALLBACK_END_MILLIS = 10L
}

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
    const val DEFAULT_HIDE_DURING_PROJECTION = true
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
            onReplay = { stroke, duration -> replay(manager, view, params, stroke, duration) },
        )
        if (expanded) {
            view.background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(12).toFloat()
            }
            view.setPadding(0, dp(4), 0, dp(4))
            addNavigationButtons(view)
        } else {
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        params = WindowManager.LayoutParams(
            if (expanded) (service.resources.displayMetrics.heightPixels * 0.115f).roundToInt() else dp(6),
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or if (onRight) Gravity.RIGHT else Gravity.LEFT
            title = service.getString(R.string.carlink_cs75_nav_title)
        }
        attach(manager, view, params)
    }

    /**
     * Sends a touch the closed strip received to the app below: the strip stops taking touches,
     * the same stroke is dispatched, and the strip takes touches again when it ends.
     */
    private fun replay(
        manager: WindowManager,
        view: View,
        params: WindowManager.LayoutParams,
        stroke: Path,
        durationMillis: Long,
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
        setTouchable(false)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(stroke, 0, durationMillis.coerceIn(1L, MAX_REPLAY_MILLIS)))
            .build()
        val restore = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = setTouchable(true)
            override fun onCancelled(gestureDescription: GestureDescription?) = setTouchable(true)
        }
        val sent = try {
            service.dispatchGesture(gesture, restore, null)
        } catch (error: IllegalStateException) {
            Log.w(TAG, "touch replay unavailable", error)
            false
        }
        if (!sent) setTouchable(true)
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

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).roundToInt()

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
        private val onReplay: (stroke: Path, durationMillis: Long) -> Unit,
    ) : LinearLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val threshold = maxOf(2 * slop, (24 * resources.displayMetrics.density).roundToInt())
        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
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
                    downTime = event.eventTime
                }
                MotionEvent.ACTION_UP -> {
                    val x = event.rawX - downX
                    val y = event.rawY - downY
                    val towardCenter = if (onRight) -x else x
                    if (towardCenter >= threshold && abs(x) > abs(y)) {
                        post { onSwipe() }
                    } else if (passThrough) {
                        val stroke = Path().apply {
                            moveTo(downX.coerceAtLeast(0f), downY.coerceAtLeast(0f))
                            lineTo(event.rawX.coerceAtLeast(0f), event.rawY.coerceAtLeast(0f))
                        }
                        val duration = event.eventTime - downTime
                        post { onReplay(stroke, duration) }
                    }
                    intercepting = false
                }
                MotionEvent.ACTION_CANCEL -> intercepting = false
            }
            return true
        }
    }

    private companion object {
        const val TAG = "Cs75NavigationOverlay"
        const val MAX_REPLAY_MILLIS = 10_000L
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
        view.button(context, R.mipmap.ic_launcher, R.string.app_name, tintWhite = false, action = onCarLink)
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

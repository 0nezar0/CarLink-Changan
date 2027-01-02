package com.carlink.legacy.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import com.andrerinas.openheadunit.utils.Settings
import com.carlink.legacy.aibox.AiBoxUsbGrant
import com.carlink.legacy.autokit.AutoKitAndroidAutoDpi
import com.carlink.legacy.autokit.AutoKitCarPlaySize
import com.carlink.legacy.autokit.AutoKitLink
import com.carlink.legacy.autokit.AutoKitNightMode
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.carlink.legacy.car.ProjectionFront
import com.shilapi.xcertplay.CarPlayHostActivity
import com.shilapi.xcertplay.autoreceiver.DiAutoReceiver
import com.shilapi.xcertplay.host.R
import kotlin.math.abs
import kotlin.math.min

/**
 * The small round button over CarPlay and Android Auto, and the panel it opens: change phone, day and
 * night, dim the screen, CarLink's Home, disconnect. It is a view inside the projection's own window, so
 * it needs no permission to draw over other apps and is gone whenever the projection is.
 */
object CarLinkFloatingPanel : Application.ActivityLifecycleCallbacks {
    private const val TAG = "carlink-floating"

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(this)
        com.carlink.legacy.connection.LiteMode.install(app)
        com.carlink.legacy.connection.MusicResume.install(app)
        com.carlink.legacy.diagnostics.LinkClock.install(app)
        DiAutoReceiver.quietPermission = AiBoxUsbGrant::request
        DiAutoReceiver.resetUsbPort = com.shilapi.xcertplay.transport.UsbPortReset::reset
        AapProjectionActivity.exitMenu = ::toggle
        AapProjectionActivity.waiting = CarLinkAndroidAutoWaiting
        AapProjectionActivity.turned = { activity ->
            activity.startActivity(Intent(activity, CarLinkLegacyActivity::class.java).putExtra("page", "reconnect")
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
    }

    /** The engines' own menu gestures and Android Auto's Back open this panel, with or without the button. */
    fun toggle(activity: Activity): Boolean {
        val window = activity.window.decorView as? ViewGroup ?: return false
        val layer = window.findViewWithTag<View>(TAG) as? FloatingLayer ?: return false
        layer.toggle()
        return true
    }

    override fun onActivityResumed(activity: Activity) {
        if (!isProjection(activity)) return
        attach(activity)
        ProjectionFront.resumed(activity)
    }

    internal fun attach(activity: Activity) {
        val window = activity.window.decorView as? ViewGroup ?: return
        window.findViewWithTag<View>(TAG)?.let(window::removeView)
        window.addView(FloatingLayer(activity).apply { tag = TAG },
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) {
        if (isProjection(activity)) ProjectionFront.paused(activity)
    }

    private fun isProjection(activity: Activity) =
        activity is CarPlayHostActivity || activity is AapProjectionActivity || activity is LegacyAutoKitActivity

    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) {
        // A finished projection takes its dimming with it.
        if (activity.isFinishing && isProjection(activity)) {
            LegacySettingsPrefs.dimLevel = 0
        }
    }
}

/** Covers the projection but takes no touch of its own: only the button and the open panel do. */
internal class FloatingLayer(private val activity: Activity) : FrameLayout(activity) {
    private val palette = CarLinkPalette.of(activity)
    private val shade = View(activity).apply { setBackgroundColor(Color.BLACK) }
    private val bubble = ImageView(activity)
    private var panel: View? = null
    /** A size was picked that the running session does not show yet. */
    private var sizePending = false
    /** The percent on the Custom size page while it is open. */
    private var customPercent: Int? = null
    /** The panel is drawn with this one: smaller where the screen is small. */
    private var ui: Context = activity
    private val bubbleSize = maxOf(activity.dpPx(40), CarLinkScale.compact(activity).dpPx(52))
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR // positions are kept from the left in every language
        addView(shade, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        bubble.apply {
            setImageResource(R.drawable.ic_carplay)
            contentDescription = activity.getString(R.string.carlink_switcher_bubble)
            val p = activity.dpPx(8)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(withAlpha(palette.surfaceHigh, 0.86f))
                setStroke(maxOf(1, activity.dpPx(1)), palette.primary)
            }
            alpha = IDLE_ALPHA
            setOnClickListener { open() }
            isFocusable = false // wheel and knob keys belong to the projection
            visibility = restingVisibility()
            setOnTouchListener(Drag())
        }
        addView(bubble, LayoutParams(bubbleSize, bubbleSize))
        dim(LegacySettingsPrefs.dimLevel)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val (x, y) = LegacySettingsPrefs.floatingPosition(activity)
        place(x * (width - bubbleSize), y * (height - bubbleSize))
    }

    /** A turned screen: an open panel is laid out again for the new shape. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (panel != null && oldw > 0) post { if (panel != null) open() }
    }

    private fun place(x: Float, y: Float) {
        bubble.translationX = x.coerceIn(0f, maxOf(0, width - bubbleSize).toFloat())
        bubble.translationY = y.coerceIn(0f, maxOf(0, height - bubbleSize).toFloat())
    }

    /** It rests where the driver lets go; a touch that did not move is a tap. */
    private inner class Drag : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var moved = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = v.translationX; startY = v.translationY
                    moved = false
                    v.alpha = 1f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) place(startX + dx, startY + dy)
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = IDLE_ALPHA
                    if (moved) LegacySettingsPrefs.setFloatingPosition(activity,
                        v.translationX / maxOf(1, width - bubbleSize), v.translationY / maxOf(1, height - bubbleSize))
                    else v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> v.alpha = IDLE_ALPHA
            }
            return true
        }
    }

    private fun dim(level: Int) {
        LegacySettingsPrefs.dimLevel = level
        shade.alpha = DIM[level]
        shade.visibility = if (level == 0) View.GONE else View.VISIBLE
    }

    fun close() {
        customPercent = null
        hidePanel()
    }

    private fun hidePanel() {
        panel?.let(::removeView)
        panel = null
        bubble.visibility = restingVisibility()
    }

    private fun restingVisibility() = if (buttonWanted()) View.VISIBLE else View.GONE

    /** A box has its own switch, apart from the floating switcher. */
    private fun buttonWanted() = when {
        activity is LegacyAutoKitActivity -> LegacySettingsPrefs.autoKitFloating(activity)
        activity is AapProjectionActivity && com.carlink.legacy.connection.LegacySessionSettings.aiBoxSession -> LegacySettingsPrefs.aiBoxFloating(activity)
        else -> LegacySettingsPrefs.floatingButton(activity)
    }

    fun toggle() = if (panel == null) open() else close()

    fun open() {
        hidePanel()
        bubble.visibility = View.GONE
        ui = CarLinkScale.compact(activity)
        val c = ui
        val room = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val upright = room < c.dpPx(520)
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true // a tap between the buttons does not close the panel
            background = glassCardDrawable(c, palette, radiusDp = 24f, fill = palette.surface)
            val p = c.dpPx(16)
            setPadding(p, p, p, p)
            layoutDirection = resources.configuration.layoutDirection
            customPercent?.let { customSizePage(this, it); return@apply }
            addView(header())
            sessionInfo()?.takeIf { !it.box }?.let { addView(transportBadge(it), wide(10).apply { width = LinearLayout.LayoutParams.WRAP_CONTENT }) }
            addView(tiles())
            sizes()?.let { addView(it, wide(12)) }
            if (activity is LegacyAutoKitActivity && sizePending) addView(
                row(R.string.carlink_box_size_apply_now, R.drawable.carlink_ic_sync, palette.primary) { applyBoxSize() }, wide(10))
            // Two in a line: on a 480 dp high car screen every button is there without scrolling.
            val home = row(R.string.carlink_switcher_home, R.drawable.carlink_ic_home) { home("home") }
            if (activity is LegacyAutoKitActivity) addView(pair(row(R.string.carlink_box_panel_home, R.drawable.carlink_ic_home) { home("home") },
                row(R.string.carlink_settings_title, R.drawable.carlink_ic_settings) { home("settings") }), wide(10))
            else {
                addView(pair(row(R.string.carlink_switcher_switch_title, R.drawable.carlink_ic_sync) { home("phones") }, home), wide(10))
                // A phone held upright has no room for three in a line.
                if (upright) {
                    addView(connectionTypeRow(), wide(10))
                    addView(pair(row(R.string.carlink_settings_title, R.drawable.carlink_ic_settings) { home("settings") },
                        row(R.string.carlink_home_disconnect, R.drawable.carlink_ic_link_off, palette.error) { disconnect() }), wide(10))
                }
                // Connection type beside Settings and Disconnect: one line, so a 480 dp high car screen still
                // shows every button without scrolling, also while a new size waits for its reconnect.
                else addView(LinearLayout(c).apply {
                    addView(connectionTypeRow(), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.3f))
                    addView(row(R.string.carlink_settings_title, R.drawable.carlink_ic_settings) { home("settings") },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = c.dpPx(10) })
                    addView(row(R.string.carlink_home_disconnect, R.drawable.carlink_ic_link_off, palette.error) { disconnect() },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = c.dpPx(10) })
                }, wide(10))
            }
            if (activity is LegacyAutoKitActivity)
                addView(row(R.string.carlink_home_disconnect, R.drawable.carlink_ic_link_off, palette.error) { disconnect() }, wide(10))
        }
        card.followLanguageDirection()
        val scroll = ScrollView(c).apply {
            isVerticalScrollBarEnabled = false
            addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        panel = FrameLayout(c).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            setOnClickListener { close() }
            val m = c.dpPx(12)
            setPadding(m, m, m, m)
            // One width everywhere, so the panel is the same size with CarPlay, Android Auto and a box. It is
            // the width Connection type needs beside Settings and Disconnect without a label wrapping; the box,
            // with fewer buttons, has room to spare. On a wide car screen it keeps to 55%, so the projection
            // beside it stays the larger part; a phone held upright, with no projection beside it, fills its width.
            val cap = if (upright) room else room * 55 / 100
            addView(scroll, LayoutParams(minOf(c.dpPx(PANEL_WIDTH_DP), room - 2 * m, cap), LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun wide(top: Int) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dpPx(top) }

    private fun pair(first: View, second: View) = LinearLayout(ui).apply {
        addView(first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(second, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = ui.dpPx(10) })
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = true) = TextView(ui).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun header() = LinearLayout(ui).apply {
        gravity = Gravity.CENTER_VERTICAL
        // Who projects, how, and for how long, as modern CarLink's panel says it.
        val session = sessionInfo()
        if (session == null) {
            addView(label(activity.getString(R.string.carlink_box_app_name), 18f, palette.textPrimary),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            addView(ui.carLinkIcon(if (session.box) R.drawable.carlink_ic_box else if (session.androidAuto) R.drawable.carlink_ic_android else R.drawable.carlink_ic_phone_iphone,
                palette.success).apply {
                background = glassCardDrawable(ui, palette, radiusDp = 12f, fill = palette.surfaceHigh)
                val q = ui.dpPx(9)
                setPadding(q, q, q, q)
            }, LinearLayout.LayoutParams(ui.dpPx(40), ui.dpPx(40)).apply { marginEnd = ui.dpPx(12) })
            val texts = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(label(session.phoneName ?: session.engine, 18f, palette.textPrimary).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (session.phoneName != null) texts.addView(label(session.engine, 13f, palette.textSecondary, bold = false))
            session.connectedFor?.let { elapsed ->
                val line = LinearLayout(ui).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, ui.dpPx(4), 0, 0)
                }
                line.addView(View(ui).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.success) }
                }, LinearLayout.LayoutParams(ui.dpPx(8), ui.dpPx(8)).apply { marginEnd = ui.dpPx(6) })
                line.addView(label(activity.getString(R.string.carlink_switcher_connected_for, elapsed), 12f, palette.textPrimary, bold = false))
                texts.addView(line)
            }
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        addView(ui.carLinkIcon(R.drawable.carlink_ic_close, palette.textPrimary).apply {
            background = glassCircleDrawable(ui, palette)
            contentDescription = activity.getString(R.string.carlink_switcher_close)
            val p = ui.dpPx(11)
            setPadding(p, p, p, p)
            isClickable = true
            isFocusable = true
            setOnClickListener { close() }
        }, LinearLayout.LayoutParams(ui.dpPx(48), ui.dpPx(48)))
    }

    private fun tiles() = LinearLayout(ui).apply {
        setPadding(0, ui.dpPx(12), 0, 0)
        val cells = ArrayList<View>()
        // The box has its own day and night, size and restart, as in official CarLink Box's panel.
        if (activity is LegacyAutoKitActivity) {
            val night = LegacyAutoKitActivity.savedNightMode(activity)
            val (nightName, nightIcon) = when (night) {
                AutoKitNightMode.DAY -> R.string.carlink_settings_daynight_day to R.drawable.carlink_ic_light_mode
                AutoKitNightMode.NIGHT -> R.string.carlink_settings_daynight_night to R.drawable.carlink_ic_dark_mode
                else -> R.string.carlink_settings_daynight_auto to R.drawable.carlink_ic_brightness_auto
            }
            cells += tile(R.string.carlink_switcher_night, nightIcon, activity.getString(nightName)) {
                activity.changeNightMode(AutoKitNightMode.next(night))
                open()
            }
            cells += tile(R.string.carlink_box_floating_size, R.drawable.carlink_ic_display_settings, boxSizeName()) {
                nextBoxSize()
                sizePending = true
                open()
            }
        } else cells += tile(R.string.carlink_switcher_night, dayNightIcon(), activity.getString(dayNightName())) {
            LegacySettingsPrefs.setDayNight(activity, when (LegacySettingsPrefs.dayNight(activity)) {
                LegacySettingsPrefs.DAY_NIGHT_DAY -> LegacySettingsPrefs.DAY_NIGHT_NIGHT
                LegacySettingsPrefs.DAY_NIGHT_NIGHT -> LegacySettingsPrefs.DAY_NIGHT_AUTO
                else -> LegacySettingsPrefs.DAY_NIGHT_DAY
            })
            applyDayNight()
            open()
        }
        val level = LegacySettingsPrefs.dimLevel
        cells += tile(R.string.carlink_switcher_dimmer, R.drawable.carlink_ic_display_settings,
            if (level == 0) activity.getString(R.string.carlink_switcher_dimmer_off)
            else activity.getString(R.string.carlink_switcher_dimmer_level, level)) {
            dim((level + 1) % DIM.size)
            open()
        }
        // The stereo's own launcher (Android's Home); the projection keeps running, as in modern CarLink.
        if (activity !is LegacyAutoKitActivity) cells += tile(R.string.carlink_switcher_stereo_home, R.drawable.carlink_ic_home,
            activity.getString(R.string.carlink_switcher_stereo_home_value)) {
            close()
            runCatching {
                activity.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        for ((i, cell) in cells.withIndex()) addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            if (i > 0) marginStart = ui.dpPx(10)
        })
    }

    private fun boxShowsAndroidAuto() = AutoKitLink.state.engine == "Android Auto"

    private fun boxSizeName(): String {
        val automatic = activity.getString(R.string.carlink_box_size_auto_direct)
        if (boxShowsAndroidAuto()) return AutoKitAndroidAutoDpi.savedDpi(activity).let {
            when (it) {
                AutoKitAndroidAutoDpi.AUTO -> automatic
                AutoKitAndroidAutoDpi.WIDE -> activity.getString(R.string.carlink_box_aa_dpi_wide)
                else -> "$it dpi"
            }
        }
        return when (AutoKitCarPlaySize.widthMm(activity)) {
            AutoKitCarPlaySize.LARGE -> activity.getString(R.string.carlink_box_size_large)
            AutoKitCarPlaySize.MEDIUM -> activity.getString(R.string.carlink_box_size_medium)
            AutoKitCarPlaySize.SMALL -> activity.getString(R.string.carlink_box_size_small)
            else -> automatic
        }
    }

    private fun nextBoxSize() {
        fun after(all: List<Int>, now: Int) = all[(all.indexOf(now) + 1) % all.size]
        if (boxShowsAndroidAuto()) AutoKitAndroidAutoDpi.setSavedDpi(activity,
            after(AutoKitAndroidAutoDpi.CHOICES, AutoKitAndroidAutoDpi.savedDpi(activity)))
        else AutoKitCarPlaySize.setWidthMm(activity, after(AutoKitCarPlaySize.CHOICES, AutoKitCarPlaySize.widthMm(activity)))
    }

    private fun applyBoxSize() {
        if ((activity as? LegacyAutoKitActivity)?.applySize() != true) return
        sizePending = false
        close()
    }

    /** The box's size is a tile of its own. */
    private fun sizes(): View? {
        val carPlay = activity !is AapProjectionActivity
        if (activity is LegacyAutoKitActivity) return null
        val all = LegacySettingsPrefs.SIZES
        val shown = if (carPlay) all else runCatching {
            LegacySettingsPrefs.differentSizes(HeadUnitScreenConfig::automaticDensityDpi)
        }.getOrDefault(all)
        val saved = if (carPlay) LegacySettingsPrefs.interfaceSize(activity) else LegacySettingsPrefs.androidAutoSize(activity)
        // A size the screen has no room for draws as the largest one that is shown.
        val current = shown.lastOrNull { all.indexOf(it) <= all.indexOf(saved) }
        return LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            // Custom sits beside the title: a line of its own made the panel too high for a car screen.
            addView(LinearLayout(ui).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label(activity.getString(R.string.carlink_settings_interface_size), 13f, palette.textSecondary),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(customSizeRow(carPlay, saved == LegacySettingsPrefs.SIZE_CUSTOM))
            })
            val line = LinearLayout(ui)
            shown.forEachIndexed { i, size ->
                val chosen = size == current
                line.addView(label(activity.getString(sizeName(size)), 13f, if (chosen) palette.onPrimary else palette.textPrimary).apply {
                    gravity = Gravity.CENTER
                    maxLines = 2
                    minHeight = ui.dpPx(48)
                    background = if (chosen) ionPillDrawable(ui, palette)
                        else glassCardDrawable(ui, palette, radiusDp = 999f, fill = palette.surfaceHigh)
                    isClickable = true
                    isFocusable = true
                    isSelected = chosen
                    setOnClickListener {
                        if (chosen) return@setOnClickListener
                        if (carPlay) LegacySettingsPrefs.setInterfaceSize(activity, size) else LegacySettingsPrefs.setAndroidAutoSize(activity, size)
                        sizePending = true
                        open()
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = ui.dpPx(6) })
            }
            addView(line, wide(8))
            if (sizePending) {
                addView(label(activity.getString(R.string.carlink_switcher_size_pending), 12f, palette.textSecondary, bold = false), wide(8))
                addView(row(R.string.carlink_switcher_size_reconnect, R.drawable.carlink_ic_sync, palette.primary) { reconnect() }, wide(8))
            }
        }
    }

    /** A size between the named ones, as in modern CarLink's panel. */
    private fun customSizeRow(carPlay: Boolean, chosen: Boolean) = LinearLayout(ui).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = if (chosen) ionPillDrawable(ui, palette) else glassCardDrawable(ui, palette, radiusDp = 999f, fill = palette.surfaceHigh)
        minimumHeight = ui.dpPx(44)
        setPadding(ui.dpPx(16), ui.dpPx(4), ui.dpPx(8), ui.dpPx(4))
        isClickable = true
        isFocusable = true
        isSelected = chosen
        val ink = if (chosen) palette.onPrimary else palette.textPrimary
        val percent = if (carPlay) LegacySettingsPrefs.interfacePercent(activity) else LegacySettingsPrefs.androidAutoPercent(activity)
        setOnClickListener { customPercent = percent; open() }
        addView(label(activity.getString(R.string.carlink_switcher_custom_size), 13f, ink))
        if (chosen) addView(label(activity.getString(R.string.carlink_switcher_size_percent, percent), 13f, ink),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.dpPx(8) })
        addView(ui.carLinkIcon(R.drawable.carlink_ic_chevron_right, ink), LinearLayout.LayoutParams(ui.dpPx(20), ui.dpPx(20)))
    }

    private fun customSizePage(card: LinearLayout, value: Int) {
        val carPlay = activity !is AapProjectionActivity
        val range = if (carPlay) LegacySettingsPrefs.CARPLAY_PERCENT else LegacySettingsPrefs.ANDROID_AUTO_PERCENT
        card.addView(LinearLayout(ui).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.carLinkIcon(R.drawable.carlink_ic_arrow_back, palette.textPrimary).apply {
                background = glassCircleDrawable(ui, palette)
                contentDescription = activity.getString(R.string.carlink_switcher_back)
                val p = ui.dpPx(11)
                setPadding(p, p, p, p)
                isClickable = true
                isFocusable = true
                setOnClickListener { customPercent = null; open() }
            }, LinearLayout.LayoutParams(ui.dpPx(48), ui.dpPx(48)).apply { marginEnd = ui.dpPx(12) })
            addView(label(activity.getString(R.string.carlink_switcher_custom_size), 18f, palette.textPrimary),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(label(activity.getString(if (carPlay) R.string.carlink_switcher_custom_size_carplay
            else R.string.carlink_switcher_custom_size_aa), 14f, palette.textSecondary, bold = false), wide(10))
        card.addView(label(activity.getString(R.string.carlink_switcher_size_percent, value), 28f, palette.primary).apply {
            gravity = Gravity.CENTER
        }, wide(12))
        card.addView(LinearLayout(ui).apply {
            listOf(-10, -5, 5, 10).forEachIndexed { i, by ->
                addView(label(if (by > 0) "+$by" else "\u2212${-by}", 16f, palette.textPrimary).apply {
                    textDirection = View.TEXT_DIRECTION_LTR // the sign stays before the number
                    gravity = Gravity.CENTER
                    minHeight = ui.dpPx(52)
                    background = glassCardDrawable(ui, palette, radiusDp = 999f, fill = palette.surfaceHigh)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { customPercent = (value + by).coerceIn(range); open() }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = ui.dpPx(8) })
            }
        }, wide(12))
        card.addView(label(activity.getString(R.string.carlink_switcher_custom_size_apply), 15f, palette.onPrimary).apply {
            gravity = Gravity.CENTER
            minHeight = ui.dpPx(52)
            background = ionPillDrawable(ui, palette)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (carPlay) LegacySettingsPrefs.setInterfacePercent(activity, value) else LegacySettingsPrefs.setAndroidAutoPercent(activity, value)
                sizePending = true
                customPercent = null
                open()
            }
        }, wide(12))
    }

    private fun sizeName(size: String) = when (size) {
        LegacySettingsPrefs.SIZE_SMALL -> R.string.carlink_settings_size_small
        LegacySettingsPrefs.SIZE_LARGE -> R.string.carlink_settings_size_large
        LegacySettingsPrefs.SIZE_EXTRA_LARGE -> R.string.carlink_settings_size_extra_large
        else -> R.string.carlink_settings_size_medium
    }

    private fun reconnect() {
        sizePending = false
        close()
        if (activity is CarPlayHostActivity) activity.reconnectWithSavedSize() else home("reconnect")
    }

    private class SessionInfo(val androidAuto: Boolean, val engine: String, val phoneName: String?, val connectedFor: String?,
        val wireless: Boolean, val box: Boolean = false)

    /** The running CarPlay or Android Auto session, or the box and what it shows. */
    private fun sessionInfo(): SessionInfo? {
        if (activity is LegacyAutoKitActivity) {
            val link = AutoKitLink.state
            return SessionInfo(boxShowsAndroidAuto(), link.engine ?: AutoKitLink.NAME, AutoKitLink.NAME.takeIf { link.engine != null },
                link.connectedAt?.let(::elapsedSince), wireless = false, box = true)
        }
        val androidAuto = activity is AapProjectionActivity
        if (!androidAuto && activity !is CarPlayHostActivity) return null
        val name = if (androidAuto) LegacySettingsPrefs.androidPhoneName(activity)
            else if (com.shilapi.xcertplay.DiPlayPreferences.phoneAddress(activity) == null) null
            else com.shilapi.xcertplay.DiPlayPreferences.phoneName(activity)
        val since = com.carlink.legacy.diagnostics.LinkClock.connectedSince(androidAuto)
        val elapsed = since?.let(::elapsedSince)
        val wireless = if (androidAuto) LegacySettingsPrefs.lastAndroidAutoWireless(activity)
            else com.shilapi.xcertplay.AirPlayPersistence.loadWirelessEnabled(activity)
        return SessionInfo(androidAuto, if (androidAuto) "Android Auto" else "CarPlay", name?.takeIf { it.isNotBlank() }, elapsed, wireless)
    }

    private fun elapsedSince(since: Long): String {
        val seconds = ((android.os.SystemClock.elapsedRealtime() - since) / 1000).coerceAtLeast(0)
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val sec = seconds % 60
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(java.util.Locale.US, "%d:%02d", m, sec)
    }

    /** Cable, or wireless with its way, as a badge on its own row. */
    private fun transportBadge(session: SessionInfo) = LinearLayout(ui).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = glassCardDrawable(ui, palette, radiusDp = 999f, fill = palette.surfaceHigh)
        val p = ui.dpPx(12)
        setPadding(p, ui.dpPx(6), p, ui.dpPx(6))
        val (text, icon) = networkCell(activity, session.wireless)
        addView(ui.carLinkIcon(icon, palette.success), LinearLayout.LayoutParams(ui.dpPx(18), ui.dpPx(18)).apply {
            marginEnd = ui.dpPx(8)
        })
        val words = if (session.wireless) activity.getString(R.string.carlink_transport_with_path,
            activity.getString(R.string.carlink_transport_wireless), activity.getString(text))
            else activity.getString(R.string.carlink_transport_cable)
        addView(label(words, 13f, palette.textPrimary))
    }

    private fun methodName(method: String) = activity.getString(when (method) {
        LegacySettingsPrefs.METHOD_SAME_WIFI -> R.string.carlink_settings_method_same_wifi
        LegacySettingsPrefs.METHOD_CAR_HOTSPOT -> R.string.carlink_settings_method_hotspot
        LegacySettingsPrefs.METHOD_WIFI_DIRECT -> R.string.carlink_settings_method_direct
        else -> R.string.carlink_settings_method_auto
    })

    private fun methodIcon(method: String) = when (method) {
        LegacySettingsPrefs.METHOD_SAME_WIFI -> R.drawable.carlink_ic_wifi
        LegacySettingsPrefs.METHOD_CAR_HOTSPOT -> R.drawable.carlink_ic_wifi_tethering
        LegacySettingsPrefs.METHOD_WIFI_DIRECT -> R.drawable.carlink_ic_p2p
        else -> R.drawable.carlink_ic_sync
    }

    private fun connectionTypeRow() = LinearLayout(ui).apply {
        val method = LegacySettingsPrefs.connectionMethod(activity)
        gravity = Gravity.CENTER_VERTICAL
        background = glassCardDrawable(ui, palette, radiusDp = 18f, fill = palette.surfaceHigh)
        minimumHeight = ui.dpPx(52)
        val p = ui.dpPx(14)
        setPadding(p, ui.dpPx(8), p, ui.dpPx(8))
        isClickable = true
        isFocusable = true
        contentDescription = activity.getString(R.string.carlink_home_network_sheet_title)
        setOnClickListener {
            connectionTypeSheet(activity, com.carlink.legacy.connection.LegacySessionSettings.startedPath(activity)).show()
        }
        addView(ui.carLinkIcon(methodIcon(method), palette.textPrimary), LinearLayout.LayoutParams(ui.dpPx(24), ui.dpPx(24)))
        val texts = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(activity.getString(R.string.carlink_home_network_sheet_title), 15f, palette.textPrimary))
        texts.addView(label(methodName(method), 13f, palette.primary))
        addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dpPx(12) })
        // The chevron drawable mirrors itself in right-to-left layouts.
        addView(ui.carLinkIcon(R.drawable.carlink_ic_chevron_right, palette.textSecondary),
            LinearLayout.LayoutParams(ui.dpPx(20), ui.dpPx(20)))
    }

    private fun tile(title: Int, icon: Int, value: String, onClick: () -> Unit) = LinearLayout(ui).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = glassCardDrawable(ui, palette, radiusDp = 18f, fill = palette.surfaceHigh)
        val p = ui.dpPx(12)
        setPadding(p, p, p, p)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        addView(ui.carLinkIcon(icon, palette.primary), LinearLayout.LayoutParams(ui.dpPx(26), ui.dpPx(26)))
        addView(label(activity.getString(title), 14f, palette.textPrimary).apply { gravity = Gravity.CENTER }, wide(6))
        addView(label(value, 12f, palette.textSecondary, bold = false).apply { gravity = Gravity.CENTER }, wide(2))
    }

    private fun row(title: Int, icon: Int, tint: Int = palette.textPrimary, onClick: () -> Unit) = LinearLayout(ui).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = glassCardDrawable(ui, palette, radiusDp = 18f, fill = palette.surfaceHigh)
        minimumHeight = ui.dpPx(52)
        val p = ui.dpPx(14)
        setPadding(p, ui.dpPx(8), p, ui.dpPx(8))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        addView(ui.carLinkIcon(icon, tint), LinearLayout.LayoutParams(ui.dpPx(24), ui.dpPx(24)))
        addView(label(activity.getString(title), 15f, tint), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = ui.dpPx(12)
        })
    }

    private fun dayNightIcon() = when (LegacySettingsPrefs.dayNight(activity)) {
        LegacySettingsPrefs.DAY_NIGHT_DAY -> R.drawable.carlink_ic_light_mode
        LegacySettingsPrefs.DAY_NIGHT_NIGHT -> R.drawable.carlink_ic_dark_mode
        LegacySettingsPrefs.DAY_NIGHT_SCHEDULE -> R.drawable.carlink_ic_schedule
        else -> R.drawable.carlink_ic_brightness_auto
    }

    private fun dayNightName() = when (LegacySettingsPrefs.dayNight(activity)) {
        LegacySettingsPrefs.DAY_NIGHT_DAY -> R.string.carlink_settings_daynight_day
        LegacySettingsPrefs.DAY_NIGHT_NIGHT -> R.string.carlink_settings_daynight_night
        LegacySettingsPrefs.DAY_NIGHT_SCHEDULE -> R.string.carlink_settings_daynight_schedule
        else -> R.string.carlink_settings_daynight_auto
    }

    /** In the running session, at once. */
    private fun applyDayNight() {
        val app: Context = activity.applicationContext
        if (activity is CarPlayHostActivity) activity.applySavedNightMode()
        if (activity is AapProjectionActivity) {
            Settings(app).nightMode = when (LegacySettingsPrefs.dayNight(app)) {
                LegacySettingsPrefs.DAY_NIGHT_DAY -> Settings.NightMode.DAY
                LegacySettingsPrefs.DAY_NIGHT_NIGHT -> Settings.NightMode.NIGHT
                else -> Settings.NightMode.AUTO
            }
            app.sendBroadcast(Intent(AapService.ACTION_REQUEST_NIGHT_MODE_UPDATE).setPackage(app.packageName))
        }
    }

    /** CarLink's own screen does the rest, exactly as its buttons there do. */
    private fun home(page: String) {
        close()
        activity.startActivity(Intent(activity, CarLinkLegacyActivity::class.java).putExtra("page", page)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun disconnect() {
        dim(0)
        if (activity is LegacyAutoKitActivity) activity.leave() else home("disconnect")
    }


    private companion object {
        const val IDLE_ALPHA = 0.7f
        /** The panel's width in dp, the official app's own on a car screen, one size for CarPlay, Android
         *  Auto and a box; capped to the screen so it still fits a narrow one. */
        const val PANEL_WIDTH_DP = 600
        val DIM = listOf(0f, 0.3f, 0.5f, 0.7f)
    }
}

package com.carlink.legacy.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.widget.ImageView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shilapi.xcertplay.host.R

/**
 * Modern CarLink's bottom sheet (`GlassSheet`) for Android Views: a title, an optional explanation,
 * then choices, fields and buttons in the order they are added. Used for every CarLink question, so
 * Android 4.4 does not show its own dialog frame.
 */
class CarLinkSheet(private val context: Context, title: String, body: String? = null) {
    private val palette = CarLinkPalette.of(context)
    private val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar)
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = context.resources.configuration.layoutDirection
        textDirection = View.TEXT_DIRECTION_LOCALE
        val pad = context.dpPx(20)
        setPadding(pad, context.dpPx(10), pad, context.dpPx(14))
    }
    private var buttons: LinearLayout? = null
    private var error: TextView? = null
    /** Modern CarLink's 1240 dp car sheet, on Lite's canvas (434 / 810). */
    private var maxWidthDp = 664
    private var explicitWidth = false
    private var structured = false
    private var centered = false
    private val choiceRows = ArrayList<View>()
    private var lastChoice: View? = null
    private var bodyView: TextView? = null
    private var logText: TextView? = null
    private var bodyLength = body?.length ?: 0

    /** A narrower sheet, for a page whose content is tall rather than wide (the full-log QR). */
    fun narrow() = apply { maxWidthDp = 420; explicitWidth = true }

    /** The phone list: narrower than a grid of choices. */
    fun moderate() = apply { maxWidthDp = 500; explicitWidth = true }
    private var grid: ViewGroup? = null
    private val tiles = ArrayList<View>()

    init {
        column.addView(View(context).apply { background = rounded(palette.hairline, 999f) },
            LinearLayout.LayoutParams(context.dpPx(32), context.dpPx(3)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = context.dpPx(8)
            })
        column.addView(label(title, 19f, palette.textPrimary, bold = true))
        if (!body.isNullOrEmpty()) {
            val explanation = label(body, 13f, palette.textSecondary, bold = false).apply {
                setPadding(0, context.dpPx(4), 0, 0)
            }
            bodyView = explanation
            column.addView(explanation)
        }
        column.addView(View(context), LinearLayout.LayoutParams(1, context.dpPx(10)))
    }

    /** One tappable row. [selected] null is a plain action; true or false shows the choice's mark. */
    fun choice(name: String, detail: String? = null, icon: Int? = null, selected: Boolean? = null, onPick: () -> Unit) = apply {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCardDrawable(context, palette, radiusDp = 16f,
                fill = if (selected == true) palette.primaryContainer else palette.glassInner)
            val h = context.dpPx(12)
            val v = context.dpPx(9)
            setPadding(h, v, h, v)
            minimumHeight = context.dpPx(42)
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss(); onPick() }
        }
        if (icon != null) row.addView(context.carLinkIcon(icon, if (selected == true) palette.primary else palette.textPrimary),
            LinearLayout.LayoutParams(context.dpPx(20), context.dpPx(20)).apply { marginEnd = context.dpPx(8) })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(name, 15f, palette.textPrimary, bold = true))
        if (!detail.isNullOrEmpty()) texts.addView(label(detail, 12f, palette.textSecondary, bold = false))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected != null) row.addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) setColor(palette.primary) else setColor(Color.TRANSPARENT)
                setStroke(context.dpPx(2), if (selected) palette.primary else palette.textTertiary)
            }
        }, LinearLayout.LayoutParams(context.dpPx(14), context.dpPx(14)).apply { marginStart = context.dpPx(6) })
        structured = true
        lastChoice = row
        choiceRows.add(row)
        column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = context.dpPx(6) })
    }


    /**
     * A preset tile of modern CarLink's `PresetGrid`: the icon on top, then the title with the check
     * when selected, then the description. Tiles are laid out in a grid, as many columns as fit.
     */
    fun preset(name: String, detail: String?, icon: Int?, selected: Boolean, enabled: Boolean = true, onPick: () -> Unit) = apply {
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCardDrawable(context, palette, radiusDp = 18f,
                fill = if (selected) palette.primaryContainer else palette.glassInner)
            val pad = context.dpPx(12)
            setPadding(pad, pad, pad, pad)
            minimumHeight = context.dpPx(48)
            isClickable = enabled
            isFocusable = enabled
            isEnabled = enabled
            if (!enabled) alpha = 0.5f
            // A disabled tile keeps no listener, so a click on it does nothing and leaves the sheet open.
            if (enabled) setOnClickListener { dialog.dismiss(); onPick() }
        }
        if (icon != null) tile.addView(context.carLinkIcon(icon, if (selected) palette.primary else palette.textPrimary),
            LinearLayout.LayoutParams(context.dpPx(20), context.dpPx(20)).apply { bottomMargin = context.dpPx(6) })
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(label(name, 15f, palette.textPrimary, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected) titleRow.addView(context.carLinkIcon(R.drawable.carlink_ic_check_circle_filled, palette.primary),
            LinearLayout.LayoutParams(context.dpPx(16), context.dpPx(16)).apply { marginStart = context.dpPx(6) })
        tile.addView(titleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (!detail.isNullOrEmpty()) tile.addView(label(detail, 12f, palette.textSecondary, bold = false).apply {
            setPadding(0, context.dpPx(3), 0, 0)
        })
        val g = grid ?: PresetGrid(context).also {
            grid = it
            column.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        structured = true
        tiles.add(tile)
        g.addView(tile)
    }

    /** Modern CarLink's preset grid: four tiles across on a wide car screen, fewer on a phone. */
    private class PresetGrid(context: Context) : ViewGroup(context) {
        private val gap = context.dpPx(8)
        private var columns = 1
        private var tileHeight = 0

        private fun columnsFor(width: Int): Int {
            val dm = resources.displayMetrics
            val screenDp = dm.widthPixels / dm.density
            val landscape = dm.widthPixels > dm.heightPixels
            val minTile = context.dpPx(if (landscape && screenDp >= 580f) 132 else if (screenDp >= 310f) 145 else 150)
            val n = size()
            val fit = maxOf(1, (width + gap) / (minTile + gap))
            return minOf(minOf(fit, n), 4).let { if (n == 4 && it == 3) 2 else it }
        }

        private fun size() = (0 until childCount).count { getChildAt(it).visibility != View.GONE }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val width = MeasureSpec.getSize(widthSpec)
            columns = columnsFor(width)
            val tileWidth = maxOf(0, (width - gap * (columns - 1)) / columns)
            tileHeight = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.measure(MeasureSpec.makeMeasureSpec(tileWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                tileHeight = maxOf(tileHeight, child.measuredHeight)
            }
            // Every tile as tall as the tallest, as modern's rows of equal height.
            for (i in 0 until childCount) getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(tileWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tileHeight, MeasureSpec.EXACTLY))
            val rows = (size() + columns - 1) / columns
            setMeasuredDimension(width, if (rows == 0) 0 else rows * tileHeight + (rows - 1) * gap)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val tileWidth = (width - gap * (columns - 1)) / columns
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            var index = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == View.GONE) continue
                val col = index % columns
                val row = index / columns
                val start = col * (tileWidth + gap)
                val left = if (rtl) width - start - tileWidth else start
                val top = row * (tileHeight + gap)
                child.layout(left, top, left + tileWidth, top + tileHeight)
                index++
            }
        }
    }

    /** A choice this screen cannot use; [reason] says why. */
    fun disabledChoice(name: String, reason: String, icon: Int?, selected: Boolean) = apply {
        choice(name, reason, icon, selected) {}
        lastChoice?.apply {
            setOnClickListener(null)
            isEnabled = false
            isClickable = false
            isFocusable = false
            alpha = 0.5f
        }
    }

    /** The QR code's side in pixels; its bitmap is made at this size so its modules stay sharp. */
    fun qrSize(): Int = qrPixels(context)

    /**
     * A QR code beside its explanation on a landscape screen, above it on a portrait one.
     * Long text and the log scroll inside their own areas.
     */
    fun qrContent(bitmap: Bitmap, description: String, details: List<String>,
                  logTitle: String? = null, log: String? = null) = apply {
        structured = true
        explicitWidth = true
        centered = true
        val dm = context.resources.displayMetrics
        val landscape = isWide(context)
        val wideLog = landscape && log != null && dm.widthPixels / dm.density >= 950f
        maxWidthDp = if (landscape) (if (wideLog) 1000 else if (log != null) 760 else 600) else 420

        val size = bitmap.width
        val image = ImageView(context).apply {
            setImageBitmap(bitmap)
            contentDescription = description
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.WHITE)
        }
        val info = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        bodyView?.let {
            column.removeView(it)
            it.setPadding(0, 0, 0, context.dpPx(6))
            info.addView(it, LinearLayout.LayoutParams(-1, -2))
            bodyView = null
        }
        details.filter { it.isNotEmpty() }.forEachIndexed { index, value ->
            info.addView(label(value, if (index == 0 && log != null) 13f else 12f,
                if (index == 0 && log != null) palette.textPrimary else palette.textSecondary, bold = false),
                LinearLayout.LayoutParams(-1, -2).apply { if (index < details.size - 1) bottomMargin = context.dpPx(4) })
        }

        val logView = log?.let {
            label(it.ifEmpty { context.getString(R.string.carlink_fulllog_page_loading) }, 11f, palette.textSecondary, bold = false).apply {
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START
                val pad = context.dpPx(8)
                setPadding(pad, pad, pad, pad)
            }
        }

        if (landscape) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(image, LinearLayout.LayoutParams(size, size).apply { marginEnd = context.dpPx(16) })
            val right: View
            if (logView != null && wideLog) {
                // A wide car screen shows the code, all of the explanation and the log side by side.
                info.setPadding(0, 0, 0, 0)
                right = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(innerScroll(context, info).apply { reserveScrollBarSpace() },
                        LinearLayout.LayoutParams(0, -1, 1.1f).apply { marginEnd = context.dpPx(16) })
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        if (logTitle != null) addView(label(logTitle, 13f, palette.textPrimary, bold = true),
                            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dpPx(6) })
                        addView(innerScroll(context, logView).apply {
                            background = glassCardDrawable(context, palette, radiusDp = 10f, fill = palette.glassInner)
                        }, LinearLayout.LayoutParams(-1, 0, 1f))
                    }, LinearLayout.LayoutParams(0, -1, 1f))
                }
                row.addView(right, LinearLayout.LayoutParams(0, size, 1f))
            } else if (logView != null) {
                val contentHeight = maxOf(size, minOf((dm.heightPixels * 0.62f).toInt(),
                    dm.heightPixels - context.dpPx(140)))
                right = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    val details = BoundedScroll(context, (contentHeight * 0.65f).toInt()).apply { addView(info); reserveScrollBarSpace() }
                    addView(details, LinearLayout.LayoutParams(-1, -2))
                    if (logTitle != null) addView(label(logTitle, 13f, palette.textPrimary, bold = true),
                        LinearLayout.LayoutParams(-1, -2).apply {
                            topMargin = context.dpPx(6)
                            bottomMargin = context.dpPx(4)
                        })
                    addView(innerScroll(context, logView).apply {
                        background = glassCardDrawable(context, palette, radiusDp = 10f, fill = palette.glassInner)
                    }, LinearLayout.LayoutParams(-1, 0, 1f))
                }
                row.addView(right, LinearLayout.LayoutParams(0, contentHeight, 1f))
            } else {
                right = BoundedScroll(context, size).apply { addView(info) }
                row.addView(right, LinearLayout.LayoutParams(0, -2, 1f))
            }
            column.addView(row, LinearLayout.LayoutParams(-1, -2))
        } else {
            column.addView(image, LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = context.dpPx(10)
            })
            column.addView(info, LinearLayout.LayoutParams(-1, -2))
            if (logView != null) {
                if (logTitle != null) column.addView(label(logTitle, 13f, palette.textPrimary, bold = true),
                    LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = context.dpPx(10)
                        bottomMargin = context.dpPx(4)
                    })
                column.addView(innerScroll(context, logView).apply {
                    background = glassCardDrawable(context, palette, radiusDp = 10f, fill = palette.glassInner)
                }, LinearLayout.LayoutParams(-1, (dm.heightPixels * 0.24f).toInt()))
            }
        }
        // Log lines stay left to right when the sheet applies the language.
        logView?.tag = LTR_TAG
        logText = logView
    }

    fun updateLog(value: String) {
        logText?.text = value.ifEmpty { context.getString(R.string.carlink_diag_log_empty_title) }
    }

    fun field(hint: String, value: String): EditText = EditText(context).apply {
        this.hint = hint
        setSingleLine()
        setText(value)
        setTextColor(palette.textPrimary)
        setHintTextColor(palette.textTertiary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        // Names, passwords and addresses are Latin text in every language.
        textDirection = View.TEXT_DIRECTION_ANY_RTL
        background = glassCardDrawable(context, palette, radiusDp = 14f, fill = palette.glassInner)
        val pad = context.dpPx(10)
        setPadding(context.dpPx(12), pad, context.dpPx(12), pad)
        structured = true
        column.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = context.dpPx(10) })
    }

    fun showError(text: String) {
        val view = error ?: label("", 13f, palette.error, bold = false).also {
            error = it
            column.addView(it, column.indexOfChild(buttons).coerceAtLeast(0))
        }
        view.text = text
    }

    /** The first button is the main one. [onClick] returns false to keep the sheet open. */
    fun button(text: String, onClick: () -> Boolean = { true }) = apply {
        val line = buttons ?: ButtonRow(context, context.dpPx(8), Gravity.START).apply {
            setPadding(0, context.dpPx(6), 0, 0)
            buttons = this
            column.addView(this)
        }
        val main = line.childCount == 0
        line.addView(TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (main) palette.onPrimary else palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = if (main) ionPillDrawable(context, palette) else glassCardDrawable(context, palette, radiusDp = 999f, fill = palette.glassInner)
            val h = context.dpPx(16)
            val v = context.dpPx(7)
            setPadding(h, v, h, v)
            minHeight = context.dpPx(36)
            minimumHeight = context.dpPx(36)
            isClickable = true
            isFocusable = true
            setOnClickListener { if (onClick()) dialog.dismiss() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun arrangeChoices() {
        var i = 0
        while (i < column.childCount) {
            if (column.getChildAt(i) !in choiceRows) {
                i++
                continue
            }
            var end = i
            while (end < column.childCount && column.getChildAt(end) in choiceRows) end++
            if (end - i > 1) {
                val group = (i until end).map { column.getChildAt(it) }
                val arranged = PresetGrid(context)
                group.forEach {
                    column.removeView(it)
                    arranged.addView(it)
                }
                column.addView(arranged, i, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dpPx(6) })
            }
            i++
        }
    }

    private fun decideLayout() {
        if (!explicitWidth && !structured && buttons != null) {
            // Confirmations and messages are centered, as modern CarLink's alert dialogs.
            centered = true
            maxWidthDp = if (bodyLength > 500) 500 else 340
        } else if (!explicitWidth && structured && choiceRows.isEmpty() && tiles.isEmpty()) {
            // Input forms.
            val onlyFields = (0 until column.childCount).map { column.getChildAt(it) }
            if (onlyFields.any { it is EditText }) {
                centered = true
                maxWidthDp = 420
            }
        }
    }

    /** Builds the sheet's scrollable panel; used by [show] and layout tests. */
    internal fun buildPanel(): View {
        arrangeChoices()
        decideLayout()
        if (centered) {
            column.getChildAt(0)?.visibility = View.GONE
            val pad = column.paddingLeft
            column.setPadding(pad, context.dpPx(14), pad, column.paddingBottom)
        }
        if (buttons != null && centered) (buttons as ButtonRow).layoutParams =
            LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
        val radius = context.dpF(if (centered) 18f else 21f)
        val bottom = if (centered) radius else 0f
        return object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cap = (context.resources.displayMetrics.heightPixels * 0.92f).toInt()
                val mode = MeasureSpec.getMode(heightMeasureSpec)
                val size = MeasureSpec.getSize(heightMeasureSpec)
                val spec = if (mode == MeasureSpec.EXACTLY) heightMeasureSpec
                    else MeasureSpec.makeMeasureSpec(if (mode == MeasureSpec.UNSPECIFIED) cap else minOf(cap, size), MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, spec)
            }
        }.apply {
            background = GradientDrawable().apply {
                setColor(palette.surface or (0xFF shl 24))
                cornerRadii = floatArrayOf(radius, radius, radius, radius, bottom, bottom, bottom, bottom)
            }
            addView(column)
            followLanguageDirection()
            column.restoreLogDirection()
            keepClearOfSystemBars()
        }
    }

    internal fun panelWidth(): Int {
        val dm = context.resources.displayMetrics
        val margin = if (centered) context.dpPx(16) else 0
        return minOf(maxOf(1, dm.widthPixels - margin), context.dpPx(maxWidthDp))
    }

    internal fun panelGravity(): Int =
        if (centered) Gravity.CENTER else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL

    fun show() {
        if ((context as? Activity)?.isFinishing == true) return
        val panel = buildPanel()
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(panel)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(if (palette.dark) 0.55f else 0.32f)
            setGravity(panelGravity())
            setLayout(panelWidth(), WindowManager.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
    }

    /** A view of its own after what was added so far. */
    fun content(view: View) = apply {
        structured = true
        column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** A paragraph after what was added so far. */
    fun note(value: String, centered: Boolean = false) = apply {
        column.addView(label(value, 12f, palette.textSecondary, bold = centered).apply {
            if (centered) { gravity = Gravity.CENTER; setTextIsSelectable(true) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dpPx(6) })
    }

    fun onClosed(action: () -> Unit) = apply { dialog.setOnDismissListener { action() } }

    fun close() { if (dialog.isShowing) runCatching { dialog.dismiss() } }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        gravity = Gravity.START
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun rounded(color: Int, radiusDp: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = context.dpF(radiusDp)
    }

    private class BoundedScroll(context: Context, private val maxHeight: Int) : ScrollView(context) {
        init {
            setOnTouchListener { v, event ->
                val action = event.actionMasked
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (maxHeight > 0 && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
                val size = MeasureSpec.getSize(heightMeasureSpec)
                val cap = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxHeight else minOf(size, maxHeight)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
            } else super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    companion object {
        private const val LTR_TAG = "carlink_ltr_log"

        private fun ScrollView.reserveScrollBarSpace() {
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            val gap = context.dpPx(6)
            setPadding(gap, 0, gap, 0)
        }

        private fun innerScroll(context: Context, child: View): ScrollView =
            BoundedScroll(context, 0).apply { addView(child) }

        private fun View.restoreLogDirection() {
            if (tag == LTR_TAG && this is TextView) {
                textDirection = View.TEXT_DIRECTION_LTR
                return
            }
            if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).restoreLogDirection()
        }

        internal fun isWide(context: Context): Boolean {
            val dm = context.resources.displayMetrics
            return dm.widthPixels > dm.heightPixels && dm.widthPixels / dm.density >= 480f
        }

        /** About half of a landscape screen's height; the rest holds the title and buttons. */
        internal fun qrPixels(context: Context): Int {
            val dm = context.resources.displayMetrics
            val size = if (isWide(context)) {
                minOf((dm.heightPixels * 0.50f).toInt(),
                    dm.heightPixels - context.dpPx(if (dm.heightPixels / dm.density < 400f) 100 else 130),
                    (dm.widthPixels * 0.40f).toInt())
            } else {
                minOf(dm.widthPixels - context.dpPx(56), context.dpPx(380), (dm.heightPixels * 0.36f).toInt())
            }
            return maxOf(1, size)
        }

        fun message(context: Context, title: Int, body: Int) =
            CarLinkSheet(context, context.getString(title), context.getString(body))
                .button(context.getString(R.string.carlink_home_cable_ok)).show()
    }
}

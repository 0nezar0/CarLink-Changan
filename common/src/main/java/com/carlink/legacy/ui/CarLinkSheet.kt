package com.carlink.legacy.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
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
        val pad = context.dpPx(24)
        setPadding(pad, context.dpPx(12), pad, context.dpPx(20))
    }
    private var buttons: LinearLayout? = null
    private var error: TextView? = null
    /** The sheet's greatest width in dp. [narrow] lowers it for a page that needs no room. */
    private var maxWidthDp = 760

    /** A narrower sheet, for a page whose content is tall rather than wide (the full-log QR). */
    fun narrow() = apply { maxWidthDp = 480 }
    private var grid: ViewGroup? = null
    private val tiles = ArrayList<View>()

    init {
        column.addView(View(context).apply { background = rounded(palette.hairline, 999f) },
            LinearLayout.LayoutParams(context.dpPx(40), context.dpPx(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = context.dpPx(12)
            })
        column.addView(label(title, 20f, palette.textPrimary, bold = true))
        if (!body.isNullOrEmpty()) column.addView(label(body, 14f, palette.textSecondary, bold = false).apply {
            setPadding(0, context.dpPx(4), 0, 0)
        })
        column.addView(View(context), LinearLayout.LayoutParams(1, context.dpPx(12)))
    }

    /** One tappable row. [selected] null is a plain action; true or false shows the choice's mark. */
    fun choice(name: String, detail: String? = null, icon: Int? = null, selected: Boolean? = null, onPick: () -> Unit) = apply {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCardDrawable(context, palette, radiusDp = 16f,
                fill = if (selected == true) palette.primaryContainer else palette.glassInner)
            val h = context.dpPx(16)
            val v = context.dpPx(12)
            setPadding(h, v, h, v)
            minimumHeight = context.dpPx(56)
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss(); onPick() }
        }
        if (icon != null) row.addView(context.carLinkIcon(icon, if (selected == true) palette.primary else palette.textPrimary),
            LinearLayout.LayoutParams(context.dpPx(22), context.dpPx(22)).apply { marginEnd = context.dpPx(14) })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(name, 16f, palette.textPrimary, bold = true))
        if (!detail.isNullOrEmpty()) texts.addView(label(detail, 13f, palette.textSecondary, bold = false))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected != null) row.addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) setColor(palette.primary) else setColor(Color.TRANSPARENT)
                setStroke(context.dpPx(2), if (selected) palette.primary else palette.textTertiary)
            }
        }, LinearLayout.LayoutParams(context.dpPx(16), context.dpPx(16)).apply { marginStart = context.dpPx(12) })
        column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = context.dpPx(8) })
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
            val pad = context.dpPx(16)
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
            LinearLayout.LayoutParams(context.dpPx(24), context.dpPx(24)).apply { bottomMargin = context.dpPx(12) })
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(label(name, 16f, palette.textPrimary, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected) titleRow.addView(context.carLinkIcon(R.drawable.carlink_ic_check_circle_filled, palette.primary),
            LinearLayout.LayoutParams(context.dpPx(24), context.dpPx(24)).apply { marginStart = context.dpPx(6) })
        tile.addView(titleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (!detail.isNullOrEmpty()) tile.addView(label(detail, 13f, palette.textSecondary, bold = false).apply {
            setPadding(0, context.dpPx(4), 0, 0)
        })
        val g = grid ?: PresetGrid(context).also {
            grid = it
            column.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        tiles.add(tile)
        g.addView(tile)
    }

    /** Modern CarLink's preset grid: tiles at least 250dp wide on a car screen, 150dp on a phone, at most four across. */
    private class PresetGrid(context: Context) : ViewGroup(context) {
        private val gap = context.dpPx(12)
        private var columns = 1
        private var tileHeight = 0

        private fun columnsFor(width: Int): Int {
            val dm = resources.displayMetrics
            val screenDp = dm.widthPixels / dm.density
            val minTile = context.dpPx(if (screenDp >= 580f) 250 else 150)
            val n = size()
            val fit = maxOf(1, (width + gap) / (minTile + gap))
            return minOf(minOf(fit, n), 4).let { if (n == 4 && it == 3) 2 else it }
        }

        private fun size() = (0 until childCount).count { getChildAt(it).visibility != View.GONE }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val width = MeasureSpec.getSize(widthSpec)
            columns = columnsFor(width)
            val tileWidth = (width - gap * (columns - 1)) / columns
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
        column.getChildAt(column.childCount - 1).apply {
            setOnClickListener(null)
            isEnabled = false
            isClickable = false
            isFocusable = false
            alpha = 0.5f
        }
    }

    fun picture(bitmap: android.graphics.Bitmap, description: String) = apply {
        column.addView(android.widget.ImageView(context).apply {
            setImageBitmap(bitmap)
            contentDescription = description
        }, LinearLayout.LayoutParams(bitmap.width, bitmap.height).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = context.dpPx(10)
        })
    }

    fun field(hint: String, value: String): EditText = EditText(context).apply {
        this.hint = hint
        setSingleLine()
        setText(value)
        setTextColor(palette.textPrimary)
        setHintTextColor(palette.textTertiary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        // Names, passwords and addresses are Latin text in every language.
        textDirection = View.TEXT_DIRECTION_ANY_RTL
        background = glassCardDrawable(context, palette, radiusDp = 14f, fill = palette.glassInner)
        val pad = context.dpPx(14)
        setPadding(pad, pad, pad, pad)
        column.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = context.dpPx(10) })
    }

    fun showError(text: String) {
        val view = error ?: label("", 14f, palette.error, bold = false).also {
            error = it
            column.addView(it, column.indexOfChild(buttons).coerceAtLeast(0))
        }
        view.text = text
    }

    /** The first button is the main one. [onClick] returns false to keep the sheet open. */
    fun button(text: String, onClick: () -> Boolean = { true }) = apply {
        val line = buttons ?: ButtonRow(context, context.dpPx(10), Gravity.START).apply {
            setPadding(0, context.dpPx(8), 0, 0)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = if (main) ionPillDrawable(context, palette) else glassCardDrawable(context, palette, radiusDp = 999f, fill = palette.glassInner)
            val h = context.dpPx(22)
            val v = context.dpPx(12)
            setPadding(h, v, h, v)
            minHeight = context.dpPx(48)
            isClickable = true
            isFocusable = true
            setOnClickListener { if (onClick()) dialog.dismiss() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Builds the sheet's scrollable panel; used by [show] and layout tests. */
    internal fun buildPanel(): View {
        val radius = context.dpF(28f)
        return ScrollView(context).apply {
            background = GradientDrawable().apply {
                setColor(palette.surface or (0xFF shl 24))
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            addView(column)
            followLanguageDirection()
            keepClearOfSystemBars()
        }
    }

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
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            setLayout(minOf(context.resources.displayMetrics.widthPixels, context.dpPx(maxWidthDp)), WindowManager.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
    }

    /** A view of its own after what was added so far. */
    fun content(view: View) = apply {
        column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** A paragraph after what was added so far. */
    fun note(value: String, centered: Boolean = false) = apply {
        column.addView(label(value, 13f, palette.textSecondary, bold = centered).apply {
            if (centered) { gravity = Gravity.CENTER; setTextIsSelectable(true) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dpPx(10) })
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

    companion object {
        fun message(context: Context, title: Int, body: Int) =
            CarLinkSheet(context, context.getString(title), context.getString(body))
                .button(context.getString(R.string.carlink_home_cable_ok)).show()
    }
}

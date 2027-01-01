package com.carlink.legacy.update

import android.app.Activity
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.carlink.legacy.ui.CarLinkPalette
import com.carlink.legacy.ui.dpPx
import com.shilapi.xcertplay.host.R

internal class CarLinkUpdateAction(val label: Int, val run: () -> Unit)

/** The main edition's update screens, drawn with Lite's own palette on Android 4.4 and newer. */
internal class CarLinkUpdateDialog(
    private val activity: Activity,
    title: String,
    subtitle: String,
    detail: String? = null,
    error: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    private val p = CarLinkPalette.of(activity)
    val dialog = Dialog(activity)
    private val root = LinearLayout(activity)
    private var bar: ProgressBar? = null
    private var amount: TextView? = null

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = activity.resources.configuration.layoutDirection
        root.setPadding(dp(24), dp(22), dp(24), dp(20))
        root.background = shape(p.surface, 20)

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val accent = if (error) p.error else p.primary
        val icon = object : View(activity) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                strokeWidth = dp(3).toFloat()
                strokeCap = Paint.Cap.ROUND
                style = Paint.Style.STROKE
            }
            override fun onDraw(canvas: Canvas) {
                val x = width / 2f
                val y = height / 2f
                val u = width / 48f
                if (error) {
                    canvas.drawLine(x, y - 10 * u, x, y + 2 * u, paint)
                    canvas.drawPoint(x, y + 9 * u, paint)
                } else {
                    canvas.drawLine(x, y - 11 * u, x, y + 7 * u, paint)
                    canvas.drawLine(x - 7 * u, y, x, y + 7 * u, paint)
                    canvas.drawLine(x + 7 * u, y, x, y + 7 * u, paint)
                    canvas.drawLine(x - 10 * u, y + 12 * u, x + 10 * u, y + 12 * u, paint)
                }
            }
        }
        icon.background = shape(p.primaryContainer, 24)
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        row.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(16) })
        val copy = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(text(title, 20f, p.textPrimary, true))
        val second = text(subtitle, 15f, accent, false)
        second.setPadding(0, dp(3), 0, 0)
        if (subtitle.isNotEmpty()) copy.addView(second)
        amount = second
        if (detail != null) {
            copy.addView(text(detail, 13f, p.textSecondary, false).apply { setPadding(0, dp(3), 0, 0) })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row)
        // Download progress starts without an amount; the first update fills it in.
        if (subtitle.isEmpty()) second.visibility = View.GONE

        val scroll = object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val max = (activity.resources.displayMetrics.heightPixels * 0.88f).toInt()
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST))
            }
        }
        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setCancelable(onBack != null)
        if (onBack != null) dialog.setOnCancelListener { onBack() }
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }

    fun s(id: Int, vararg args: Any): String =
        if (args.isEmpty()) activity.getString(id) else activity.getString(id, *args)

    private fun dp(value: Int) = activity.dpPx(value)

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        textDirection = View.TEXT_DIRECTION_LOCALE
    }

    @Suppress("DEPRECATION")
    fun progress(initial: Boolean): CarLinkUpdateDialog {
        val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        if (initial) {
            progress.isIndeterminate = false
            val fill = android.graphics.drawable.ClipDrawable(shape(p.primary, 6), Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL)
            val layers = android.graphics.drawable.LayerDrawable(arrayOf(shape(p.surfaceHigh, 6), fill))
            layers.setId(0, android.R.id.background)
            layers.setId(1, android.R.id.progress)
            progress.progressDrawable = layers
        } else {
            progress.isIndeterminate = true
            progress.indeterminateDrawable = progress.indeterminateDrawable?.mutate()?.apply {
                setColorFilter(p.primary, PorterDuff.Mode.SRC_IN)
            }
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(20) })
        bar = progress
        if (initial && amount?.parent == null) {
            (root.getChildAt(0) as LinearLayout).let { (it.getChildAt(1) as LinearLayout).addView(amount) }
        }
        return this
    }

    fun update(percent: Int, downloaded: Long, total: Long) {
        val done = size(downloaded)
        val value = if (total > 0) s(R.string.carlink_update_progress, done, size(total))
            else s(R.string.carlink_update_progress_unknown, done)
        amount?.text = value
        amount?.visibility = View.VISIBLE
        bar?.progress = percent.coerceIn(0, 100)
    }

    private fun size(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(activity, bytes)

    fun body(value: String): CarLinkUpdateDialog {
        root.addView(text(value, 14f, p.textSecondary, false),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        return this
    }

    fun notes(markdown: String): CarLinkUpdateDialog {
        root.addView(text(s(R.string.carlink_update_whats_new), 14f, p.textPrimary, true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        val plain = LegacyUpdateRules.plainNotes(markdown).ifBlank { s(R.string.carlink_update_no_notes) }
        val max = (activity.resources.displayMetrics.heightPixels * 0.24f).toInt().coerceAtLeast(dp(64))
        val scroll = object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST))
            }
        }
        scroll.background = shape(p.glassFill, 14)
        scroll.addView(text(plain, 14f, p.textPrimary, false).apply {
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setPadding(dp(14), dp(10), dp(14), dp(10))
        })
        root.addView(scroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return this
    }

    fun manual(path: String, hint: Boolean = true): CarLinkUpdateDialog {
        if (hint) body(s(R.string.carlink_update_manual_hint))
        // Left-to-right mark keeps a file path in order inside Arabic text.
        body(s(R.string.carlink_update_manual_path, "\u200E" + path))
        return this
    }

    fun show(primary: CarLinkUpdateAction?, vararg secondary: CarLinkUpdateAction): CarLinkUpdateDialog {
        val dm = activity.resources.displayMetrics
        val wide = dm.widthPixels / dm.density >= 480f
        val actions = LinearLayout(activity).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        fun add(action: CarLinkUpdateAction, main: Boolean) {
            val b = Button(activity).apply {
                text = s(action.label)
                isAllCaps = false
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (main) p.onPrimary else p.textPrimary)
                background = shape(if (main) p.primary else p.surfaceHigh, 14)
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(42)
                minimumHeight = dp(42)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener { action.run() }
            }
            val lp = if (wide) LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (actions.childCount > 0) marginStart = dp(8)
            } else LinearLayout.LayoutParams(-1, -2).apply {
                if (actions.childCount > 0) topMargin = dp(8)
            }
            actions.addView(b, lp)
        }
        // Wide screens read as secondary actions, then the main one; narrow screens put the main one first.
        if (wide) {
            secondary.asReversed().forEach { add(it, false) }
            if (primary != null) add(primary, true)
        } else {
            if (primary != null) add(primary, true)
            secondary.forEach { add(it, false) }
        }
        root.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        dialog.show()
        dialog.window?.setDimAmount(0.55f)
        dialog.window?.setLayout(
            (dm.widthPixels * 0.92f).toInt().coerceAtMost(dp(560)),
            ViewGroup.LayoutParams.WRAP_CONTENT)
        return this
    }

    fun dismiss() {
        runCatching { dialog.dismiss() }
    }
}

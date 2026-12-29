package com.carlink.legacy.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps a screen's content clear of the status bar, the navigation buttons, a camera cutout and the
 * keyboard. Android 15 and later draw every app under them; the background still fills the screen.
 * Older versions already leave that room, and hand down nothing to add.
 */
internal fun View.keepClearOfSystemBars() {
    val (left, top, right, bottom) = listOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
        view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
        WindowInsetsCompat.CONSUMED
    }
    ViewCompat.requestApplyInsets(this)
}

/** Buttons side by side while they fit, one under the other when the screen or the font leaves no room. */
internal class ButtonRow(context: Context, private val gapPx: Int, private val stackedGravity: Int) : LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val shown = (0 until childCount).map(::getChildAt).filter { it.visibility != View.GONE }
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val needed = shown.sumOf { it.measure(any, any); it.measuredWidth } + gapPx * (shown.size - 1).coerceAtLeast(0)
        val stacked = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED &&
            needed > MeasureSpec.getSize(widthMeasureSpec)
        orientation = if (stacked) VERTICAL else HORIZONTAL
        gravity = if (stacked) stackedGravity else Gravity.CENTER_VERTICAL
        shown.forEachIndexed { i, view ->
            (view.layoutParams as LayoutParams).apply {
                marginStart = if (i > 0 && !stacked) gapPx else 0
                topMargin = if (i > 0 && stacked) gapPx else 0
                resolveLayoutDirection(this@ButtonRow.layoutDirection)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/**
 * A value in Latin letters or digits keeps its own order inside Arabic: "1.0.0-legacy" and "30 FPS" came
 * out turned around. An embedding, not an isolate: Android 4.4 does not know isolates.
 */
internal fun ltrValue(text: String): String =
    if (text.any(Char::isLetterOrDigit) && text.none {
            Character.getDirectionality(it) == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                Character.getDirectionality(it) == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
        }) "\u202A$text\u202C" else text

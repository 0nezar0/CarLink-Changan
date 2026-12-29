package com.carlink.legacy.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** The on/off mark at the end of a setting's row. The row itself is what is tapped. */
internal fun switchPill(context: Context, palette: CarLinkPalette, checked: Boolean): FrameLayout {
    val w = context.dpPx(46)
    val h = context.dpPx(26)
    val thumb = context.dpPx(20)
    val pad = context.dpPx(3)
    return FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(w, h).apply { marginStart = context.dpPx(12) }
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dpF(999f)
            setColor(if (checked) palette.primary else palette.surfaceHigh)
        }
        addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (checked) palette.onPrimary else palette.textSecondary)
            }
        }, FrameLayout.LayoutParams(thumb, thumb, Gravity.CENTER_VERTICAL or if (checked) Gravity.END else Gravity.START).apply {
            marginStart = pad
            marginEnd = pad
        })
    }
}

package com.carlink.legacy.ui

import android.content.Context
import android.graphics.PorterDuff
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources

/** One of modern CarLink's vector icons in [color]; AppCompat draws vectors on Android 4.4. */
internal fun Context.carLinkIcon(icon: Int, color: Int): ImageView = ImageView(this).apply {
    setImageDrawable(carLinkIconDrawable(icon, color))
    scaleType = ImageView.ScaleType.FIT_CENTER
}

internal fun Context.carLinkIconDrawable(icon: Int, color: Int) =
    AppCompatResources.getDrawable(this, icon)?.mutate()?.apply { setColorFilter(color, PorterDuff.Mode.SRC_IN) }

/**
 * Text that starts with a Latin name (CarPlay, Wi-Fi) still reads right to left in Arabic. Set on each
 * text because Android 4.4 does not hand a parent's setting down reliably. Fields keep their own.
 */
internal fun View.followLanguageDirection() {
    if (this is EditText) return
    if (this is TextView) textDirection = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL)
        View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).followLanguageDirection()
}

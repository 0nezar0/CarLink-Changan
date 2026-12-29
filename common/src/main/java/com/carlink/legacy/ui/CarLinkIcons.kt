package com.carlink.legacy.ui

import android.content.Context
import android.graphics.PorterDuff
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources

/** One of modern CarLink's vector icons in [color]; AppCompat draws vectors on Android 4.4. */
internal fun Context.carLinkIcon(icon: Int, color: Int): ImageView = ImageView(this).apply {
    setImageDrawable(carLinkIconDrawable(icon, color))
    scaleType = ImageView.ScaleType.FIT_CENTER
}

internal fun Context.carLinkIconDrawable(icon: Int, color: Int) =
    AppCompatResources.getDrawable(this, icon)?.mutate()?.apply { setColorFilter(color, PorterDuff.Mode.SRC_IN) }

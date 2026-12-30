package com.carlink.legacy.ui

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import kotlin.math.roundToInt

/** "CarLink size" in Settings: CarLink's own screens drawn smaller or larger. The projection is not touched. */
internal object CarLinkScale {
    /** Below this the screens have no room for their buttons, so a small screen grows less than asked. */
    private const val SHORTEST_SIDE_DP = 320f

    fun factor(percent: Int, shortestSideDp: Float): Float {
        val asked = percent / 100f
        return if (asked <= 1f) asked else minOf(asked, maxOf(1f, shortestSideDp / SHORTEST_SIDE_DP))
    }

    private fun configuration(c: Context): Configuration? {
        val dm = c.resources.displayMetrics
        val factor = factor(LegacySettingsPrefs.interfaceScale(c), minOf(dm.widthPixels, dm.heightPixels) / dm.density)
        if (factor == 1f) return null
        return Configuration().apply { densityDpi = (dm.densityDpi * factor).roundToInt() }
    }

    /** The floating panel: the same share of a phone or a small car screen as of a large one, never above full size. */
    fun compactFactor(shortestSideDp: Float): Float = (shortestSideDp / 640f).coerceIn(0.75f, 1f)

    fun compact(activity: Context): Context {
        val dm = activity.resources.displayMetrics
        val factor = compactFactor(minOf(dm.widthPixels, dm.heightPixels) / dm.density)
        if (factor == 1f) return activity
        return ContextThemeWrapper(activity, 0).apply {
            applyOverrideConfiguration(Configuration().apply { densityDpi = (dm.densityDpi * factor).roundToInt() })
        }
    }

    /** For an activity's base context. */
    fun wrap(base: Context): Context = configuration(base)?.let(base::createConfigurationContext) ?: base

    /** For CarLink's screens inside an engine's activity, whose own density must stay. */
    fun themed(activity: Context): Context = configuration(activity)?.let { override ->
        ContextThemeWrapper(activity, 0).apply { applyOverrideConfiguration(override) }
    } ?: activity
}

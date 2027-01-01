package com.carlink.legacy.ui

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import java.util.WeakHashMap
import kotlin.math.roundToInt

/** "CarLink size" in Settings: CarLink's own screens drawn smaller or larger. The projection is not touched. */
internal object CarLinkScale {
    /** Below this the screens have no room for their buttons, so a small screen grows less than asked. */
    private const val SHORTEST_SIDE_DP = 320f

    /**
     * The shortest side these screens are drawn on. Modern CarLink fits every car screen to one canvas, so its
     * text is the same share of a large screen as of a small one: a setting's name (28 of 810 there, 15 here)
     * is that share at 434 dp. A 1920x720 head unit that calls itself 160 dpi showed it at 60 % of that.
     */
    private const val CANVAS_SHORT_SIDE_DP = 434f
    private const val LARGEST_FIT = 1.7f

    /** How much a large screen draws CarLink larger by itself. Phones and small screens stay as they are. */
    fun fit(shortestSideDp: Float): Float = (shortestSideDp / CANVAS_SHORT_SIDE_DP).coerceIn(1f, LARGEST_FIT)

    /** The driver's [percent] on top of [fit]. */
    fun factor(percent: Int, shortestSideDp: Float): Float {
        val fit = fit(shortestSideDp)
        val asked = percent / 100f
        return if (asked <= 1f) fit * asked else minOf(fit * asked, maxOf(fit, shortestSideDp / SHORTEST_SIDE_DP))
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

    /** The density before [wrap] or [themed] scaled it, for each context they returned. */
    private val unscaledDensity = WeakHashMap<Context, Float>()

    /**
     * The screen height in dp at the screen's own density. Scaling makes every large car screen
     * about [CANVAS_SHORT_SIDE_DP] dp tall, so a "short screen" check must use this, not the scaled dp.
     */
    fun unscaledHeightDp(c: Context): Float {
        val dm = c.resources.displayMetrics
        val density = synchronized(unscaledDensity) { unscaledDensity[c] } ?: dm.density
        return dm.heightPixels / density
    }

    /** For previews that scale a context's density in place, so they keep its size and language. */
    fun noteUnscaledDensity(c: Context, original: Float) {
        synchronized(unscaledDensity) { unscaledDensity[c] = original }
    }

    private fun remember(scaled: Context, original: Float): Context {
        synchronized(unscaledDensity) { unscaledDensity[scaled] = original }
        return scaled
    }

    /** For an activity's base context. */
    fun wrap(base: Context): Context = configuration(base)?.let { remember(base.createConfigurationContext(it), base.resources.displayMetrics.density) } ?: base

    /** For CarLink's screens inside an engine's activity, whose own density must stay. */
    fun themed(activity: Context): Context = configuration(activity)?.let { override ->
        remember(ContextThemeWrapper(activity, 0).apply { applyOverrideConfiguration(override) }, activity.resources.displayMetrics.density)
    } ?: activity
}

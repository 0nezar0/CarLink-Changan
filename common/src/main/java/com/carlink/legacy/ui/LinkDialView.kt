package com.carlink.legacy.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 1:1 Android View/Canvas port of CarLink's LinkDial (app/.../ui/premium/LinkDial.kt).
 * Draws the 270-degree cluster-style gauge, 5-degree tick bezel, hairline orbit, lit progress
 * track with soft bloom, top-lit glass core disc, phone glyph, and mode label on API 19+.
 */
class LinkDialView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    data class Reading(
        val color: Int,
        val progress: Float = 0f,
        val segments: Int = 0,
        val active: Int = -1,
        val armed: Boolean = true,
        val dimmed: Boolean = false,
        val still: Boolean = false,
        val label: String = "CarPlay",
    )

    companion object {
        /** Modern CarLink's dial takes this long to reach the next step. */
        internal const val FILL_MILLIS = 700L

        /** How much of the dial is lit: the finished steps while connecting, the progress after that. */
        internal fun lit(r: Reading): Float = when {
            r.segments > 0 -> r.active.coerceAtLeast(0).toFloat() / r.segments
            else -> r.progress
        }

        private const val START = 135f
        private const val SWEEP = 270f
        private const val TICK_STEP = 5f
    }

    var palette: CarLinkPalette = CarLinkPalette.Dark
        set(value) {
            field = value
            cachedRadius = -1f
            invalidate()
        }

    var reading: Reading = Reading(color = CarLinkPalette.Dark.primary, armed = true, label = "CarPlay")
        set(value) {
            val before = field
            field = value
            fillFrom(before)
            updatePulseAnimator()
            invalidate()
        }

    /** The lit share as drawn; it moves to [lit] of the reading instead of jumping there. */
    internal var filled: Float = 0f
        private set
    private var fillAnimator: ValueAnimator? = null

    private fun fillFrom(before: Reading) {
        val target = lit(reading)
        if (target == lit(before) && before.segments == reading.segments) return
        // The step being charged goes on from where it is drawn.
        val from = if (before.segments > 0) (before.active.coerceAtLeast(0) + pulse) / before.segments else filled
        fillAnimator?.cancel()
        fillAnimator = null
        // Nothing to move on a dial not drawn yet, when the driver chose simple effects, or on the way back.
        if (width == 0 || !isAttachedToWindow || reading.still || target <= filled) {
            filled = target
            return
        }
        filled = minOf(from, target)
        fillAnimator = ValueAnimator.ofFloat(filled, target).apply {
            duration = FILL_MILLIS
            interpolator = DecelerateInterpolator()
            addUpdateListener { filled = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private var pulse: Float = 0.55f
    private var pulseAnimator: ValueAnimator? = null

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val coreFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    private val arcRect = RectF()
    private val phoneRect = RectF()
    private var cachedRadius = -1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val side = when {
            MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY &&
                MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY -> min(w, h)
            MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY -> w
            MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY -> h
            else -> context.dpPx(200)
        }
        setMeasuredDimension(side, side)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePulseAnimator()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        fillAnimator?.cancel()
        fillAnimator = null
        filled = lit(reading)
        super.onDetachedFromWindow()
    }

    private fun updatePulseAnimator() {
        val shouldAnimate = isAttachedToWindow && reading.segments > 0 && !reading.still
        if (shouldAnimate) {
            if (pulseAnimator == null) {
                pulseAnimator = ValueAnimator.ofFloat(0.06f, 1f).apply {
                    duration = 1600L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.RESTART
                    interpolator = AccelerateDecelerateInterpolator()
                    addUpdateListener {
                        pulse = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            pulseAnimator?.cancel()
            pulseAnimator = null
            pulse = when {
                reading.segments == 0 -> 1f
                reading.still -> 0f
                else -> 0.55f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = min(width, height).toFloat()
        if (side <= 0f) return
        val r = side / 2f
        val cx = width / 2f
        val cy = height / 2f
        val hair = context.dpF(1f)
        val dark = palette.dark
        val ink = palette.textPrimary
        val lit = withAlpha(reading.color, if (reading.dimmed) 0.5f else 1f)
        val litFraction = filled

        // 1. Tick bezel: fine tick every 5 deg, major every 45 deg
        val ticks = (SWEEP / TICK_STEP).toInt()
        for (i in 0..ticks) {
            val fraction = i / ticks.toFloat()
            val major = i % 9 == 0
            val angle = Math.toRadians((START + SWEEP * fraction).toDouble())
            val outer = r * 0.985f
            val inner = outer - r * if (major) 0.075f else 0.04f
            val on = fraction <= litFraction + 0.0001f && litFraction > 0f
            tickPaint.color = when {
                on -> withAlpha(lit, if (major) 1f else 0.8f)
                else -> withAlpha(ink, if (major) 0.34f else if (dark) 0.16f else 0.20f)
            }
            tickPaint.strokeWidth = if (major) hair * 2f else hair * 1.25f
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            canvas.drawLine(cx + dx * inner, cy + dy * inner, cx + dx * outer, cy + dy * outer, tickPaint)
        }

        // 2. Hairline orbit
        orbitPaint.color = withAlpha(ink, if (dark) 0.09f else 0.12f)
        orbitPaint.strokeWidth = hair
        canvas.drawCircle(cx, cy, r * 0.86f, orbitPaint)

        // 3. Progress track + lit arc with soft bloom
        val trackR = r * 0.775f
        val trackW = (r * 0.04f).coerceAtLeast(context.dpF(3f))
        arcRect.set(cx - trackR, cy - trackR, cx + trackR, cy + trackR)

        trackPaint.color = withAlpha(ink, if (dark) 0.08f else 0.10f)
        trackPaint.strokeWidth = trackW
        canvas.drawArc(arcRect, START, SWEEP, false, trackPaint)

        val capDeg = Math.toDegrees((trackW / 2f / trackR).toDouble()).toFloat()
        fun drawLitArc(start: Float, sweep: Float, alpha: Float, bloom: Boolean = true) {
            if (sweep <= 0.5f) return
            if (bloom && !reading.dimmed) {
                trackPaint.color = withAlpha(lit, alpha * if (dark) 0.22f else 0.14f)
                trackPaint.strokeWidth = trackW * if (dark) 3.2f else 2.4f
                canvas.drawArc(arcRect, start, sweep, false, trackPaint)
            }
            trackPaint.color = withAlpha(lit, alpha)
            trackPaint.strokeWidth = trackW
            canvas.drawArc(arcRect, start, sweep, false, trackPaint)
        }

        when {
            reading.segments > 0 -> {
                val gap = 5f + capDeg * 2f
                val each = (SWEEP - gap * (reading.segments - 1)) / reading.segments
                for (i in 0 until reading.segments) {
                    val start = START + i * (each + gap)
                    when {
                        i < reading.active -> drawLitArc(start, each * (filled * reading.segments - i).coerceIn(0f, 1f), 1f)
                        i == reading.active -> {
                            drawLitArc(start, each, 0.28f, bloom = false)
                            drawLitArc(start, each * pulse, 1f)
                        }
                    }
                }
            }
            reading.armed -> {
                trackPaint.color = withAlpha(lit, 0.55f)
                trackPaint.strokeWidth = trackW
                canvas.drawArc(arcRect, START, SWEEP, false, trackPaint)
            }
            else -> drawLitArc(START, SWEEP * filled, 1f)
        }

        // 4. Core disc: top-lit radial gradient + glass stroke + machined inner ring
        val coreR = r * 0.6f
        if (cachedRadius != coreR) {
            cachedRadius = coreR
            val coreLift = if (dark) palette.surfaceHighest else palette.surfaceLow
            val coreBase = if (dark) palette.surfaceLow else palette.surfaceHigh
            coreFillPaint.shader = RadialGradient(
                cx, cy - coreR * 0.55f, (coreR * 1.5f).coerceAtLeast(1f),
                intArrayOf(coreLift, coreBase),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            coreStrokePaint.shader = LinearGradient(
                cx, cy - coreR, cx, cy + coreR,
                intArrayOf(palette.glassStrokeTop, palette.glassStrokeBottom),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, coreR, coreFillPaint)
        coreTintPaint.color = withAlpha(lit, if (dark) 0.10f else 0.07f)
        canvas.drawCircle(cx, cy, coreR, coreTintPaint)

        coreStrokePaint.strokeWidth = hair
        canvas.drawCircle(cx, cy, coreR, coreStrokePaint)

        orbitPaint.color = withAlpha(ink, if (dark) 0.05f else 0.06f)
        orbitPaint.strokeWidth = hair
        canvas.drawCircle(cx, cy, coreR * 0.9f, orbitPaint)

        // 5. Core content: crisp phone glyph + mode label (scales cleanly with dial size)
        val phoneW = coreR * 0.24f
        val phoneH = coreR * 0.42f
        val phoneCenterY = cy - coreR * 0.14f
        phoneRect.set(cx - phoneW / 2f, phoneCenterY - phoneH / 2f, cx + phoneW / 2f, phoneCenterY + phoneH / 2f)
        glyphPaint.color = palette.textPrimary
        glyphPaint.strokeWidth = (coreR * 0.032f).coerceAtLeast(context.dpF(1.6f))
        val corner = phoneW * 0.18f
        canvas.drawRoundRect(phoneRect, corner, corner, glyphPaint)
        // Side button notch
        canvas.drawLine(
            phoneRect.right + glyphPaint.strokeWidth * 0.7f,
            phoneRect.top + phoneH * 0.24f,
            phoneRect.right + glyphPaint.strokeWidth * 0.7f,
            phoneRect.top + phoneH * 0.42f,
            glyphPaint,
        )

        labelPaint.color = palette.textSecondary
        labelPaint.textSize = (coreR * 0.21f).coerceIn(context.dpF(11f), context.dpF(18f))
        // A step's name can be longer than an engine's: smaller rather than over the disc's edge.
        val room = coreR * 1.6f
        val wide = labelPaint.measureText(reading.label)
        if (wide > room) labelPaint.textSize *= room / wide
        canvas.drawText(reading.label, cx, cy + coreR * 0.36f, labelPaint)
    }
}

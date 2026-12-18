package com.carlink.app.switcher

import kotlin.math.hypot
import kotlin.math.roundToInt

/** One recorded point of a touch on a closed strip: raw screen position and event time (ms). */
internal data class TouchPoint(val x: Float, val y: Float, val t: Long)

internal const val MIN_POINT_DISTANCE_PX = 2f

private fun dist(a: TouchPoint, b: TouchPoint) = hypot(a.x - b.x, a.y - b.y)

/** نقاط الحركة: نتجاهل أي نقطة أقرب من 2px من اللي قبلها. */
internal fun MutableList<TouchPoint>.addFiltered(p: TouchPoint) {
    val last = lastOrNull()
    if (last == null || dist(p, last) >= MIN_POINT_DISTANCE_PX) add(p)
}

/** نقطة الرفع: تنحفظ دايماً. لو قريبة من آخر نقطة حركة تاخذ مكانها، ونقطة البداية ما تنمسح أبداً. */
internal fun MutableList<TouchPoint>.addFinal(p: TouchPoint) {
    if (size >= 2 && dist(p, last()) < MIN_POINT_DISTANCE_PX) set(lastIndex, p) else add(p)
}

/**
 * A touch on a closed strip, recorded so it can be replayed to the app below along its real path.
 * Plain Kotlin (no android.graphics.Path), so the logic is unit-tested on the JVM.
 */
internal class TouchRecorder {
    private val recorded = mutableListOf<TouchPoint>()

    val points: List<TouchPoint> get() = recorded

    fun down(rawX: Float, rawY: Float, eventTime: Long) {
        recorded.clear()
        recorded.add(TouchPoint(rawX, rawY, eventTime))
    }

    /**
     * [historicalX]/[historicalY] are relative to the window, so each is moved to raw screen
     * coordinates with the offset (rawX - x, rawY - y) of the current sample.
     */
    fun move(
        rawX: Float, rawY: Float, x: Float, y: Float, eventTime: Long,
        historySize: Int,
        historicalX: (Int) -> Float,
        historicalY: (Int) -> Float,
        historicalTime: (Int) -> Long,
    ) {
        if (recorded.isEmpty()) return
        val offX = rawX - x
        val offY = rawY - y
        for (i in 0 until historySize) {
            recorded.addFiltered(TouchPoint(historicalX(i) + offX, historicalY(i) + offY, historicalTime(i)))
        }
        recorded.addFiltered(TouchPoint(rawX, rawY, eventTime))
    }

    fun up(rawX: Float, rawY: Float, eventTime: Long) {
        if (recorded.isEmpty()) return
        recorded.addFinal(TouchPoint(rawX, rawY, eventTime))
    }

    fun cancel() = recorded.clear()
}

/** One stroke of a replay: the points of its path, how long it takes, and whether the touch goes on. */
internal data class ReplaySegment(val points: List<TouchPoint>, val durationMillis: Long, val willContinue: Boolean)

/** One stroke, or a stationary hold followed by the move (two strokes, the second continues the first). */
internal data class ReplayPlan(val segments: List<ReplaySegment>)

internal object NavigationBarReplay {
    /** Index of the first point farther than [touchSlop] from the start point, or -1 if the touch never left it. */
    fun firstBeyondSlopIndex(points: List<TouchPoint>, touchSlop: Float): Int {
        val start = points.firstOrNull() ?: return -1
        for (i in 1 until points.size) {
            if (hypot(points[i].x - start.x, points[i].y - start.y) > touchSlop) return i
        }
        return -1
    }

    /** The points a stroke path goes through; a single point is drawn as moveTo + lineTo on the same point. */
    fun pathPoints(points: List<TouchPoint>): List<Pair<Float, Float>> {
        val xy = points.map { it.x to it.y }
        return if (xy.size == 1) listOf(xy[0], xy[0]) else xy
    }

    /**
     * What to dispatch for [points], or null if nothing was recorded. [maxDurationMillis] caps the
     * whole replay. When the finger rested at the start for at least [longPressMillis] before moving
     * past [touchSlop], and [supportsContinue] (API 26+), the replay is a stationary stroke of that
     * pause (willContinue) and a continuing stroke for the rest; otherwise a single stroke over the
     * real duration, as before.
     */
    fun plan(
        points: List<TouchPoint>,
        touchSlop: Float,
        longPressMillis: Long,
        maxDurationMillis: Long,
        supportsContinue: Boolean,
    ): ReplayPlan? {
        if (points.isEmpty()) return null
        val first = points.first()
        val total = (points.last().t - first.t).coerceIn(1L, maxOf(1L, maxDurationMillis))
        val single = ReplayPlan(listOf(ReplaySegment(points, total, willContinue = false)))
        if (!supportsContinue) return single
        val moveIndex = firstBeyondSlopIndex(points, touchSlop)
        if (moveIndex < 1) return single
        val pause = points[moveIndex].t - first.t
        if (pause < longPressMillis) return single
        val hold = pause.coerceAtMost(total - 1)
        if (hold < 1) return single
        val holdPoints = listOf(first, first)
        // The continuing stroke starts exactly where the hold ends: the start point.
        val movePoints = listOf(first) + points.subList(moveIndex, points.size)
        return ReplayPlan(
            listOf(
                ReplaySegment(holdPoints, hold, willContinue = true),
                ReplaySegment(movePoints, total - hold, willContinue = false),
            ),
        )
    }

    /**
     * Whether a replay may split a hold and the move into continuing strokes. The calls for that
     * ([android.accessibilityservice.GestureDescription.StrokeDescription] with willContinue,
     * continueStroke) exist from API 26; below it the replay is one stroke over the whole path.
     */
    fun usesContinuingStrokes(sdkInt: Int): Boolean = sdkInt >= 26

    /** A closed strip is full height outside projection; during projection it covers the middle of the edge only. */
    const val MATCH_PARENT = -1

    fun stripHeight(expanded: Boolean, projectionInFront: Boolean, realScreenHeight: Int, fraction: Float): Int =
        if (!expanded && projectionInFront) (realScreenHeight * fraction).roundToInt() else MATCH_PARENT
}

/**
 * The open navigation bar's shape: a pill whose ends are half circles, placed the same distance
 * below the top of the screen and above the bottom. The distance is the system's status bar
 * height, so the bar starts right under the status bar even while that bar is hidden.
 */
internal object NavigationBarPill {
    /** Top and bottom gap of the open bar: the system's status bar height, or 24 dp when it has none. */
    fun gap(statusBarHeight: Int, density: Float): Int =
        if (statusBarHeight > 0) statusBarHeight else (24 * density).roundToInt()

    /** The open bar's height: the real screen height less the same gap above and below, never below its width. */
    fun height(realScreenHeight: Int, gap: Int, width: Int): Int =
        maxOf(width, realScreenHeight - 2 * gap)

    /** Half the width, so each end is a half circle. */
    fun radius(width: Int): Float = width / 2f

    /** Inner padding above the first button and below the last, so no icon sits on the curve. */
    fun endPadding(width: Int, minimum: Int): Int = maxOf(minimum, (width / 4f).roundToInt())
}

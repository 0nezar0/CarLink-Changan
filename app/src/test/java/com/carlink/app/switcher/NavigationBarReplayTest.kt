package com.carlink.app.switcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The closed strip's touch replay: the recorded path, the hold-then-drag split and the strip height. */
class NavigationBarReplayTest {
    private val slop = 8f
    private val longPress = 500L
    private val cap = 10_000L

    private fun p(x: Float, y: Float, t: Long) = TouchPoint(x, y, t)

    private fun plan(points: List<TouchPoint>, supportsContinue: Boolean = true, max: Long = cap) =
        NavigationBarReplay.plan(points, slop, longPress, max, supportsContinue)

    // --- recording ---

    @Test
    fun historicalPointsAreMovedToRawCoordinatesWithTheSampleOffset() {
        val recorder = TouchRecorder()
        recorder.down(1000f, 500f, 0)
        // Window origin (990, 480): raw = relative + (10, 20).
        recorder.move(
            rawX = 1040f, rawY = 560f, x = 1030f, y = 540f, eventTime = 30,
            historySize = 2,
            historicalX = { floatArrayOf(10f, 25f)[it] },
            historicalY = { floatArrayOf(20f, 40f)[it] },
            historicalTime = { longArrayOf(10L, 20L)[it] },
        )
        assertEquals(
            listOf(p(1000f, 500f, 0), p(20f, 40f, 10), p(35f, 60f, 20), p(1040f, 560f, 30)),
            recorder.points,
        )
    }

    @Test
    fun cancelClearsTheRecordedTouchSoNothingIsReplayed() {
        val recorder = TouchRecorder()
        recorder.down(0f, 0f, 0)
        recorder.move(20f, 0f, 20f, 0f, 10, 0, { 0f }, { 0f }, { 0L })
        recorder.cancel()
        assertTrue(recorder.points.isEmpty())
        assertNull(plan(recorder.points))
    }

    @Test
    fun upWithoutADownRecordsNothing() {
        val recorder = TouchRecorder()
        recorder.up(5f, 5f, 100)
        assertTrue(recorder.points.isEmpty())
        assertNull(plan(recorder.points))
    }

    @Test
    fun upPointIsAppendedToThePath() {
        val recorder = TouchRecorder()
        recorder.down(0f, 0f, 0)
        recorder.move(30f, 0f, 30f, 0f, 50, 0, { 0f }, { 0f }, { 0L })
        recorder.up(60f, 0f, 100)
        assertEquals(listOf(p(0f, 0f, 0), p(30f, 0f, 50), p(60f, 0f, 100)), recorder.points)
    }

    @Test
    fun upNearTheLastMovePointTakesItsPlaceAndTheStartPointStays() {
        val points = mutableListOf(p(0f, 0f, 0), p(40f, 0f, 50))
        points.addFinal(p(41f, 0f, 100))
        assertEquals(listOf(p(0f, 0f, 0), p(41f, 0f, 100)), points)

        val tap = mutableListOf(p(10f, 10f, 0))
        tap.addFinal(p(10f, 10f, 80))
        assertEquals(listOf(p(10f, 10f, 0), p(10f, 10f, 80)), tap)
    }

    @Test
    fun movePointsCloserThanTwoPixelsAreSkippedAlways() {
        val points = mutableListOf(p(0f, 0f, 0))
        points.addFiltered(p(1f, 1f, 5))
        points.addFiltered(p(2f, 0f, 10))
        points.addFiltered(p(2.5f, 0f, 15))
        points.addFiltered(p(5f, 0f, 20))
        assertEquals(listOf(p(0f, 0f, 0), p(2f, 0f, 10), p(5f, 0f, 20)), points)
    }

    // --- path ---

    @Test
    fun aTapIsTheSamePathAsBefore_sameDuration() {
        val result = plan(listOf(p(5f, 100f, 1000), p(5f, 100f, 1070)))!!
        assertEquals(1, result.segments.size)
        val segment = result.segments.single()
        assertEquals(70L, segment.durationMillis)
        assertFalse(segment.willContinue)
        assertEquals(listOf(5f to 100f, 5f to 100f), NavigationBarReplay.pathPoints(segment.points))
    }

    @Test
    fun aSinglePointPathIsMoveToAndLineToTheSamePoint() {
        assertEquals(listOf(3f to 4f, 3f to 4f), NavigationBarReplay.pathPoints(listOf(p(3f, 4f, 0))))
        assertEquals(1L, plan(listOf(p(3f, 4f, 0)))!!.segments.single().durationMillis)
    }

    @Test
    fun aCurvedDragKeepsItsPoints() {
        val points = listOf(p(0f, 0f, 0), p(10f, 30f, 40), p(40f, 50f, 80), p(90f, 20f, 120))
        val result = plan(points)!!
        assertEquals(1, result.segments.size)
        assertEquals(points.map { it.x to it.y }, NavigationBarReplay.pathPoints(result.segments.single().points))
        assertEquals(120L, result.segments.single().durationMillis)
    }

    @Test
    fun durationIsCappedByTheMaximum() {
        val points = listOf(p(0f, 0f, 0), p(50f, 0f, 30_000))
        assertEquals(cap, plan(points, supportsContinue = false)!!.segments.single().durationMillis)
        assertEquals(5_000L, plan(points, supportsContinue = false, max = 5_000L)!!.segments.single().durationMillis)
    }

    // --- slop time and hold ---

    @Test
    fun slopIsCrossedAtTheFirstPointBeyondItWithItsOwnHistoricalTime() {
        val points = listOf(p(0f, 0f, 0), p(3f, 0f, 100), p(7f, 0f, 200), p(20f, 0f, 700), p(60f, 0f, 740))
        assertEquals(3, NavigationBarReplay.firstBeyondSlopIndex(points, slop))
        assertEquals(700L, points[3].t - points[0].t)
        assertEquals(-1, NavigationBarReplay.firstBeyondSlopIndex(points.take(3), slop))
    }

    @Test
    fun aRestBeforeTheMoveIsSplitIntoAHoldAndTheMove() {
        val points = listOf(p(0f, 0f, 0), p(2f, 0f, 300), p(30f, 0f, 700), p(80f, 20f, 760), p(120f, 20f, 800))
        val result = plan(points)!!
        assertEquals(2, result.segments.size)
        val (hold, move) = result.segments
        assertEquals(700L, hold.durationMillis)
        assertTrue(hold.willContinue)
        assertEquals(listOf(0f to 0f, 0f to 0f), NavigationBarReplay.pathPoints(hold.points))
        assertEquals(100L, move.durationMillis)
        assertFalse(move.willContinue)
        assertEquals(hold.durationMillis + move.durationMillis, 800L)
    }

    @Test
    fun theSecondPartStartsExactlyWhereTheFirstEnds() {
        val points = listOf(p(12.5f, 33.25f, 0), p(60f, 40f, 650), p(100f, 80f, 700))
        val (hold, move) = plan(points)!!.segments
        val holdEnd = NavigationBarReplay.pathPoints(hold.points).last()
        val moveStart = NavigationBarReplay.pathPoints(move.points).first()
        assertEquals(holdEnd, moveStart)
        assertEquals(12.5f to 33.25f, moveStart)
        assertEquals(listOf(12.5f to 33.25f, 60f to 40f, 100f to 80f), NavigationBarReplay.pathPoints(move.points))
    }

    @Test
    fun aShortRestIsNotSplit() {
        val points = listOf(p(0f, 0f, 0), p(30f, 0f, 499), p(60f, 0f, 540))
        assertEquals(1, plan(points)!!.segments.size)
    }

    @Test
    fun aLongPressWithoutMovementIsOneStroke() {
        val points = listOf(p(0f, 0f, 0), p(3f, 0f, 400), p(3f, 1f, 900))
        val result = plan(points)!!
        assertEquals(1, result.segments.size)
        assertEquals(900L, result.segments.single().durationMillis)
    }

    @Test
    fun withoutContinueStrokeSupportItStaysOneStroke() {
        val points = listOf(p(0f, 0f, 0), p(30f, 0f, 700), p(80f, 0f, 760))
        val result = plan(points, supportsContinue = false)!!
        assertEquals(1, result.segments.size)
        assertEquals(760L, result.segments.single().durationMillis)
        assertFalse(result.segments.single().willContinue)
    }

    @Test
    fun theCapAlsoLimitsASplitReplay() {
        val points = listOf(p(0f, 0f, 0), p(30f, 0f, 700), p(80f, 0f, 20_000))
        val (hold, move) = plan(points, max = 5_000L)!!.segments
        assertEquals(700L, hold.durationMillis)
        assertEquals(5_000L, hold.durationMillis + move.durationMillis)
    }

    @Test
    fun noRecordedPointsMeansNoPlan() {
        assertNull(NavigationBarReplay.plan(emptyList(), slop, longPress, cap, true))
        assertNotNull(plan(listOf(p(0f, 0f, 0))))
    }

    // --- strip height ---

    @Test
    fun aClosedStripDuringProjectionCoversSeventyPercentOfTheScreen() {
        assertEquals(504, NavigationBarReplay.stripHeight(false, true, 720, 0.70f))
    }

    @Test
    fun otherwiseTheStripIsFullHeight() {
        val match = NavigationBarReplay.MATCH_PARENT
        assertEquals(match, NavigationBarReplay.stripHeight(false, false, 720, 0.70f)) // outside projection
        assertEquals(match, NavigationBarReplay.stripHeight(true, true, 720, 0.70f)) // open bar
        assertEquals(match, NavigationBarReplay.stripHeight(true, false, 720, 0.70f))
    }
}

class NavigationBarContinuingStrokeSupportTest {
    @Test
    fun api25ReplaysOneStrokeAndApi26MayContinue() {
        assertFalse(NavigationBarReplay.usesContinuingStrokes(25))
        assertTrue(NavigationBarReplay.usesContinuingStrokes(26))
        assertTrue(NavigationBarReplay.usesContinuingStrokes(35))
        val holdThenDrag = listOf(TouchPoint(0f, 0f, 0), TouchPoint(30f, 0f, 700), TouchPoint(80f, 0f, 760))
        val api25 = NavigationBarReplay.plan(holdThenDrag, 8f, 500L, 10_000L, NavigationBarReplay.usesContinuingStrokes(25))!!
        val api26 = NavigationBarReplay.plan(holdThenDrag, 8f, 500L, 10_000L, NavigationBarReplay.usesContinuingStrokes(26))!!
        assertEquals(1, api25.segments.size)
        assertFalse(api25.segments.single().willContinue)
        assertEquals(holdThenDrag, api25.segments.single().points)
        assertEquals(2, api26.segments.size)
    }
}

package com.carlink.app.ui.home

/** The dial's side in px (0 only when there is no room at all) and the scale applied to the copy. */
internal data class HomeDialFit(val dialSide: Int, val copyScale: Float)

/**
 * How Home's stage fits the dial and the copy into [stage] px of height.
 *
 * [computedSide] is the dial side the stage would like: the room left beside (landscape) or above
 * (stacked) the copy, capped by the width and [dialMax]. Historically the dial was dropped when
 * that was under [dialMin]. Now it shrinks instead, so it stays visible on short windows.
 *
 * Stacked, the dial keeps at least [dialFloor] whenever the stage can spare it: the copy shrinks
 * just enough to free that room, but not below [minCopyScale], so the text stays readable. Only a
 * stage too short for both lets the dial go under [dialFloor].
 *
 * In landscape a copy taller than the stage shrinks until it fits, however far that has to go.
 * Stacked, the copy prefers not to go below [minCopyScale]; if even a smaller dial cannot leave
 * that much room, the copy shrinks further so its buttons stay above the status bar. When the
 * dial already reaches [dialMin] and the copy fits, nothing changes.
 */
internal fun fitHomeDial(
    landscape: Boolean,
    computedSide: Int,
    dialMin: Int,
    dialFloor: Int,
    dialMax: Int,
    stage: Int,
    copyHeight: Int,
    dialGap: Int,
    minCopyScale: Float = 0.55f,
): HomeDialFit {
    fun scaleTo(room: Int): Float {
        if (copyHeight <= room || copyHeight <= 0 || room <= 0) return if (room > 0 || copyHeight <= 0) 1f else minCopyScale
        return (room.toFloat() / copyHeight).coerceAtLeast(minCopyScale)
    }

    if (landscape) {
        // Beside the copy the dial's side is also limited by the stage height; let it shrink with it.
        // The copy may shrink as far as it needs so its buttons stay in view.
        val dial = computedSide.coerceIn(0, dialMax.coerceAtLeast(0))
        val scale = if (copyHeight > stage && copyHeight > 0 && stage > 0) stage.toFloat() / copyHeight else 1f
        return HomeDialFit(dial, scale)
    }
    if (computedSide >= dialMin) return HomeDialFit(computedSide, scaleTo(stage))
    val floor = dialFloor.coerceAtMost(dialMin).coerceAtLeast(0)
    if (computedSide >= floor) return HomeDialFit(computedSide, scaleTo(stage))

    // Room the copy can give up while staying readable.
    val shrunkCopy = (copyHeight * minCopyScale).toInt()
    val roomForFloor = stage - floor - dialGap
    if (floor > 0 && roomForFloor >= shrunkCopy && roomForFloor > 0) {
        return HomeDialFit(floor, scaleTo(roomForFloor))
    }
    // Too short even for the floor beside a readable copy: share the stage, dial about a third.
    // The copy then shrinks as far as it must so its buttons stay above the status bar.
    // minCopyScale is only a preference here: stopping at it is what clipped the buttons
    // on the narrow split-screen, where the long copy needs to go below that scale.
    var dial = minOf(floor, (stage / 3)).coerceAtLeast(0)
    val minDial = minOf(dial, (floor / 2).coerceAtLeast(if (dial > 0) 1 else 0))
    fun roomOf(d: Int) = stage - d - dialGap
    fun exactScale(room: Int): Float {
        if (copyHeight <= 0 || copyHeight <= room) return 1f
        if (room <= 0) return 1f
        return room.toFloat() / copyHeight
    }
    if (exactScale(roomOf(dial)) < minCopyScale && minDial < dial) {
        val roomForMinScale = (copyHeight * minCopyScale).toInt()
        val dialForMinScale = stage - dialGap - roomForMinScale
        dial = dialForMinScale.coerceIn(minDial, dial)
    }
    return HomeDialFit(dial, exactScale(roomOf(dial)))
}

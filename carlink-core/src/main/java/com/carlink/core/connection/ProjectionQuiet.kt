package com.carlink.core.connection

/**
 * Whether a projection is connected (set by [Connection] from the session state). CarLink's own
 * optional background work (diagnostic dumps and the like) checks it and waits, so the head
 * unit's CPU stays with the engines' video decoders while the driver uses CarPlay or Android Auto.
 */
object ProjectionQuiet {
    @Volatile var active: Boolean = false
}

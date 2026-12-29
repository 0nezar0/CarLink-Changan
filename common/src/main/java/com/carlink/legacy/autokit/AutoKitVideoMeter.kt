package com.carlink.legacy.autokit

/**
 * CarLink 10203 (owner's request, docs/BOX_PERFORMANCE_PLAN.md item 3): how many pictures a second come
 * from the AutoKit box and reach the screen. The direct Android Auto engine writes its own count
 * (Throughput lines); the box path wrote none, so its speed could not be read from a car log.
 *
 * Counts only: no picture content, nothing about the connection. One line per [windowMs] while frames
 * come, as `video window=5003ms received=150 shown=148 dropped=1 held=0 hidden=0`:
 * - received: frames the box sent to the decoder path;
 * - shown: frames the decoder put on the screen;
 * - dropped: frames left out (decoder input busy, or a frame too large);
 * - held: CarPlay frames kept back until a full frame;
 * - hidden: frames that came while the AutoKit screen was not shown.
 */
class AutoKitVideoMeter(private val windowMs: Long = 5_000L) {
    private var startMs = -1L
    private var received = 0
    private var shown = 0
    private var dropped = 0
    private var held = 0
    private var hidden = 0

    fun received() { received++ }
    fun shown() { shown++ }
    fun dropped() { dropped++ }
    fun held() { held++ }
    fun hidden() { hidden++ }

    /** The line for the window that ended by [nowMs], or null while it runs. */
    fun take(nowMs: Long): String? {
        if (startMs < 0) { startMs = nowMs; return null }
        val elapsed = nowMs - startMs
        if (elapsed < windowMs) return null
        val line = "video window=${elapsed}ms received=$received shown=$shown dropped=$dropped held=$held hidden=$hidden"
        startMs = nowMs
        received = 0; shown = 0; dropped = 0; held = 0; hidden = 0
        return line
    }
}

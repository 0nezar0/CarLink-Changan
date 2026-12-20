package com.carlink.core.autokit

/** Pure policies for AutoKit only. All dimensions are in physical pixels. */
object AutoKitRecovery {
    const val WINDOW_MS = 25_000L
    const val RETRY_MS = 1_500L
    const val MAX_ATTEMPTS = 4
    fun recoverable(reason: String) = reason in setOf("USB detached", "USB write failed", "read error", "open failed", "screen destroyed")
    fun validVideoSize(w: Int, h: Int) = w in 16..4096 && h in 16..4096
    fun fit(cw: Int, ch: Int, vw: Int, vh: Int): Pair<Int, Int> {
        if (cw <= 0 || ch <= 0 || !validVideoSize(vw, vh)) return cw to ch
        return if (cw.toLong() * vh > ch.toLong() * vw)
            (ch.toLong() * vw / vh).toInt().coerceAtLeast(1) to ch
        else cw to (cw.toLong() * vh / vw).toInt().coerceAtLeast(1)
    }
    /** The box's Plugged phone type for Android Auto (CPC200 protocol reference, verified value). */
    const val PHONE_TYPE_ANDROID_AUTO = 5

    /** Android Auto only sends these stream sizes; the box letterboxes the requested viewport inside one. */
    fun isAndroidAutoTier(w: Int, h: Int) = (w to h) in setOf(
        800 to 480, 1280 to 720, 1920 to 1080, 480 to 800, 720 to 1280, 1080 to 1920,
    )

    /**
     * Whether an Android Auto stream carries black bars around the screen-shaped viewport the box was
     * asked for (androidAutoSizeW/H = the screen): a tier frame whose shape differs from the screen.
     */
    fun cropsAndroidAutoBars(cw: Int, ch: Int, vw: Int, vh: Int, phoneType: Int?): Boolean =
        phoneType == PHONE_TYPE_ANDROID_AUTO && cw > 0 && ch > 0 && validVideoSize(vw, vh) &&
            isAndroidAutoTier(vw, vh) && cw.toLong() * vh != ch.toLong() * vw

    /**
     * The view size for a box stream. Android Auto in a tier frame: the view is made larger than the
     * screen, centred, so the bars fall outside it and the viewport fills the screen (AutoKit's own
     * oversizing; nothing of the picture itself is cut). Everything else keeps [fit]. Touch: see [touch].
     */
    fun layout(cw: Int, ch: Int, vw: Int, vh: Int, phoneType: Int?): Pair<Int, Int> {
        if (!cropsAndroidAutoBars(cw, ch, vw, vh, phoneType)) return fit(cw, ch, vw, vh)
        return if (cw.toLong() * vh > ch.toLong() * vw) cw to (cw.toLong() * vh / vw).toInt()
        else (ch.toLong() * vw / vh).toInt() to ch
    }

    /**
     * CarLink 10171: the touch point in the box's 0..10000 range, over the whole decoded frame (the view),
     * also when Android Auto is filled and the view's top and bottom are off-screen. 10164 took it over the
     * visible screen instead; car report 2026-12-20 (10170): the settings gear presses the guidance-sound
     * button under it and the re-centre button at the bottom does nothing - the box reads the range over
     * the full frame, so the screen-based value landed lower the further down the touch was.
     * [viewLeft]/[viewTop], [screenW]/[screenH] and [androidAutoFill] are kept for the log and the callers.
     */
    @Suppress("UNUSED_PARAMETER")
    fun touch(x: Float, y: Float, viewLeft: Int, viewTop: Int, viewW: Int, viewH: Int,
              screenW: Int, screenH: Int, androidAutoFill: Boolean): CarPlayBoxTouchScaler.BoxTouch =
        CarPlayBoxTouchScaler.scale(x, y, viewW, viewH)

    fun canRetry(now: Long, until: Long, attempts: Int) = now < until && attempts < MAX_ATTEMPTS
}

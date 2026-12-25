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
     * CarLink 10172: the touch point in the box's 0..10000 range. With Android Auto filled, the point is
     * measured from the visible screen's top-left (where Android Auto's picture starts) but scaled by the
     * whole frame (the view), so the bottom of a 1920x720 screen is 6666, not 10000.
     * Car reports 2026-12-20 fit this one reading and none of the earlier ones: 10164/10170 (over the screen):
     * the gear presses the button under it, list rows press the row under them, the re-centre button at the
     * bottom and the last row do not answer; 10171 and 10163 (over the frame from its top): worse, the
     * top-left and bottom buttons do not answer; the photo shows Android Auto complete on the screen.
     * [viewLeft]/[viewTop] are the view's offsets in the screen (negative when it is larger).
     */
    fun touch(x: Float, y: Float, viewLeft: Int, viewTop: Int, viewW: Int, viewH: Int,
              screenW: Int, screenH: Int, androidAutoFill: Boolean): CarPlayBoxTouchScaler.BoxTouch =
        if (androidAutoFill && screenW > 0 && screenH > 0) CarPlayBoxTouchScaler.scale(x + viewLeft, y + viewTop, viewW, viewH)
        else CarPlayBoxTouchScaler.scale(x, y, viewW, viewH)

    /**
     * CarLink 10173: the phone type the box last reported. Reopened while the box still holds its phone,
     * the box sends the picture but no new phone type (car log 2026-12-20 20:00:40: `aspect fit
     * source=1920x1080 phoneType=null`), so Android Auto was shown small and centred. A type the box sends wins.
     * CarLink 10174: kept with no time limit (car log 2026-12-21 07:51:12: reopened 8.5 min after the last
     * type, past the old 5 min, and shown small again); forgotten only when the box says the phone left or
     * the box leaves the USB bus.
     */
    private var lastPhoneType: Int? = null

    @Synchronized fun phoneTypeSeen(type: Int?) { if (type != null) lastPhoneType = type }
    @Synchronized fun phoneLeft() { lastPhoneType = null }
    @Synchronized internal fun forgetPhoneTypeForTest() { lastPhoneType = null }
    @Synchronized fun phoneTypeOrRemembered(type: Int?): Int? = type ?: lastPhoneType

    enum class Behind { WAIT, SHOW, CLOSE }

    /** How long a box screen left behind another one keeps its place while the box is off the USB bus. */
    const val BEHIND_WAIT_MS = 120_000L

    /**
     * CarLink 10200: the box screen is behind another one and never started a session (car log 2026-12-25
     * 09:13:15: Home came over it while the USB permission was open, the box restarted, and each return was
     * refused for 2 min 20 s because this screen still held the projection). [absentSince] is when the box
     * was first missed, 0 while it never left. Once it is back the screen is shown again; a box that stays
     * away gives the projection up. While the box never left, nothing changes.
     */
    fun behind(now: Long, absentSince: Long, attached: Boolean, autoConnect: Boolean): Behind = when {
        absentSince == 0L -> Behind.WAIT
        attached -> if (autoConnect) Behind.SHOW else Behind.CLOSE
        now - absentSince >= BEHIND_WAIT_MS -> Behind.CLOSE
        else -> Behind.WAIT
    }

    fun canRetry(now: Long, until: Long, attempts: Int) = now < until && attempts < MAX_ATTEMPTS
}

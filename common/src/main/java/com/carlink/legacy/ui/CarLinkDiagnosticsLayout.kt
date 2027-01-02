package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.carlink.legacy.diagnostics.CheckFix
import com.carlink.legacy.diagnostics.CheckResult
import com.carlink.legacy.diagnostics.CheckStatus
import com.carlink.legacy.diagnostics.LegacyChecks
import com.carlink.legacy.diagnostics.LinkStage
import com.carlink.legacy.diagnostics.LogLine
import com.carlink.legacy.diagnostics.LogSource
import com.carlink.legacy.diagnostics.PhoneRecord
import com.shilapi.xcertplay.host.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Modern CarLink's Diagnostics (`DiagnosticsScreen`) in Android Views: a headline, the running
 * session, the checks and the connection log. Wide screens show the log beside the rest; on the
 * others everything is one list, so only the log lines in sight are drawn.
 */
class CarLinkDiagnosticsLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val callbacks: Callbacks,
) : FrameLayout(context) {

    interface Callbacks {
        fun onBack()
        fun onFix(fix: CheckFix)
        fun onReport()
        fun onShareLog()
        fun onCopyLog()
        fun onFullLogQr()
        fun onAdvanced(enabled: Boolean)
        fun onCallTest()
        fun onAiBoxProbe() {}
    }

    /** The running or last session; [tiles] are the figures known for it. */
    data class Session(
        val stage: LinkStage = LinkStage.IDLE,
        val phone: String? = null,
        /** elapsedRealtime of the connection, or of the attempt while it runs. */
        val since: Long? = null,
        val error: String? = null,
        val tiles: List<Pair<String, String>> = emptyList(),
    )

    private val widthDp = resources.displayMetrics.let { it.widthPixels / it.density }
    private val heightDp = resources.displayMetrics.let { it.heightPixels / it.density }
    private val twoPane = widthDp >= 840f && heightDp >= 420f
    private val compact = heightDp <= 520f
    private val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    private var checks: List<CheckResult>? = null
    private var log: List<LogLine>? = null
    private var phones: List<PhoneRecord> = emptyList()
    private var advanced = LegacySettingsPrefs.advancedDiagnostics(context)
    private var callTestText: String? = null
    private var callTestRunning = false
    private var aiBoxProbeText: String? = null
    private var aiBoxProbeRunning = false
    private var session = Session()
    private var filter: LogSource? = null
    private var shown: List<LogLine> = emptyList()

    private val summary = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val sessionCard = card()
    private val checksCard = card()
    private val advancedCard = card()
    private val phonesCard = card()
    private val callTestCard = card()
    private val aiBoxProbeCard = card()
    private val overview = column()
    private val pills = FlowRow(context, context.dpPx(8))
    private val logMessage = text("", 14f, palette.textSecondary).apply {
        gravity = Gravity.CENTER
        setPadding(context.dpPx(16), context.dpPx(24), context.dpPx(16), context.dpPx(24))
    }
    private val lines = ListView(context).apply {
        divider = null
        dividerHeight = 0
        isVerticalScrollBarEnabled = false
        setSelector(android.R.color.transparent)
        cacheColorHint = 0
        itemsCanFocus = true
    }
    private val rows = LogRows()
    private var elapsedView: TextView? = null

    init {
        background = CarLinkAtmosphereDrawable(palette, if (rtl) 0.72f else 0.28f, 0.28f, plain = LegacySettingsPrefs.liteRendering(context))
        val root = column().apply {
            val h = context.dpPx(if (compact) 16 else 24)
            val v = context.dpPx(if (compact) 10 else 18)
            setPadding(h, v, h, 0)
        }
        root.addView(topBar(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dpPx(if (compact) 8 else 14) })
        val logHead = logHead()
        if (twoPane) {
            root.addView(LinearLayout(context).apply {
                addView(ScrollView(context).apply {
                    isVerticalScrollBarEnabled = false
                    addView(overview)
                }, LinearLayout.LayoutParams(0, MATCH_PARENT, 0.47f))
                addView(card(padded = false).apply {
                    val p = context.dpPx(14)
                    addView(logHead.apply { setPadding(p, p, p, context.dpPx(8)) })
                    addView(lines.apply { setPadding(p, 0, p, 0) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                }, LinearLayout.LayoutParams(0, MATCH_PARENT, 0.53f).apply {
                    marginStart = context.dpPx(20)
                    bottomMargin = context.dpPx(18)
                })
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            lines.addHeaderView(logMessage, null, false)
        } else {
            lines.addHeaderView(column().apply {
                addView(overview)
                addView(card().apply { addView(logHead) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                addView(logMessage)
            }, null, false)
            root.addView(lines, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        lines.adapter = rows
        addView(root, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        renderSummary()
        renderSession()
        renderChecks()
        renderAdvanced()
        renderPhones()
        renderCallTest()
        renderAiBoxProbe()
        arrange()
        renderLog()
        followLanguageDirection()
        keepClearOfSystemBars()
    }

    fun setChecks(results: List<CheckResult>) {
        checks = results
        renderSummary()
        renderChecks()
        arrange()
        overview.followLanguageDirection()
    }

    fun setSession(value: Session) {
        if (value != session) {
            val moved = value.stage != session.stage
            session = value
            renderSession()
            if (moved) { arrange(); renderCallTest(); callTestCard.followLanguageDirection() }
            sessionCard.followLanguageDirection()
        }
        showElapsed()
    }

    fun setPhones(records: List<PhoneRecord>) {
        if (records == phones) return
        phones = records
        renderPhones()
        phonesCard.followLanguageDirection()
    }

    /** What the call audio test is doing or found; [running] hides its button. */
    fun setCallTest(text: String?, running: Boolean) {
        callTestText = text
        callTestRunning = running
        renderCallTest()
        callTestCard.followLanguageDirection()
    }

    fun setAiBoxProbe(text: String?, running: Boolean) {
        aiBoxProbeText = text
        aiBoxProbeRunning = running
        renderAiBoxProbe()
        aiBoxProbeCard.followLanguageDirection()
    }

    fun setLog(newestFirst: List<LogLine>) {
        log = newestFirst
        renderLog()
    }

    // ---------------------------------------------------------------- headline

    private fun topBar() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val size = context.dpPx(48)
        addView(TextView(context).apply {
            text = if (rtl) "→" else "←"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            background = glassCircleDrawable(context, palette)
            contentDescription = context.getString(R.string.carlink_settings_back)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.onBack() }
        }, LinearLayout.LayoutParams(size, size))
        addView(text(context.getString(R.string.carlink_diag_title), if (compact) 18f else 22f, palette.textPrimary, bold = true).apply {
            setPadding(context.dpPx(12), 0, context.dpPx(12), 0)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

    private fun renderSummary() {
        val problems = checks?.let(LegacyChecks::problems)
        val (icon, tint) = when {
            problems == null -> R.drawable.carlink_ic_sync to palette.textSecondary
            problems == 0 -> R.drawable.carlink_ic_check_circle_filled to palette.success
            checks!!.any { it.status == CheckStatus.FAIL } -> R.drawable.carlink_ic_error_filled to palette.error
            else -> R.drawable.carlink_ic_warning_filled to palette.warning
        }
        summary.removeAllViews()
        summary.addView(glyph(icon, tint, 52))
        summary.addView(column().apply {
            addView(text(when (problems) {
                null -> context.getString(R.string.carlink_diag_checking)
                0 -> context.getString(R.string.carlink_diag_checks_all_passed)
                else -> resources.getQuantityString(R.plurals.carlink_diag_checks_problems, problems, problems)
            }, if (compact) 18f else 22f, palette.textPrimary, bold = true))
            addView(text(context.getString(R.string.carlink_diag_summary_body), 13f, palette.textSecondary).gap(4))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(16) })
    }

    /** With no session to watch, what needs attention comes first; small screens always start with the checks. */
    private fun arrange() {
        val idle = session.stage == LinkStage.IDLE
        val first = if (widthDp < 600f || idle && (checks?.let(LegacyChecks::problems) ?: 0) > 0) checksCard else sessionCard
        val wanted = when {
            first !== checksCard -> listOf(summary, advancedCard, sessionCard, phonesCard, checksCard, callTestCard, aiBoxProbeCard)
            else -> listOf(summary, advancedCard, checksCard, sessionCard, phonesCard, callTestCard, aiBoxProbeCard)
        }
        if ((0 until overview.childCount).map(overview::getChildAt) == wanted) return
        overview.removeAllViews()
        for (view in wanted) overview.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dpPx(14) })
    }

    // ---------------------------------------------------------------- session

    private fun renderSession() {
        val idle = session.stage == LinkStage.IDLE
        val failed = session.stage == LinkStage.FAILED
        elapsedView = null
        sessionCard.removeAllViews()
        sessionCard.addView(heading(R.string.carlink_status_title, R.drawable.carlink_ic_monitor_heart).apply {
            if (!idle) addView(stageTag(), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dpPx(8) })
        })
        if (idle) {
            sessionCard.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(glyph(R.drawable.carlink_ic_link_off, palette.textSecondary, 40))
                addView(column().apply {
                    addView(text(context.getString(R.string.carlink_diag_idle_title), 15f, palette.textPrimary, bold = true))
                    addView(text(context.getString(R.string.carlink_diag_idle_body), 13f, palette.textSecondary).gap(3))
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(14) })
            }, spaced(10))
            return
        }
        sessionCard.addView(text(session.phone ?: context.getString(R.string.carlink_diag_phone_unnamed), 20f, palette.textPrimary, bold = true), spaced(8))
        val tiles = session.tiles.toMutableList()
        val clock = if (session.since == null) -1 else minOf(2, tiles.size).also {
            tiles.add(it, context.getString(if (session.stage == LinkStage.CONNECTED) R.string.carlink_diag_tile_connected_for
                else R.string.carlink_diag_tile_attempt) to " ")
        }
        val room = (if (twoPane) widthDp * 0.47f else widthDp) - 76f
        val columns = (room / (130f * resources.configuration.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)
        tiles.chunked(columns).forEachIndexed { r, chunk ->
            sessionCard.addView(LinearLayout(context).apply {
                for (i in 0 until columns) {
                    val item = chunk.getOrNull(i)
                    val view = if (item == null) FrameLayout(context) else tile(item.first, item.second).also {
                        if (r * columns + i == clock) elapsedView = it.getChildAt(1) as TextView
                    }
                    addView(view, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                        if (i > 0) marginStart = context.dpPx(8)
                    })
                }
            }, spaced(8))
        }
        session.error?.let {
            sessionCard.addView(tile(context.getString(if (failed) R.string.carlink_diag_tile_last_error else R.string.carlink_diag_tile_current_step),
                it, if (failed) palette.error else palette.textPrimary), spaced(8))
        }
        showElapsed()
    }

    private fun showElapsed() {
        val since = session.since ?: return
        val seconds = (SystemClock.elapsedRealtime() - since).coerceAtLeast(0) / 1000
        val time = if (seconds >= 3600) String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            else String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
        elapsedView?.text = ltrValue(time)
    }

    private fun stageTag(): View {
        val (name, color) = when (session.stage) {
            LinkStage.CONNECTED -> R.string.carlink_diag_stage_connected to palette.success
            LinkStage.FAILED -> R.string.carlink_diag_stage_failed to palette.error
            LinkStage.WAITING -> R.string.carlink_diag_stage_waiting to palette.primary
            LinkStage.CONNECTING -> R.string.carlink_diag_stage_connecting to palette.primary
            LinkStage.IDLE -> R.string.carlink_diag_stage_idle to palette.textSecondary
        }
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(dot(color, 8))
            addView(text(context.getString(name), 13f, color, bold = true), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                .apply { marginStart = context.dpPx(6) })
        }
    }

    private fun tile(label: String, value: String, color: Int = palette.textPrimary) = column().apply {
        background = glassCardDrawable(context, palette, radiusDp = 12f, fill = palette.glassInner)
        setPadding(context.dpPx(12), context.dpPx(9), context.dpPx(12), context.dpPx(9))
        addView(text(label, 12f, palette.textTertiary))
        addView(text(value, 15f, color, bold = true).gap(3))
    }

    // ---------------------------------------------------------------- checks

    private fun renderChecks() {
        checksCard.removeAllViews()
        checksCard.addView(heading(R.string.carlink_diag_checks, R.drawable.carlink_ic_check_circle))
        val results = checks
        if (results == null) {
            checksCard.addView(text(context.getString(R.string.carlink_diag_checking), 13f, palette.textSecondary), spaced(8))
            return
        }
        results.forEachIndexed { i, result ->
            if (i > 0) checksCard.addView(View(context).apply { setBackgroundColor(palette.hairline) },
                LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, context.dpPx(1))))
            checksCard.addView(checkRow(result))
        }
    }

    private fun checkRow(result: CheckResult) = LinearLayout(context).apply {
        setPadding(0, context.dpPx(10), 0, context.dpPx(10))
        val (icon, tint, state) = when (result.status) {
            CheckStatus.PASS -> Triple(R.drawable.carlink_ic_check_circle_filled, palette.success, R.string.carlink_diag_status_pass)
            CheckStatus.WARN -> Triple(R.drawable.carlink_ic_warning_filled, palette.warning, R.string.carlink_diag_status_warn)
            CheckStatus.FAIL -> Triple(R.drawable.carlink_ic_error_filled, palette.error, R.string.carlink_diag_status_fail)
            CheckStatus.INFO -> Triple(R.drawable.carlink_ic_info, palette.textSecondary, R.string.carlink_diag_status_info)
        }
        addView(glyph(icon, tint, 36).apply { contentDescription = context.getString(state) })
        addView(column().apply {
            minimumHeight = context.dpPx(36)
            gravity = Gravity.CENTER_VERTICAL
            addView(text(result.title, 15f, palette.textPrimary, bold = true))
            result.detail?.let { addView(text(it, 13f, palette.textSecondary).gap(3)) }
            result.fix?.let { fix ->
                val label = context.getString(if (fix is CheckFix.ConnectionSettings) R.string.carlink_diag_open_settings else R.string.carlink_diag_fix)
                addView(pill(label, null) { callbacks.onFix(fix) }.apply {
                    contentDescription = context.getString(R.string.carlink_diag_fix_a11y, result.title)
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpPx(8) })
            }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(14) })
    }

    // ---------------------------------------------------------------- advanced, phones, call audio

    private fun renderAdvanced() {
        val label = context.getString(R.string.carlink_advanced_diagnostics)
        advancedCard.removeAllViews()
        advancedCard.addView(heading(R.string.carlink_advanced_diagnostics, R.drawable.carlink_ic_monitor_heart))
        advancedCard.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dpPx(48)
            isClickable = true
            isFocusable = true
            contentDescription = "$label, " + context.getString(if (advanced) R.string.carlink_home_bt_chip_on else R.string.carlink_home_bt_chip_off)
            setOnClickListener {
                advanced = !advanced
                callbacks.onAdvanced(advanced)
                renderAdvanced()
                advancedCard.followLanguageDirection()
            }
            addView(text(context.getString(R.string.carlink_advanced_diagnostics_description), 13f, palette.textSecondary),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(switchPill(context, palette, advanced))
        }, spaced(6))
    }

    private fun renderPhones() {
        phonesCard.removeAllViews()
        phonesCard.addView(heading(R.string.carlink_diag_phones, R.drawable.carlink_ic_smartphone))
        if (phones.isEmpty()) {
            phonesCard.addView(noteRow(R.drawable.carlink_ic_schedule, context.getString(R.string.carlink_diag_phones_empty_title),
                context.getString(R.string.carlink_diag_phones_empty_body)), spaced(10))
            return
        }
        phones.take(MAX_PHONES).forEachIndexed { i, phone ->
            if (i > 0) phonesCard.addView(hairline(), LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, context.dpPx(1))).apply { topMargin = context.dpPx(14) })
            phonesCard.addView(phoneBlock(phone), spaced(12))
        }
    }

    private fun phoneBlock(phone: PhoneRecord) = column().apply {
        val percent = if (phone.attempts == 0) null else Math.round(phone.successes * 100f / phone.attempts)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(RateGauge(context, palette, percent, percent?.let { context.getString(R.string.carlink_diag_phone_rate, it) }
                ?: context.getString(R.string.carlink_diag_phone_rate_none)).apply {
                contentDescription = percent?.let { context.getString(R.string.carlink_diag_phone_rate_description, it) }
            }, LinearLayout.LayoutParams(context.dpPx(64), context.dpPx(64)))
            addView(column().apply {
                addView(text(phone.name ?: context.getString(R.string.carlink_diag_phone_unnamed), 17f, palette.textPrimary, bold = true))
                addView(text(context.getString(R.string.carlink_diag_phone_attempts, if (phone.androidAuto) "Android Auto" else "CarPlay",
                    phone.successes, phone.attempts), 13f, palette.textSecondary).gap(3))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(14) })
        })
        val notYet = context.getString(R.string.carlink_diag_phone_not_yet)
        addView(LinearLayout(context).apply {
            addView(tile(context.getString(R.string.carlink_diag_phone_typical),
                phone.usualMillis?.let { seconds(it) } ?: notYet), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            addView(tile(context.getString(R.string.carlink_diag_phone_best), phone.bestPath?.let(::pathName) ?: notYet),
                LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = context.dpPx(8) })
        }, spaced(10))
        addView(text(context.getString(R.string.carlink_diag_phone_problems), 12f, palette.textTertiary, bold = true), spaced(12))
        if (phone.problems.isEmpty()) addView(problemRow(palette.success, context.getString(R.string.carlink_diag_phone_no_problems)), spaced(6))
        for (problem in phone.problems.take(MAX_PROBLEMS)) addView(problemRow(
            if (problem.kind == PhoneRecord.Kind.DROPPED) palette.warning else palette.error,
            context.getString(R.string.carlink_diag_phone_problem_on, context.getString(problemName(problem.kind)), pathName(problem.path)) +
                "\n" + problemTime(problem.atMillis)), spaced(6))
    }

    private fun seconds(millis: Long): String = context.getString(R.string.carlink_seconds_short, String.format(Locale.US, "%.1f", millis / 1000f))

    private fun problemRow(color: Int, value: String) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(dot(color, 7))
        addView(text(value, 13f, palette.textPrimary), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(12) })
    }

    private fun problemName(kind: PhoneRecord.Kind): Int = when (kind) {
        PhoneRecord.Kind.NO_ANSWER -> R.string.carlink_diag_problem_no_answer
        PhoneRecord.Kind.WIFI_SETUP -> R.string.carlink_diag_problem_wifi_setup
        PhoneRecord.Kind.UNREACHED -> R.string.carlink_diag_problem_unreached
        PhoneRecord.Kind.USB -> R.string.carlink_diag_problem_usb
        PhoneRecord.Kind.BLOCKED -> R.string.carlink_diag_problem_blocked
        PhoneRecord.Kind.DROPPED -> R.string.carlink_diag_problem_dropped
        PhoneRecord.Kind.OTHER -> R.string.carlink_diag_problem_other
    }

    private fun pathName(path: String): String = context.getString(when (path) {
        "WIFI_DIRECT" -> R.string.carlink_home_net_direct
        "CAR_HOTSPOT" -> R.string.carlink_home_net_hotspot
        "SAME_WIFI" -> R.string.carlink_settings_method_same_wifi
        else -> R.string.carlink_diag_phone_cable
    })

    /** "14:02" today, "Yesterday 09:15", else "12 Oct 14:02" (24-hour, as everywhere in the car). */
    private fun problemTime(at: Long): String {
        val locale = @Suppress("DEPRECATION") resources.configuration.locale
        val clock = ltrValue(SimpleDateFormat("HH:mm", Locale.US).format(Date(at)))
        val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when (day.format(Date(at))) {
            day.format(Date()) -> clock
            day.format(yesterday.time) -> context.getString(R.string.carlink_diag_time_yesterday, clock)
            else -> SimpleDateFormat("d MMM", locale).format(Date(at)) + " " + clock
        }
    }

    private fun renderCallTest() {
        val busy = session.stage != LinkStage.IDLE && session.stage != LinkStage.FAILED
        callTestCard.removeAllViews()
        callTestCard.addView(heading(R.string.carlink_diag_call_test, R.drawable.carlink_ic_mic))
        callTestCard.addView(noteRow(R.drawable.carlink_ic_graphic_eq, null, context.getString(R.string.carlink_diag_call_test_detail)), spaced(10))
        val shown = if (busy && !callTestRunning) context.getString(R.string.carlink_diag_call_test_busy) else callTestText
        if (shown != null) callTestCard.addView(text(shown, 14f, palette.textPrimary, bold = true), spaced(8))
        if (!busy && !callTestRunning) callTestCard.addView(pill(context.getString(R.string.carlink_diag_call_test_start), R.drawable.carlink_ic_mic,
            onClick = callbacks::onCallTest), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpPx(10) })
    }

    private fun renderAiBoxProbe() {
        aiBoxProbeCard.removeAllViews()
        aiBoxProbeCard.addView(heading(R.string.carlink_diag_aibox_iphone_check, R.drawable.carlink_ic_usb))
        aiBoxProbeCard.addView(noteRow(R.drawable.carlink_ic_usb, null, context.getString(R.string.carlink_diag_aibox_iphone_check_detail)), spaced(10))
        aiBoxProbeText?.let { aiBoxProbeCard.addView(text(it, 13f, palette.textPrimary), spaced(8)) }
        if (!aiBoxProbeRunning) aiBoxProbeCard.addView(
            pill(context.getString(R.string.carlink_diag_aibox_iphone_check_start), R.drawable.carlink_ic_usb, onClick = callbacks::onAiBoxProbe),
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpPx(10) },
        )
    }

    private fun noteRow(icon: Int, title: String?, body: String) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(glyph(icon, palette.textSecondary, 40))
        addView(column().apply {
            title?.let { addView(text(it, 15f, palette.textPrimary, bold = true)) }
            addView(text(body, 13f, palette.textSecondary).gap(if (title == null) 0 else 3))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(14) })
    }

    private fun hairline() = View(context).apply { setBackgroundColor(palette.hairline) }

    // ---------------------------------------------------------------- log

    private fun logHead() = column().apply {
        addView(heading(R.string.carlink_diag_log_title, R.drawable.carlink_ic_terminal))
        addView(text(context.getString(R.string.carlink_diag_log_body), 12f, palette.textSecondary), spaced(4))
        addView(FlowRow(context, context.dpPx(8)).apply {
            addView(pill(context.getString(R.string.carlink_diag_log_qr), R.drawable.carlink_ic_qr_code_2, onClick = callbacks::onFullLogQr))
            addView(pill(context.getString(R.string.carlink_report_action), R.drawable.carlink_ic_bug_report, onClick = callbacks::onReport))
            addView(pill(context.getString(R.string.carlink_diag_log_share), R.drawable.carlink_ic_ios_share, onClick = callbacks::onShareLog))
            addView(pill(context.getString(R.string.carlink_diag_log_copy), R.drawable.carlink_ic_content_copy, onClick = callbacks::onCopyLog))
        }, spaced(10))
        addView(pills, spaced(10))
        renderFilters()
    }

    private fun renderFilters() {
        pills.removeAllViews()
        for (source in listOf(null) + LogSource.values()) pills.addView(pill(sourceName(source), null, selected = source == filter) {
            filter = source
            renderFilters()
            renderLog()
            pills.followLanguageDirection()
        })
    }

    private fun sourceName(source: LogSource?): String = when (source) {
        null -> context.getString(R.string.carlink_diag_log_filter_all)
        LogSource.CARPLAY -> "CarPlay"
        LogSource.ANDROID_AUTO -> "Android Auto"
        LogSource.CARLINK -> context.getString(R.string.app_name)
    }

    private fun renderLog() {
        val all = log
        shown = all.orEmpty().filter { filter == null || it.source == filter }
        logMessage.text = when {
            all == null -> context.getString(R.string.carlink_diag_log_loading)
            shown.isNotEmpty() -> ""
            else -> (if (filter == null) context.getString(R.string.carlink_diag_log_empty_title)
                else context.getString(R.string.carlink_diag_log_empty_filtered, sourceName(filter))) + "\n" +
                context.getString(R.string.carlink_diag_log_empty_body)
        }
        // An empty text keeps its padding otherwise; a list header cannot be taken away on Android 4.4.
        val v = if (shown.isEmpty()) context.dpPx(24) else 0
        logMessage.setPadding(logMessage.paddingLeft, v, logMessage.paddingRight, v)
        logMessage.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (shown.isEmpty()) 14f else 1f)
        rows.notifyDataSetChanged()
    }

    private inner class LogRows : BaseAdapter() {
        private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun isEnabled(position: Int) = false
        override fun areAllItemsEnabled() = false

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val row = old as? LinearLayout ?: row()
            val line = shown[position]
            val color = when (line.source) {
                LogSource.CARPLAY -> palette.textPrimary
                LogSource.ANDROID_AUTO -> palette.primary
                LogSource.CARLINK -> palette.textSecondary
            }
            val head = row.getChildAt(0) as LinearLayout
            head.getChildAt(0).background = oval(color)
            (head.getChildAt(1) as TextView).text = clock.format(Date(line.timeMillis))
            (head.getChildAt(2) as TextView).apply { text = sourceName(line.source); setTextColor(color) }
            (row.getChildAt(1) as TextView).apply {
                text = line.text
                setTextColor(when (line.level) {
                    'E', 'A' -> palette.error
                    'W' -> palette.warning
                    else -> palette.textPrimary
                })
            }
            return row
        }

        /** Log lines are technical English: always left to right, whatever the language. */
        private fun row() = column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(context.dpPx(4), context.dpPx(6), context.dpPx(4), context.dpPx(6))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(dot(palette.textSecondary, 7))
                addView(text("", 12f, palette.textTertiary).apply { setPadding(context.dpPx(8), 0, context.dpPx(10), 0) })
                addView(text("", 12f, palette.textSecondary, bold = true))
            })
            addView(text("", 12f, palette.textPrimary).apply {
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.LEFT
                maxLines = 6
                ellipsize = TextUtils.TruncateAt.END
                setPadding(context.dpPx(15), context.dpPx(2), 0, 0)
            })
        }
    }

    private companion object {
        const val MAX_PHONES = 4
        const val MAX_PROBLEMS = 3
    }

    // ---------------------------------------------------------------- parts

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun card(padded: Boolean = true) = column().apply {
        background = glassCardDrawable(context, palette, radiusDp = 18f)
        if (padded) context.dpPx(14).let { setPadding(it, it, it, it) }
    }

    private fun spaced(topDp: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dpPx(topDp) }

    private fun TextView.gap(topDp: Int) = apply { setPadding(0, context.dpPx(topDp), 0, 0) }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        gravity = Gravity.START
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun heading(title: Int, icon: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(context.carLinkIcon(icon, palette.primary), LinearLayout.LayoutParams(context.dpPx(18), context.dpPx(18)))
        addView(text(context.getString(title), 13f, palette.textSecondary, bold = true),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dpPx(8) })
    }

    private fun glyph(icon: Int, tint: Int, sizeDp: Int) = context.carLinkIcon(icon, tint).apply {
        val size = context.dpPx(sizeDp)
        val inner = (size * 0.23f).toInt()
        setPadding(inner, inner, inner, inner)
        background = GradientDrawable().apply {
            cornerRadius = size * 0.3f
            setColor(withAlpha(tint, 0.12f))
        }
        layoutParams = LinearLayout.LayoutParams(size, size)
    }

    private fun oval(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    private fun dot(color: Int, sizeDp: Int) = View(context).apply {
        background = oval(color)
        layoutParams = LinearLayout.LayoutParams(context.dpPx(sizeDp), context.dpPx(sizeDp))
    }

    private fun pill(label: String, icon: Int?, selected: Boolean = false, onClick: () -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 999f, fill = if (selected) palette.primaryContainer else palette.glassInner)
        setPadding(context.dpPx(14), 0, context.dpPx(14), 0)
        minimumHeight = context.dpPx(48)
        isClickable = true
        isFocusable = true
        isSelected = selected
        setOnClickListener { onClick() }
        val color = if (selected) palette.onPrimaryContainer else palette.textPrimary
        if (icon != null) addView(context.carLinkIcon(icon, color), LinearLayout.LayoutParams(context.dpPx(18), context.dpPx(18))
            .apply { marginEnd = context.dpPx(8) })
        addView(text(label, 13f, color, bold = true))
    }
}

/** How often a phone connects: a ring open at the bottom, lit up to the rate, with the percentage inside. */
private class RateGauge(context: Context, palette: CarLinkPalette, private val percent: Int?, private val label: String) : View(context) {
    private val lit = when {
        percent == null -> palette.textSecondary
        percent >= 80 -> palette.success
        percent >= 50 -> palette.warning
        else -> palette.error
    }
    private val track = withAlpha(palette.textPrimary, 0.12f)
    private val ink = palette.textPrimary
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val stroke = size * 0.085f
        box.set(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = stroke
        paint.color = track
        canvas.drawArc(box, 135f, 270f, false, paint)
        if (percent != null && percent > 0) {
            paint.color = lit
            canvas.drawArc(box, 135f, 270f * percent.coerceAtMost(100) / 100f, false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = ink
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = size * 0.24f // from the ring, so "100%" fits it at any font size
        canvas.drawText(label, size / 2, size / 2 - (paint.ascent() + paint.descent()) / 2, paint)
    }
}

/** Children side by side, going on in a new line when one no longer fits; from the right in Arabic. */
internal class FlowRow(context: Context, private val gapPx: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(widthMeasureSpec)
        for (i in 0 until childCount) getChildAt(i).measure(
            if (room == Int.MAX_VALUE) MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED) else MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        var widest = 0
        val height = place(room) { child, x, _ -> widest = maxOf(widest, x + child.measuredWidth) }
        setMeasuredDimension(if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) room else widest, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        place(width) { child, x, y ->
            val left = if (rtl) width - x - child.measuredWidth else x
            child.layout(left, y, left + child.measuredWidth, y + child.measuredHeight)
        }
    }

    /** Gives every child its place and returns the height they need. */
    private fun place(room: Int, put: (View, Int, Int) -> Unit): Int {
        var x = 0
        var y = 0
        var line = 0
        for (child in (0 until childCount).map(::getChildAt)) {
            if (x > 0 && x + child.measuredWidth > room) { x = 0; y += line + gapPx; line = 0 }
            put(child, x, y)
            x += child.measuredWidth + gapPx
            line = maxOf(line, child.measuredHeight)
        }
        return y + line
    }
}

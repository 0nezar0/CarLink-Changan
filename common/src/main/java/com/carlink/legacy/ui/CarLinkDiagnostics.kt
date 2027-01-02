package com.carlink.legacy.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapService
import com.carlink.legacy.aibox.LegacyAiBoxIphoneProbe
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.LegacyWirelessPath
import com.carlink.legacy.diagnostics.AudioKind
import com.carlink.legacy.diagnostics.CallAudioTest
import com.carlink.legacy.diagnostics.CheckFix
import com.carlink.legacy.diagnostics.CheckResult
import com.carlink.legacy.diagnostics.FullLogPage
import com.carlink.legacy.diagnostics.LegacyChecks
import com.carlink.legacy.diagnostics.LegacyConnectionLog
import com.carlink.legacy.diagnostics.LinkClock
import com.carlink.legacy.diagnostics.LinkFigures
import com.carlink.legacy.diagnostics.LinkStage
import com.carlink.legacy.diagnostics.LogLine
import com.carlink.legacy.diagnostics.PhoneHistory
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.DiagnosticExportStore
import com.shilapi.xcertplay.DiagnosticRedactor
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.host.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Fills [CarLinkDiagnosticsLayout] while it is open: the checks on every return to it, the log and the session's figures as they change. */
internal class CarLinkDiagnostics(
    private val activity: Activity,
    private val connector: CarLinkConnector,
    private val header: () -> String,
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        fun onBack()
        fun onConnectionSettings()
        fun onPermissions(names: Array<String>)
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "carlink-diagnostics").apply { isDaemon = true } }
    private val asked = HashSet<String>()
    private var stamp: Long? = null
    private var lastRead = 0L
    private var log: List<LogLine> = emptyList()
    private var checks: List<CheckResult> = emptyList()
    @Volatile private var closed = false
    private var page: FullLogPage? = null
    private var pageSheet: CarLinkSheet? = null

    val view: CarLinkDiagnosticsLayout = CarLinkDiagnosticsLayout(activity, CarLinkPalette.of(activity), object : CarLinkDiagnosticsLayout.Callbacks {
        override fun onBack() = callbacks.onBack()
        override fun onFix(fix: CheckFix) = this@CarLinkDiagnostics.fix(fix)
        override fun onReport() = report()
        override fun onShareLog() = share()
        override fun onCopyLog() = copy()
        override fun onFullLogQr() = showLogPage()
        override fun onAdvanced(enabled: Boolean) = LegacySettingsPrefs.setAdvancedDiagnostics(activity, enabled)
        override fun onCallTest() = testCallAudio()
        override fun onAiBoxProbe() = runAiBoxProbe()
    })

    fun close() {
        closed = true
        pageSheet?.close()
        page?.stop()
        worker.shutdown()
    }

    /** Runs [work] off the main thread and hands its result back while the screen is still open. */
    private fun runAiBoxProbe() {
        view.setAiBoxProbe(activity.getString(R.string.carlink_diag_checking), running = true)
        background({ LegacyAiBoxIphoneProbe.probe(activity) }) { result ->
            view.setAiBoxProbe(result, running = false)
        }
    }

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        if (closed) return
        worker.execute {
            val result = runCatching(work)
            main.post { if (!closed && !activity.isFinishing) result.onSuccess(done) }
        }
    }

    /** Again on every return, for example from the system page a Fix opened. */
    fun refreshChecks() = background({ LegacyChecks.evaluate(activity) }) { checks = it; view.setChecks(it) }

    private var readingSession = false

    /** Once a second; what it shows is read away from the main thread. */
    fun tick() {
        if (!readingSession) {
            readingSession = true
            background({ runCatching { session() to PhoneHistory.records(activity) }.getOrNull() }) { read ->
                readingSession = false
                if (read == null) return@background
                view.setSession(read.first)
                view.setPhones(read.second)
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastRead < LOG_MILLIS && lastRead != 0L) return
        lastRead = now
        val seen = stamp
        background({
            val current = LegacyConnectionLog.stamp(activity)
            if (current == seen) null else current to LegacyConnectionLog.read(activity)
        }) { read ->
            if (read == null) return@background
            stamp = read.first
            log = read.second
            view.setLog(log)
        }
    }

    // ---------------------------------------------------------------- the session

    private fun carPlay() = CarPlayBackgroundSession.hasSession()

    private fun androidAuto() = !carPlay() && (connector.androidAutoRunning() || connector.androidAutoWaiting() || LinkClock.androidAutoError != null)

    private fun stage(): LinkStage = when {
        carPlay() -> if (CarPlayBackgroundSession.active && CarPlayBackgroundSession.snapshot() != null) LinkStage.CONNECTED else LinkStage.CONNECTING
        connector.androidAutoConnected() -> LinkStage.CONNECTED
        connector.androidAutoRunning() -> LinkStage.CONNECTING
        connector.androidAutoWaiting() -> LinkStage.WAITING
        LinkClock.androidAutoError != null -> LinkStage.FAILED
        else -> LinkStage.IDLE
    }

    private fun session(): CarLinkDiagnosticsLayout.Session {
        val stage = stage()
        val attempt = LinkClock.attempt(stage)
        if (stage == LinkStage.IDLE) return CarLinkDiagnosticsLayout.Session()
        val androidAuto = androidAuto()
        val self = androidAuto && AapService.selfMode
        val wireless = !self && if (androidAuto) LegacySettingsPrefs.lastAndroidAutoWireless(activity) else AirPlayPersistence.loadWirelessEnabled(activity)
        val since = if (stage == LinkStage.CONNECTED) LinkClock.connectedSince(androidAuto) else attempt
        val tiles = arrayListOf(
            text(R.string.carlink_diag_tile_engine) to if (androidAuto) "Android Auto" else "CarPlay",
            text(R.string.carlink_diag_tile_transport) to when {
                self -> text(R.string.carlink_diag_transport_self)
                !wireless -> text(R.string.carlink_home_path_usb)
                else -> pathName()
            },
        )
        if (stage == LinkStage.CONNECTED) tiles += pictureTiles(androidAuto, since)
        if (stage == LinkStage.CONNECTED) tiles += audioTiles(androidAuto, since)
        if (wireless) tiles += wifiTiles()
        return CarLinkDiagnosticsLayout.Session(
            stage = stage,
            phone = if (androidAuto) LegacySettingsPrefs.androidPhoneName(activity) ?: "Android" else DiPlayPreferences.phoneName(activity).takeIf { wireless } ?: "iPhone",
            since = since,
            error = LinkClock.androidAutoError.takeIf { stage == LinkStage.FAILED },
            tiles = tiles,
        )
    }

    private fun pathName() = text(when (LegacySessionSettings.path(activity)) {
        LegacyWirelessPath.WIFI_DIRECT -> R.string.carlink_home_net_direct
        LegacyWirelessPath.CAR_HOTSPOT -> R.string.carlink_home_net_hotspot
        LegacyWirelessPath.SAME_WIFI -> R.string.carlink_settings_method_same_wifi
    })

    private fun pictureTiles(androidAuto: Boolean, since: Long?): List<Pair<String, String>> {
        val missing = text(R.string.carlink_status_unavailable)
        val now = System.currentTimeMillis()
        val figures: LinkFigures? = LegacyConnectionLog.figures(log, androidAuto, wallClock(since), now)
        val stopped = figures?.stopped(now) == true
        fun rate(value: Int?, unit: Int) = if (stopped) text(R.string.carlink_status_picture_background) else value?.let { text(unit, it) } ?: missing
        val size = if (androidAuto) runCatching { App.provide(activity).videoDecoder.let { it.videoWidth to it.videoHeight } }.getOrNull()
            else CarPlayBackgroundSession.snapshot()?.let { it.width to it.height }
        val fps = if (androidAuto) runCatching { App.provide(activity).settings.fpsLimit }.getOrNull() else AirPlayPersistence.loadFps(activity)
        return buildList {
            add(text(R.string.carlink_status_resolution) to (size?.takeIf { it.first > 0 }?.let { ltrValue("${it.first}×${it.second}") } ?: missing))
            add(text(R.string.carlink_status_fps) to (fps?.let { text(R.string.carlink_status_fps_value, it) } ?: missing))
            add(text(R.string.carlink_status_incoming_fps) to rate(figures?.incomingFps, R.string.carlink_status_fps_value))
            add(text(R.string.carlink_status_codec) to (figures?.codec?.let(::ltrValue) ?: missing))
            add(text(R.string.carlink_status_decoder) to (figures?.decoder?.let {
                text(if (LegacyChecks.isSoftwareName(it)) R.string.carlink_status_decoder_software else R.string.carlink_status_decoder_hardware, ltrValue(it))
            } ?: missing))
            add(text(R.string.carlink_status_dropped) to (figures?.dropped?.toString() ?: missing))
            // The Android Auto receiver does not measure these.
            if (!androidAuto) {
                add(text(R.string.carlink_status_late) to (figures?.late?.toString() ?: missing))
                add(text(R.string.carlink_status_decode_latency) to (figures?.decodeMs?.let { text(R.string.carlink_status_latency_value, it) } ?: missing))
                add(text(R.string.carlink_status_bitrate) to rate(figures?.bitrateKbps, R.string.carlink_status_bitrate_value))
            }
        }
    }

    private fun wallClock(since: Long?) = since?.let { System.currentTimeMillis() - (SystemClock.elapsedRealtime() - it) }

    private fun audioTiles(androidAuto: Boolean, since: Long?): List<Pair<String, String>> {
        val missing = text(R.string.carlink_status_unavailable)
        val audio = LegacyConnectionLog.audio(log, androidAuto, wallClock(since))
        val playing = audio?.playing.orEmpty().joinToString(text(R.string.carlink_status_list_separator)) {
            text(when (it) {
                AudioKind.MEDIA -> R.string.carlink_status_audio_media
                AudioKind.NAVIGATION -> R.string.carlink_status_audio_nav
                AudioKind.VOICE -> R.string.carlink_status_audio_voice
                AudioKind.CALL -> R.string.carlink_status_audio_call
            })
        }
        return buildList {
            add(text(R.string.carlink_status_audio) to playing.ifEmpty { missing })
            add(text(R.string.carlink_status_sample_rate) to (audio?.sampleRate?.let { text(R.string.carlink_status_sample_rate_value, it) } ?: missing))
            // The Android Auto receiver does not measure its buffer.
            if (!androidAuto) add(text(R.string.carlink_status_audio_buffer) to
                (audio?.bufferMillis?.let { text(R.string.carlink_status_buffer_value, it) } ?: missing))
        }
    }

    /** Only on the shared Wi-Fi: with the hotspot or Wi-Fi Direct this screen is not a client with a signal of its own. */
    private fun wifiTiles(): List<Pair<String, String>> {
        if (LegacySessionSettings.path(activity) != LegacyWirelessPath.SAME_WIFI) return emptyList()
        @Suppress("DEPRECATION")
        val wifi = runCatching { (activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo }.getOrNull()
            ?.takeIf { it.networkId != -1 || it.linkSpeed > 0 } ?: return emptyList()
        return buildList {
            if (Build.VERSION.SDK_INT >= 21 && wifi.frequency > 0) add(text(R.string.carlink_status_wifi_band) to
                text(if (wifi.frequency < 3000) R.string.carlink_status_band_24 else R.string.carlink_status_band_5))
            if (wifi.linkSpeed > 0) add(text(R.string.carlink_status_wifi_speed) to text(R.string.carlink_status_speed_value, wifi.linkSpeed))
            if (wifi.rssi in -126..-1) add(text(R.string.carlink_status_wifi_rssi) to ltrValue(text(R.string.carlink_status_rssi_value, wifi.rssi)))
        }
    }

    // ---------------------------------------------------------------- buttons

    private fun fix(fix: CheckFix) {
        when (fix) {
            is CheckFix.ConnectionSettings -> callbacks.onConnectionSettings()
            is CheckFix.Screen -> open(fix.intent)
            // Android stops showing its question after a refusal; the app's page can always grant it.
            is CheckFix.Permissions -> if (Build.VERSION.SDK_INT < 23 || !asked.addAll(fix.names)) open(LegacyChecks.appPage(activity.packageName))
                else callbacks.onPermissions(fix.names.toTypedArray())
        }
    }

    /** Head units often leave system pages out; the app's own page or the settings' first page is always there. */
    private fun open(intent: Intent) {
        for (target in listOf(intent, LegacyChecks.appPage(activity.packageName), Intent(android.provider.Settings.ACTION_SETTINGS))) {
            if (runCatching { activity.startActivity(target) }.isSuccess) return
        }
    }

    private fun fullReport(): String = LegacyConnectionLog.report(activity, buildString {
        append(header())
        appendLine()
        appendLine("=== Checks ===")
        checks.forEach { appendLine("${it.status}  ${it.title}" + if (it.fix != null && it.detail != null) " — ${it.detail}" else "") }
    }, phoneNames())

    private fun phoneNames() = DiPlayPreferences.knownPhones(activity).flatMap { listOfNotNull(it.name, it.alias) } +
        listOfNotNull(LegacySettingsPrefs.androidPhoneName(activity))

    /** Saves the file first: many head units have nothing to share it with. */
    private fun share() {
        val name = "carlink-connection-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        background({ runCatching { DiagnosticExportStore.saveWithoutPicker(activity, name, fullReport()) }.getOrNull() }) { saved ->
            if (saved == null) {
                toast(text(R.string.carlink_diag_log_save_failed))
                return@background
            }
            toast(text(R.string.carlink_diag_log_saved, ltrValue(saved.copyPaths.firstOrNull() ?: saved.savedPath ?: "Downloads/CarLinkBox Lite/$name")))
            runCatching {
                activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, text(R.string.carlink_diag_log_share_subject))
                    putExtra(Intent.EXTRA_STREAM, saved.uri)
                    clipData = ClipData.newRawUri(name, saved.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, text(R.string.carlink_diag_log_share_chooser)))
            }
        }
    }

    private fun testCallAudio() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view.setCallTest(text(R.string.carlink_diag_call_test_permission), running = false)
            return
        }
        view.setCallTest(null, running = true)
        val gain = LegacySettingsPrefs.micGainDb(activity)
        val asMedia = LegacySettingsPrefs.callAudioAsMedia(activity)
        // Its own thread: the log and the checks go on during the ten seconds.
        Thread({
            val result = runCatching {
                CallAudioTest.run(gain, asMedia, { closed }) { phase ->
                    main.post {
                        if (!closed) view.setCallTest(text(if (phase == CallAudioTest.Phase.RECORDING) R.string.carlink_diag_call_test_recording
                            else R.string.carlink_diag_call_test_playing), running = true)
                    }
                }
            }.getOrDefault(CallAudioTest.Result(CallAudioTest.Outcome.FAILED))
            main.post {
                if (!closed) view.setCallTest(when (result.outcome) {
                    CallAudioTest.Outcome.DONE -> text(R.string.carlink_diag_call_test_result, result.peakPercent)
                    CallAudioTest.Outcome.CLIPPED -> text(R.string.carlink_diag_call_test_clipped)
                    CallAudioTest.Outcome.SILENT -> text(R.string.carlink_diag_call_test_silent)
                    CallAudioTest.Outcome.FAILED -> text(R.string.carlink_diag_call_test_failed)
                }, running = false)
            }
        }, "carlink-call-test").start()
    }

    /** The whole log on a phone that shares a network with this screen, through a page this screen serves. */
    private fun showLogPage() {
        val config = activity.resources.configuration
        val texts = FullLogPage.Texts(
            language = @Suppress("DEPRECATION") config.locale.language.ifEmpty { "en" },
            rtl = config.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL,
            title = text(R.string.carlink_fulllog_title), hint = text(R.string.carlink_fulllog_page_hint),
            copy = text(R.string.carlink_fulllog_page_copy), copied = text(R.string.carlink_fulllog_page_copied),
            copyFailed = text(R.string.carlink_fulllog_page_copy_failed), download = text(R.string.carlink_fulllog_page_download),
            loading = text(R.string.carlink_fulllog_page_loading), loadFailed = text(R.string.carlink_fulllog_page_load_failed))
        page?.stop()
        background({
            val addresses = FullLogPage.addresses()
            val fresh = if (addresses.isEmpty()) null else FullLogPage(FullLogPage.page(texts), onIdle = { main.post { pageSheet?.close() } })
            val urls = if (fresh?.start() != null) addresses.map(fresh::url) else emptyList()
            // Left meanwhile: nobody else would stop it.
            if (closed) fresh?.stop()
            Triple(addresses.isEmpty(), fresh, urls)
        }) { (noNetwork, fresh, urls) ->
            if (fresh == null || urls.isEmpty()) {
                CarLinkSheet(activity, text(R.string.carlink_fulllog_title), text(if (noNetwork) R.string.carlink_fulllog_no_network else R.string.carlink_fulllog_failed))
                    .button(text(R.string.carlink_fulllog_retry)) { showLogPage(); true }
                    .button(text(R.string.carlink_report_action)) { showCode(issueLink(session(), "")); true }
                    .button(text(R.string.carlink_diag_log_copy)) { copy(); true }
                    .show()
                return@background
            }
            page = fresh
            val sheet = CarLinkSheet(activity, text(R.string.carlink_fulllog_title), text(R.string.carlink_fulllog_body))
            pageSheet = sheet
                .qrContent(qrCode(urls.first(), sheet.qrSize()), text(R.string.carlink_fulllog_qr_a11y),
                    buildList {
                        add(ltrValue(urls.first()))
                        if (urls.size > 1) add(text(R.string.carlink_fulllog_other, urls.drop(1).joinToString("  ·  ", transform = ::ltrValue)))
                        add(text(R.string.carlink_fulllog_privacy) + "\n" + text(R.string.carlink_fulllog_stops))
                    },
                    logTitle = text(R.string.carlink_diag_log_title), log = "")
                .button(text(R.string.carlink_report_done))
                .button(text(R.string.carlink_diag_log_copy)) { copy(); false }
                .onClosed { fresh.stop(); if (page === fresh) { page = null; pageSheet = null } }
            pageSheet?.show()
            background({
                val report = fullReport()
                fresh.complete(report)
                val recent = report.substringAfter("=== Connection log ===", report).trim()
                recent.lineSequence().take(150).joinToString("\n").take(30_000)
            }) { recent -> sheet.updateLog(recent) }
        }
    }

    private fun copy() = background({ LegacyConnectionLog.clip(fullReport()) }) { report ->
        // Some Android 4.4 head units have a clipboard that throws.
        val copied = runCatching {
            (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("CarLinkBox Lite", report))
        }.isSuccess
        toast(text(if (copied) R.string.carlink_diag_log_copied else R.string.carlink_diag_log_save_failed))
    }

    /** A new issue in the owner's repository with the details filled in; the driver reads it and sends it. */
    private fun report() {
        val session = session()
        val problems = log.filter { it.isProblem }.take(8).asReversed().joinToString("\n") { it.source.tag + " " + it.level + " " + it.text.take(200) }
        val link = issueLink(session, LegacyConnectionLog.hide(problems, phoneNames()))
        val sheet = CarLinkSheet(activity, text(R.string.carlink_report_title))
        // Many head units have no usable browser, and some browsers answer without opening the page:
        // the phone can always scan the report, as soon as this window opens.
        sheet.qrContent(qrCode(link, sheet.qrSize(), issueLink(session, "")), text(R.string.carlink_report_qr_a11y),
            listOf(R.string.carlink_report_intro, R.string.carlink_report_public, R.string.carlink_report_sign_in, R.string.carlink_report_full_log)
                .map { text(it) })
            .button(text(R.string.carlink_report_open)) {
                if (runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }.isFailure) showCode(issueLink(session, ""))
                true
            }
            .button(text(R.string.carlink_report_cancel))
            .show()
    }

    private fun issueLink(session: CarLinkDiagnosticsLayout.Session, problems: String): String {
        val active = session.stage != LinkStage.IDLE
        val engine = if (active) session.tiles[0].second else if (LegacySettingsPrefs.selectedEngine(activity) == LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
            "Android Auto" else "CarPlay"
        return Uri.parse(BuildConfig.CARLINK_REPOSITORY_URL + "/issues/new").buildUpon()
            .appendQueryParameter("template", "bug_report.yml")
            .appendQueryParameter("title", "CarLinkBox Lite ${BuildConfig.CARLINK_LEGACY_VERSION_NAME}: $engine")
            .appendQueryParameter("version", "${BuildConfig.CARLINK_LEGACY_VERSION_NAME} (${BuildConfig.CARLINK_LEGACY_VERSION_CODE})")
            .appendQueryParameter("screen", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, " +
                activity.resources.displayMetrics.let { "${it.widthPixels}x${it.heightPixels}" })
            .appendQueryParameter("projection", engine)
            .apply {
                if (active) appendQueryParameter("connection", session.tiles[1].second)
                val error = session.error?.let(DiagnosticRedactor::redact)
                if (error != null) appendQueryParameter("what_happened", error)
                if (problems.isNotEmpty()) appendQueryParameter("log", problems)
            }.build().toString()
    }

    /** No browser on this screen: the phone opens the report instead. */
    private fun showCode(link: String) {
        val sheet = CarLinkSheet(activity, text(R.string.carlink_report_qr_title), text(R.string.carlink_report_qr_body))
        sheet.qrContent(qrCode(link, sheet.qrSize()), text(R.string.carlink_report_qr_a11y), emptyList())
            .button(text(R.string.carlink_report_done))
            .show()
    }

    private fun qrCode(link: String, size: Int, fallback: String? = null): Bitmap = CarLinkQr.bitmap(link, size, fallback)

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    private fun text(id: Int, vararg args: Any): String = if (args.isEmpty()) activity.getString(id) else activity.getString(id, *args)

    private companion object { const val LOG_MILLIS = 2_000L }
}

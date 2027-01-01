package com.carlink.app.ui.diagnostics

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.diagnostics.FullLogOnPhone
import com.carlink.app.ui.CarLinkViewModel
import com.carlink.app.ui.components.QrCode
import com.carlink.app.ui.components.ltr
import com.carlink.app.ui.theme.CarLinkTokens
import com.shilapi.xcertplay.backup.SettingsBackupServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.carlink.app.ui.premium.RoundGlassIconButton
import com.carlink.app.ui.premium.appChromeInsets
import com.carlink.app.ui.theme.UiProfile

/** What the QR-for-the-full-log sheet shows ([FullLogQrSheet]). */
internal sealed interface FullLogQrUi {
    data object Preparing : FullLogQrUi
    data class Ready(val endpoint: FullLogOnPhone.Endpoint) : FullLogQrUi
    data object NoNetwork : FullLogQrUi
    data object Failed : FullLogQrUi
}

/** The page's words in the stereo's language ([FullLogOnPhone.PageTexts]). */
internal fun fullLogPageTexts(context: Context): FullLogOnPhone.PageTexts {
    val locale = context.resources.configuration.locales[0]
    return FullLogOnPhone.PageTexts(
        lang = locale.language.ifEmpty { "en" },
        rtl = android.text.TextUtils.getLayoutDirectionFromLocale(locale) == android.view.View.LAYOUT_DIRECTION_RTL,
        title = context.getString(R.string.carlink_fulllog_title),
        hint = context.getString(R.string.carlink_fulllog_page_hint),
        copy = context.getString(R.string.carlink_fulllog_page_copy),
        copied = context.getString(R.string.carlink_fulllog_page_copied),
        copyFailed = context.getString(R.string.carlink_fulllog_page_copy_failed),
        download = context.getString(R.string.carlink_fulllog_page_download),
        loading = context.getString(R.string.carlink_fulllog_page_loading),
        loadFailed = context.getString(R.string.carlink_fulllog_page_load_failed),
    )
}

/**
 * Diagnostics › QR for the full log: exports the full log (cleaned, on an IO thread), starts the
 * phone page ([FullLogOnPhone]) and shows its sheet. The page stops when the sheet closes, when the
 * screen leaves composition, or after ten idle minutes (the sheet then closes too).
 * [onReport] is the short GitHub QR code, the fallback without a network.
 */
@Composable
internal fun rememberFullLogOnPhone(vm: CarLinkViewModel, onReport: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf<FullLogQrUi?>(null) }
    var session by remember { mutableStateOf<FullLogOnPhone.Session?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var preview by remember { mutableStateOf<FullLogPreview>(FullLogPreview.Loading) }

    fun close() {
        attempt++
        session?.stop()
        session = null
        ui = null
        preview = FullLogPreview.Loading
    }

    fun open() {
        session?.stop()
        session = null
        val mine = ++attempt
        ui = FullLogQrUi.Preparing
        preview = FullLogPreview.Loading
        val texts = fullLogPageTexts(context)
        scope.launch {
            // The QR code holds only the page's link, so the page starts first and the log (engine logs,
            // the Bluetooth probe and two logcat dumps) is exported afterwards, while the code is shown.
            val pending = FullLogOnPhone.PendingLog()
            val started = withContext(Dispatchers.IO) {
                runCatching {
                    FullLogOnPhone.startPending(pending, texts, SettingsBackupServer.addressCandidates(),
                        onIdle = { scope.launch(Dispatchers.Main) { if (attempt == mine) close() } })
                }.getOrDefault(FullLogOnPhone.Start.Failed)
            }
            if (started is FullLogOnPhone.Start.Started) {
                scope.launch(Dispatchers.IO) {
                    val exported = runCatching { exportCleanLog(context, vm::savedSecrets) }
                    pending.complete(exported.getOrElse { "The full log could not be prepared (${it.javaClass.simpleName})." })
                    val shown: FullLogPreview = exported.mapCatching { FullLogPreview.Shown(fullLogPreview(it)) }
                        .getOrDefault(FullLogPreview.Failed)
                    withContext(Dispatchers.Main) {
                        if (attempt == mine) preview = shown
                    }
                }
            }
            if (attempt != mine) {
                // Closed while the log was being prepared.
                (started as? FullLogOnPhone.Start.Started)?.session?.stop()
                return@launch
            }
            ui = when (started) {
                is FullLogOnPhone.Start.Started -> { session = started.session; FullLogQrUi.Ready(started.session.endpoint) }
                FullLogOnPhone.Start.NoNetwork -> FullLogQrUi.NoNetwork
                FullLogOnPhone.Start.Failed -> FullLogQrUi.Failed
            }
        }
    }

    DisposableEffect(Unit) { onDispose { session?.stop() } }

    ui?.let { shown ->
        FullLogQrSheet(shown,
            onRetry = { open() },
            onReport = { close(); onReport() },
            onCopyLog = { scope.launch { copyConnectionLog(context, vm::savedSecrets) } },
            onDone = { close() },
            log = preview)
    }
    return remember(vm) { { if (ui == null) open() } }
}

/**
 * The QR code of the stereo's own page with the full log, and a preview of the cleaned connection
 * log. A centered window: beside the QR code on wide screens, below it on narrow or portrait ones.
 */
@Composable
internal fun FullLogQrSheet(
    ui: FullLogQrUi,
    onRetry: () -> Unit,
    onReport: () -> Unit,
    onCopyLog: () -> Unit,
    onDone: () -> Unit,
    log: FullLogPreview = FullLogPreview.Loading,
) {
    val scheme = MaterialTheme.colorScheme
    // Every string is read here, before the sheet's dialog window: that window has its own Compose root,
    // which takes the context of the activity.
    val title = stringResource(R.string.carlink_fulllog_title)
    val close = stringResource(R.string.carlink_about_close)
    val ready = ui as? FullLogQrUi.Ready
    val preparing = stringResource(R.string.carlink_fulllog_preparing)
    val body = stringResource(R.string.carlink_fulllog_body)
    val a11y = stringResource(R.string.carlink_fulllog_qr_a11y)
    val others = ready?.endpoint?.otherUrls?.takeIf { it.isNotEmpty() }
        ?.let { urls -> stringResource(R.string.carlink_fulllog_other, urls.joinToString("  ·  ") { ltr(it) }) }
    val privacy = stringResource(R.string.carlink_fulllog_privacy)
    val stops = stringResource(R.string.carlink_fulllog_stops)
    val noNetwork = stringResource(R.string.carlink_fulllog_no_network)
    val failed = stringResource(R.string.carlink_fulllog_failed)
    val retry = stringResource(R.string.carlink_fulllog_retry)
    val report = stringResource(R.string.carlink_report_action)
    val copy = stringResource(R.string.carlink_diag_log_copy)
    val done = stringResource(R.string.carlink_report_done)
    val logTitle = stringResource(R.string.carlink_diag_log_title)
    val logLoading = stringResource(R.string.carlink_fulllog_preparing)
    val logFailed = stringResource(R.string.carlink_fulllog_preview_failed)
    val logEmpty = stringResource(R.string.carlink_diag_log_empty_title)
    val logText = when (log) {
        FullLogPreview.Loading -> logLoading
        FullLogPreview.Failed -> logFailed
        is FullLogPreview.Shown -> log.text.ifEmpty { logEmpty }
    }

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val car = CarLinkTokens.profile == UiProfile.CAR
    Dialog(onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalDensity provides density, LocalLayoutDirection provides direction) {
            (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            Box(
                Modifier.fillMaxSize()
                    .background(scheme.scrim.copy(alpha = 0.55f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone),
            ) {
                BoxWithConstraints(
                    Modifier.fillMaxSize().windowInsetsPadding(appChromeInsets()),
                    contentAlignment = Alignment.Center,
                ) {
                    val screenW = maxWidth
                    val screenH = maxHeight
                    // Lite draws this window on a 434 dp short side; the car canvas here is 810 dp.
                    val s = if (car) 810f / 434f
                    else (minOf(screenW, screenH).value / 434f).coerceIn(1f, 1.7f)
                    val wide = screenW > screenH && screenW >= (480 * (if (car) s else 1f)).dp
                    val error = ui == FullLogQrUi.NoNetwork || ui == FullLogQrUi.Failed
                    val desiredWidth = when {
                        ready != null -> if (wide) 760f else 420f
                        error -> if (wide) 600f else 420f
                        else -> 420f
                    }
                    val panelWidth = minOf((desiredWidth * s).dp, (screenW - (16 * s).dp).coerceAtLeast(1.dp))
                    val rtl = direction == LayoutDirection.Rtl
                    val bodyStyle = fullLogStyle(13f * s, if (rtl) TextDirection.Rtl else TextDirection.Ltr)
                    val secondaryStyle = fullLogStyle(12f * s, if (rtl) TextDirection.Rtl else TextDirection.Ltr)
                    val shape = RoundedCornerShape((18 * s).dp)

                    Surface(
                        modifier = Modifier.width(panelWidth).heightIn(max = screenH * 0.92f)
                            .testTag("carlink_full_log_dialog")
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                        shape = shape,
                        color = if (scheme.background.luminance() < 0.5f) scheme.surfaceContainer else scheme.surfaceContainerLow,
                        contentColor = scheme.onSurface,
                        border = BorderStroke(1.dp, CarLinkTokens.colors.hairline),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(
                            start = (20 * s).dp, end = (20 * s).dp, top = (14 * s).dp, bottom = (14 * s).dp,
                        )) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(title,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = (19 * s).sp, lineHeight = (25 * s).sp, fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    modifier = Modifier.weight(1f).semantics {
                                        heading()
                                        liveRegion = LiveRegionMode.Polite
                                    })
                                if (error) {
                                    // The error actions do not include a way back, so keep a visible close button.
                                    RoundGlassIconButton(R.drawable.carlink_ic_close, close, onDone)
                                }
                            }
                            Spacer(Modifier.height((10 * s).dp))

                            val details: @Composable (Modifier) -> Unit = { modifier ->
                                Column(modifier, verticalArrangement = Arrangement.spacedBy((4 * s).dp)) {
                                    Text(body, style = bodyStyle, color = scheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth()
                                        .padding(bottom = (2 * s).dp))
                                    ready?.let {
                                        Text(ltr(it.endpoint.url), style = bodyStyle.copy(textAlign = TextAlign.Start),
                                            color = scheme.onSurface, modifier = Modifier.fillMaxWidth())
                                    }
                                    if (others != null) Text(others, style = secondaryStyle, color = scheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth())
                                    Text(privacy + "\n" + stops, style = secondaryStyle, color = scheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth())
                                }
                            }
                            val headingView: @Composable () -> Unit = {
                                Text(logTitle,
                                    style = bodyStyle.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    modifier = Modifier.fillMaxWidth().padding(top = (6 * s).dp, bottom = (4 * s).dp)
                                        .semantics { heading() })
                            }
                            val logView: @Composable (Modifier) -> Unit = { modifier ->
                                val logShape = RoundedCornerShape((10 * s).dp)
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Box(
                                        modifier.clip(logShape).background(CarLinkTokens.colors.glassFill)
                                            .border(1.dp, CarLinkTokens.colors.hairline, logShape)
                                            .testTag("carlink_full_log_preview")
                                            .verticalScroll(rememberScrollState())
                                            .padding((8 * s).dp),
                                    ) {
                                        Text(logText,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = (11 * s).sp,
                                                lineHeight = (14.5f * s).sp,
                                                textDirection = TextDirection.Ltr,
                                                textAlign = TextAlign.Left,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                            color = scheme.onSurfaceVariant,
                                            modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }

                            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                                if (ready != null) {
                                    val e = ready.endpoint
                                    if (wide) {
                                        val available = maxHeight
                                        val contentH = minOf(screenH * 0.62f, available)
                                        val qr = minOf(screenH * 0.50f, screenW * 0.40f, contentH,
                                            maxWidth * 0.40f).coerceAtLeast(1.dp)
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            QrCode(e.url, qr, a11y, Modifier.testTag("carlink_full_log_qr"), white = true)
                                            Spacer(Modifier.width((16 * s).dp))
                                            Layout(
                                                modifier = Modifier.weight(1f).height(contentH),
                                                content = {
                                                    details(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
                                                    headingView()
                                                    logView(Modifier.fillMaxSize())
                                                },
                                            ) { measurables, constraints ->
                                                val w = constraints.maxWidth
                                                val h = constraints.maxHeight
                                                val d = measurables[0].measure(Constraints(
                                                    minWidth = w, maxWidth = w, maxHeight = (h * 0.65f).toInt()))
                                                val label = measurables[1].measure(Constraints(
                                                    minWidth = w, maxWidth = w, maxHeight = (h - d.height).coerceAtLeast(0)))
                                                val rest = (h - d.height - label.height).coerceAtLeast(0)
                                                val lines = measurables[2].measure(Constraints.fixed(w, rest))
                                                layout(w, h) {
                                                    d.placeRelative(0, 0)
                                                    label.placeRelative(0, d.height)
                                                    lines.placeRelative(0, d.height + label.height)
                                                }
                                            }
                                        }
                                    } else {
                                        val qr = minOf(maxWidth, (380 * s).dp, screenH * 0.36f).coerceAtLeast(1.dp)
                                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            QrCode(e.url, qr, a11y, Modifier.testTag("carlink_full_log_qr"), white = true)
                                            Spacer(Modifier.height((10 * s).dp))
                                            details(Modifier.fillMaxWidth())
                                            headingView()
                                            logView(Modifier.fillMaxWidth().height(screenH * 0.24f))
                                        }
                                    }
                                } else {
                                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                        when (ui) {
                                            FullLogQrUi.Preparing -> Text(preparing, style = bodyStyle, color = scheme.onSurface)
                                            FullLogQrUi.NoNetwork -> Note(R.drawable.carlink_ic_wifi_off, noNetwork)
                                            FullLogQrUi.Failed -> Note(R.drawable.carlink_ic_warning, failed)
                                            is FullLogQrUi.Ready -> Unit
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height((10 * s).dp))
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy((8 * s).dp, Alignment.End),
                                verticalArrangement = Arrangement.spacedBy((8 * s).dp),
                            ) {
                                when (ui) {
                                    FullLogQrUi.NoNetwork, FullLogQrUi.Failed -> {
                                        FullLogButton(retry, onRetry, s, primary = true)
                                        FullLogButton(report, onReport, s)
                                        FullLogButton(copy, onCopyLog, s)
                                    }
                                    else -> {
                                        FullLogButton(done, onDone, s, primary = true)
                                        FullLogButton(copy, onCopyLog, s)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The log shown beside the QR code, taken only from the cleaned export. */
internal sealed interface FullLogPreview {
    data object Loading : FullLogPreview
    data object Failed : FullLogPreview
    data class Shown(val text: String) : FullLogPreview
}

@Composable
private fun fullLogStyle(size: Float, direction: TextDirection): TextStyle =
    MaterialTheme.typography.bodyMedium.copy(
        fontSize = size.sp,
        lineHeight = (size * 1.32f).sp,
        textAlign = TextAlign.Start,
        textDirection = direction,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

/** Compact pill for this window, in the app's own colors. */
@Composable
private fun FullLogButton(text: String, onClick: () -> Unit, s: Float, primary: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = maxOf((40 * s).dp, if (CarLinkTokens.profile == UiProfile.CAR) 0.dp else 48.dp))
            .clip(CircleShape)
            .background(if (primary) scheme.primary else CarLinkTokens.colors.glassFill)
            .then(if (primary) Modifier else Modifier.border(1.dp, CarLinkTokens.colors.hairline, CircleShape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = (16 * s).dp, vertical = (7 * s).dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = (14 * s).sp, lineHeight = (18 * s).sp, fontWeight = FontWeight.Bold),
            color = if (primary) scheme.onPrimary else scheme.onSurface,
            textAlign = TextAlign.Center)
    }
}


/** A running page for previews and the screenshot gallery: the car hotspot address and a second one on Wi-Fi. */
internal fun previewFullLogReady() = FullLogQrUi.Ready(
    FullLogOnPhone.Endpoint(
        url = "http://192.168.43.1:41837/b/3f9a1c7e5d2b8a40/",
        otherUrls = listOf("http://192.168.1.37:41837/b/3f9a1c7e5d2b8a40/"),
    ),
)

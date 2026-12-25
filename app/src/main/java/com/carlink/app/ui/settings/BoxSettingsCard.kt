package com.carlink.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.carlink.app.R
import androidx.compose.foundation.layout.height
import com.carlink.app.ui.premium.IonButton
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import com.shilapi.xcertplay.airplay.AiBoxSettings

/** Per-box switches and settings; read on the next matching USB-box session. */
@Composable
internal fun BoxSettingsCard() {
    val context = LocalContext.current
    var aiFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context)) }
    var autoKitFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context, autoKit = true)) }
    var codec by remember { mutableStateOf(AiBoxVideoProfile.codec(context)) }
    var recovery by remember { mutableStateOf(AiBoxVideoProfile.recovery(context)) }
    var aiBoxOn by remember { mutableStateOf(AiBoxVideoProfile.aiBoxEnabled(context)) }
    var autoKitOn by remember { mutableStateOf(AiBoxVideoProfile.autoKitEnabled(context)) }
    var sheet by remember { mutableStateOf("") }
    var aiSize by remember { mutableStateOf(AiBoxSettings.widthMm(context)) }
    var aiCallDb by remember { mutableStateOf(AiBoxSettings.callLevelDb(context)) }
    var aiMicDb by remember { mutableStateOf(AiBoxSettings.micGainDb(context)) }
    var kitCallDb by remember { mutableStateOf(com.carlink.core.autokit.AutoKitBoxAudio.callLevelDb(context)) }
    var kitMicDb by remember { mutableStateOf(com.carlink.core.autokit.AutoKitBoxAudio.micGainDb(context)) }
    // CarLink 10186: CarPlay size through the box, as direct CarPlay's CarPlay size
    var kitSize by remember { mutableStateOf(com.carlink.core.autokit.AutoKitCarPlaySize.widthMm(context)) }
    // CarLink 10186: Android Auto size through the box, direct Android Auto's DPI choices
    var kitFloating by remember { mutableStateOf(com.carlink.core.autokit.AutoKitFloatingButton.enabled(context)) } // CarLink 10188
    var kitDpi by remember { mutableStateOf(com.carlink.core.autokit.AutoKitAndroidAutoDpi.dpi(context)) }
    // CarLink 10175: the AutoKit box's version as it last sent it; display only.
    val boxVersion = remember(sheet) { com.carlink.core.autokit.AutoKitBoxInfo.version(context) }
    // CarLink 10162: the AI Box USB grant needs this app's ADB key when no permission dialog appears.
    var adb by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun checkAdb(ask: Boolean) {
        adb = "CHECKING"
        scope.launch {
            adb = withContext(Dispatchers.IO) { com.shilapi.xcertplay.transport.AiBoxUsbAdbPermission.adbAccess(context, ask) }
            com.carlink.core.diagnostics.EventLog.add("AIBox-USB", "ADB key check ask=$ask result=$adb")
        }
    }
    LaunchedEffect(aiBoxOn) { if (aiBoxOn) checkAdb(ask = false) }
    val next = stringResource(R.string.carlink_box_next_connection)
    val auto = stringResource(R.string.carlink_box_codec_auto)
    val asDirect = stringResource(R.string.carlink_box_size_auto_direct)
    val sizeLabels = mapOf(
        com.carlink.core.autokit.AutoKitCarPlaySize.AUTO to asDirect, // CarLink 10187
        com.carlink.core.autokit.AutoKitCarPlaySize.LARGE to stringResource(R.string.carlink_box_size_large),
        com.carlink.core.autokit.AutoKitCarPlaySize.MEDIUM to stringResource(R.string.carlink_box_size_medium),
        com.carlink.core.autokit.AutoKitCarPlaySize.SMALL to stringResource(R.string.carlink_box_size_small),
    )
    val wide = stringResource(R.string.carlink_box_aa_dpi_wide)
    fun dpiLabel(dpi: Int) = when (dpi) {
        com.carlink.core.autokit.AutoKitAndroidAutoDpi.AUTO -> asDirect // CarLink 10187
        com.carlink.core.autokit.AutoKitAndroidAutoDpi.WIDE -> wide
        else -> "$dpi DPI"
    }
    fun codecLabel(key: String) = when (key) {
        AiBoxVideoProfile.AVC -> "H.264 / AVC"
        else -> "H.265 / HEVC"
    }

    // CarLink: each box has its own switch, on by default in the trial. Off = the box is not
    // recognised at all; its settings show only while it is on.
    GlassGroup(header = { GroupHeader("AI Box", icon = R.drawable.carlink_ic_usb) }) {
        SwitchRow(stringResource(R.string.carlink_box_aibox_enable), aiBoxOn,
            { aiBoxOn = it; AiBoxVideoProfile.setEnabled(context, autoKit = false, enabled = it) },
            description = stringResource(R.string.carlink_box_aibox_enable_detail))
        if (aiBoxOn) {
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_fps), "$aiFps FPS",
                { sheet = "aibox" }, description = next)
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_codec), codecLabel(codec),
                { sheet = "codec" }, description = next)
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_carplay_size), sizeLabels.getValue(aiSize),
                { sheet = "aibox-size" }, description = stringResource(R.string.carlink_box_aibox_size_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_call_level), levelLabel(aiCallDb),
                { sheet = "aibox-call" }, description = stringResource(R.string.carlink_box_aibox_call_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_mic_level), levelLabel(aiMicDb),
                { sheet = "aibox-mic" }, description = stringResource(R.string.carlink_box_aibox_mic_detail))
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_adb), { if (adb != "CHECKING") checkAdb(ask = true) },
                stringResource(R.string.carlink_box_adb_detail), value = when (adb) {
                    "READY" -> stringResource(R.string.carlink_box_adb_ready)
                    "NOT_APPROVED" -> stringResource(R.string.carlink_box_adb_not_approved)
                    "UNREACHABLE", "UNSUPPORTED" -> stringResource(R.string.carlink_box_adb_unavailable)
                    else -> stringResource(R.string.carlink_box_adb_checking)
                })
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_guard), recovery,
                { recovery = it; AiBoxVideoProfile.setRecovery(context, it) },
                description = stringResource(R.string.carlink_box_guard_detail))
        }
    }
    GlassGroup(header = { GroupHeader("AutoKit", icon = R.drawable.carlink_ic_usb) }) {
        SwitchRow(stringResource(R.string.carlink_box_autokit_enable), autoKitOn,
            { autoKitOn = it; AiBoxVideoProfile.setEnabled(context, autoKit = true, enabled = it) },
            description = stringResource(R.string.carlink_box_autokit_enable_detail))
        if (autoKitOn) {
            GroupDivider()
            // CarLink 10188: the box's own floating button over its screen
            SwitchRow(stringResource(R.string.carlink_box_floating), kitFloating,
                { kitFloating = it; com.carlink.core.autokit.AutoKitFloatingButton.setEnabled(context, it) },
                description = stringResource(R.string.carlink_box_floating_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_fps), "$autoKitFps FPS",
                { sheet = "autokit" }, description = next)
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_autokit_open), {
                if (!com.carlink.core.autokit.AutoKitRoute.openAttached(context))
                    android.widget.Toast.makeText(context, R.string.carlink_box_autokit_not_attached, android.widget.Toast.LENGTH_LONG).show()
            }, stringResource(R.string.carlink_box_autokit_open_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_carplay_size), sizeLabels.getValue(kitSize),
                { sheet = "autokit-size" }, description = stringResource(R.string.carlink_box_carplay_size_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aa_dpi), dpiLabel(kitDpi),
                { sheet = "autokit-dpi" }, description = stringResource(R.string.carlink_box_aa_dpi_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_call_level), levelLabel(kitCallDb),
                { sheet = "autokit-call" }, description = stringResource(R.string.carlink_box_call_level_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_mic_level), levelLabel(kitMicDb),
                { sheet = "autokit-mic" }, description = stringResource(R.string.carlink_box_mic_level_detail))
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_codec), { sheet = "info" },
                stringResource(R.string.carlink_box_autokit_codec_detail), value = auto)
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_info_title), { sheet = "autokit-info" },
                stringResource(R.string.carlink_box_info_detail),
                value = boxVersion ?: stringResource(R.string.carlink_box_version_unknown))
        }
    }
    if (sheet == "aibox" || sheet == "autokit") {
        val kit = sheet == "autokit"
        ChoiceSheet(
            title = (if (kit) "AutoKit" else "AI Box") + " · " + stringResource(R.string.carlink_box_fps),
            body = next, nextConnection = true,
            options = listOf(24, 30, 60).map { Preset(it, "$it FPS") },
            selected = if (kit) autoKitFps else aiFps,
            onSelect = { fps ->
                AiBoxVideoProfile.setFps(context, fps, kit)
                if (kit) autoKitFps = fps else aiFps = fps
                sheet = ""
            },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-size") {
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_carplay_size),
            body = stringResource(R.string.carlink_box_aibox_size_detail), nextConnection = true,
            options = AiBoxSettings.SIZE_CHOICES.map { Preset(it, sizeLabels.getValue(it)) },
            selected = aiSize,
            onSelect = { mm -> AiBoxSettings.setWidthMm(context, mm); aiSize = mm; sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-call" || sheet == "aibox-mic") {
        val call = sheet == "aibox-call"
        ChoiceSheet(
            title = "AI Box · " + stringResource(if (call) R.string.carlink_box_call_level else R.string.carlink_box_mic_level),
            body = stringResource(if (call) R.string.carlink_box_aibox_call_detail else R.string.carlink_box_aibox_mic_detail),
            nextConnection = true,
            options = (if (call) AiBoxSettings.CALL_CHOICES else AiBoxSettings.MIC_CHOICES).map { Preset(it, levelLabel(it)) },
            selected = if (call) aiCallDb else aiMicDb,
            onSelect = { db ->
                if (call) { AiBoxSettings.setCallLevelDb(context, db); aiCallDb = db }
                else { AiBoxSettings.setMicGainDb(context, db); aiMicDb = db }
                sheet = ""
            },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "autokit-call" || sheet == "autokit-mic") {
        val call = sheet == "autokit-call"
        ChoiceSheet(
            title = "AutoKit · " + stringResource(if (call) R.string.carlink_box_call_level else R.string.carlink_box_mic_level),
            body = stringResource(if (call) R.string.carlink_box_call_level_detail else R.string.carlink_box_mic_level_detail),
            nextConnection = true,
            options = (if (call) com.carlink.core.autokit.AutoKitBoxAudio.CALL_CHOICES
                else com.carlink.core.autokit.AutoKitBoxAudio.MIC_CHOICES).map { Preset(it, levelLabel(it)) },
            selected = if (call) kitCallDb else kitMicDb,
            onSelect = { db ->
                if (call) { com.carlink.core.autokit.AutoKitBoxAudio.setCallLevelDb(context, db); kitCallDb = db }
                else { com.carlink.core.autokit.AutoKitBoxAudio.setMicGainDb(context, db); kitMicDb = db }
                sheet = ""
            },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "autokit-size") {
        BoxSizeSheet(
            title = "AutoKit · " + stringResource(R.string.carlink_box_carplay_size),
            body = stringResource(R.string.carlink_box_carplay_size_detail),
            options = com.carlink.core.autokit.AutoKitCarPlaySize.CHOICES.map { Preset(it, sizeLabels.getValue(it)) },
            selected = kitSize,
            onSelect = { mm -> com.carlink.core.autokit.AutoKitCarPlaySize.setWidthMm(context, mm); kitSize = mm },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "autokit-dpi") {
        BoxSizeSheet(
            title = "AutoKit · " + stringResource(R.string.carlink_box_aa_dpi),
            body = stringResource(R.string.carlink_box_aa_dpi_detail),
            options = com.carlink.core.autokit.AutoKitAndroidAutoDpi.CHOICES.map { Preset(it, dpiLabel(it)) },
            selected = kitDpi,
            onSelect = { d -> com.carlink.core.autokit.AutoKitAndroidAutoDpi.setDpi(context, d); kitDpi = d },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "codec") {
        ChoiceSheet(
            title = stringResource(R.string.carlink_box_codec),
            body = stringResource(R.string.carlink_box_codec_detail), nextConnection = true,
            options = listOf(AiBoxVideoProfile.HEVC, AiBoxVideoProfile.AVC).map { Preset(it, codecLabel(it)) },
            selected = codec,
            onSelect = { codec = it; AiBoxVideoProfile.setCodec(context, it); sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "info") {
        ChoiceSheet(
            title = "AutoKit · " + stringResource(R.string.carlink_box_codec),
            body = stringResource(R.string.carlink_box_autokit_codec_detail), nextConnection = false,
            options = listOf(Preset("auto", auto)), selected = "auto",
            onSelect = { sheet = "" }, onDismiss = { sheet = "" },
        )
    }
    if (sheet == "autokit-info") {
        // CarLink 10186: the box's information only, as it sent it; nothing about updating it (owner's request)
        val unknown = stringResource(R.string.carlink_box_version_unknown)
        fun detail(key: String) = com.carlink.core.autokit.AutoKitBoxInfo.detail(context, key) ?: unknown
        val body = listOf(
            stringResource(R.string.carlink_box_info_version, boxVersion ?: unknown),
            stringResource(R.string.carlink_box_info_model, detail("productType")),
            stringResource(R.string.carlink_box_info_hardware, detail("hwVersion")),
            stringResource(R.string.carlink_box_info_type, detail("boxType")),
        ).joinToString("\n")
        SettingsSheet({ sheet = "" }) {
            SheetTitle(title = "AutoKit · " + stringResource(R.string.carlink_box_info_title), body = body, nextConnection = false)
        }
    }
}

/** CarLink 10187: the AutoKit box's Wi-Fi name; empty keeps the box's own. Only names the box can take safely. */
/**
 * CarLink 10191: a box size, with "Apply now" while the box is connected: the box restarts and the
 * phone connects again in the new size, instead of turning the screen off and on (owner).
 */
@Composable
internal fun <T> BoxSizeSheet(
    title: String, body: String, options: List<Preset<T>>, selected: T,
    onSelect: (T) -> Unit, onDismiss: () -> Unit, previewConnected: Boolean = false,
) {
    val context = LocalContext.current
    val box by com.carlink.core.autokit.BoxLink.state.collectAsState()
    val canApply = previewConnected || (box.inSession && com.carlink.core.autokit.BoxLink.canRestart())
    SettingsSheet(onDismiss) {
        SheetTitle(title, body, nextConnection = !canApply)
        PresetGrid(options, selected, onSelect)
        if (canApply) {
            androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(com.carlink.app.ui.theme.CarLinkTokens.dimens.gutter * 1.5f))
            IonButton(stringResource(R.string.carlink_box_size_apply_now), {
                if (com.carlink.core.autokit.BoxLink.restartBox())
                    android.widget.Toast.makeText(context, R.string.carlink_box_size_applying, android.widget.Toast.LENGTH_LONG).show()
                onDismiss()
            }, icon = R.drawable.carlink_ic_restart_alt)
        }
    }
}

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
import com.shilapi.xcertplay.airplay.AiBoxSettings
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile

/** The AI Box's CarPlay size [mm] (AiBoxSettings) as the settings and the floating panel name it. */
internal fun aiBoxCarPlaySizeLabel(mm: Int): Int = when (mm) {
    AiBoxSettings.SMALL -> R.string.carlink_settings_size_small
    AiBoxSettings.MEDIUM -> R.string.carlink_settings_size_medium
    AiBoxSettings.LARGE -> R.string.carlink_settings_size_large
    AiBoxSettings.EXTRA_LARGE -> R.string.carlink_settings_size_extra_large
    else -> R.string.carlink_box_aibox_same_as_direct
}

/** Per-box switches and settings; read on the next matching USB-box session. */
@Composable
internal fun BoxSettingsCard(
    showAiBox: Boolean = true,
    showAutoKit: Boolean = true,
    audioDelay: com.carlink.core.settings.AudioDelay? = null,
    openSheet: (String) -> Unit = {},
) {
    val context = LocalContext.current
    // The AI Box's mode: the running session's engine when the AI Box is in a session, otherwise the attached box's USB kind.
    val aiBoxAndroidMode = remember {
        val active = com.carlink.core.connection.Connection.get(context).state.value as? com.carlink.core.connection.SessionState.Active
        if (active != null && active.request.transport == com.carlink.core.connection.Transport.USB) {
            active.request.engine == com.carlink.core.core.Engine.ANDROID_AUTO
        } else {
            val usb = context.getSystemService(android.hardware.usb.UsbManager::class.java)
            runCatching { usb?.deviceList?.values.orEmpty() }.getOrDefault(emptyList()).any {
                com.carlink.core.entry.AiBoxUsbTrace.classify(context, it) == com.carlink.core.core.PhoneKind.ANDROID
            } && com.carlink.core.autokit.BoxLink.state.value.kind == com.carlink.core.autokit.BoxKind.AI_BOX
        }
    }
    var aiFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context)) }
    var autoKitFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context, autoKit = true)) }
    var codec by remember { mutableStateOf(AiBoxVideoProfile.codec(context)) }
    var recovery by remember { mutableStateOf(AiBoxVideoProfile.recovery(context)) }
    var aiBoxOn by remember { mutableStateOf(AiBoxVideoProfile.aiBoxEnabled(context)) }
    var autoKitOn by remember { mutableStateOf(AiBoxVideoProfile.autoKitEnabled(context)) }
    var sheet by remember { mutableStateOf("") }
    var kitCallDb by remember { mutableStateOf(com.carlink.core.autokit.AutoKitBoxAudio.callLevelDb(context)) }
    var kitMicDb by remember { mutableStateOf(com.carlink.core.autokit.AutoKitBoxAudio.micGainDb(context)) }
    // CarLink 10186: CarPlay size through the box, as direct CarPlay's CarPlay size
    var kitSize by remember { mutableStateOf(com.carlink.core.autokit.AutoKitCarPlaySize.widthMm(context)) }
    // CarLink 10186: Android Auto size through the box, direct Android Auto's DPI choices
    var kitFloating by remember { mutableStateOf(com.carlink.core.autokit.AutoKitFloatingButton.enabled(context)) } // CarLink 10188
    var kitDpi by remember { mutableStateOf(com.carlink.core.autokit.AutoKitAndroidAutoDpi.dpi(context)) }
    // CarLink 10175: the AutoKit box's version as it last sent it; display only.
    val boxVersion = remember(sheet) { com.carlink.core.autokit.AutoKitBoxInfo.version(context) }
    // The AI Box's own CarPlay settings; null levels follow direct CarPlay.
    var cpSize by remember { mutableStateOf(AiBoxSettings.widthMm(context)) }
    var cpCallDb by remember { mutableStateOf(AiBoxSettings.callLevelDb(context)) }
    var cpMicDb by remember { mutableStateOf(AiBoxSettings.micGainDb(context)) }
    var aiBoxFloating by remember { mutableStateOf(com.carlink.core.autokit.AiBoxFloatingButton.enabled(context)) }
    // The AI Box's own Android Auto settings, separate from direct's (owner, 2026-12-27).
    var boxAa by remember { mutableStateOf(com.carlink.core.settings.AiBoxAndroidAutoSettings.load(context)) }
    fun reloadBoxAa() { boxAa = com.carlink.core.settings.AiBoxAndroidAutoSettings.load(context) }
    var rememberedCount by remember { mutableStateOf(com.carlink.core.entry.AiBoxAndroidMode.rememberedCount(context)) }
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
    val sameAsDirect = stringResource(R.string.carlink_box_aibox_same_as_direct)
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
    if (showAiBox) GlassGroup(header = { GroupHeader("AI Box", icon = R.drawable.carlink_ic_usb) }) {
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
            ChoiceRow(stringResource(R.string.carlink_box_carplay_size), stringResource(aiBoxCarPlaySizeLabel(cpSize)),
                { sheet = "aibox-cp-size" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow("CarPlay · " + stringResource(R.string.carlink_box_call_level), cpCallDb?.let { levelLabel(it) } ?: sameAsDirect,
                { sheet = "aibox-cp-call" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow("CarPlay · " + stringResource(R.string.carlink_box_mic_level), cpMicDb?.let { levelLabel(it) } ?: sameAsDirect,
                { sheet = "aibox-cp-mic" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            // One audio delay row, for the AI Box's current mode. Both values are the direct ones:
            // the CarPlay host reads the shared media buffer for the AI Box, and the AI Box's Android Auto
            // settings leave the shared audio buffer multiplier as direct wrote it.
            if (audioDelay != null) {
                GroupDivider()
                if (aiBoxAndroidMode) {
                    val buffer = com.carlink.core.settings.AdvancedSettings.all.first { it.id == "aa_audio_buffer" }
                    val multiplier = remember { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getInt("audio-latency-multiplier", 8) }
                    val options = (buffer.control as? com.carlink.core.settings.Control.Choice)?.options.orEmpty()
                    val label = options.firstOrNull { it.value == multiplier.toString() }?.let { advancedOptionLabel(it) } ?: multiplier.toString()
                    ChoiceRow("Android Auto · " + stringResource(buffer.title), label,
                        { openSheet(SheetKey.of(buffer)) }, description = stringResource(buffer.description))
                } else {
                    ChoiceRow(stringResource(R.string.carlink_settings_audio_delay), audioDelayLabel(audioDelay),
                        { openSheet(SheetKey.of(EssentialSheet.AUDIO_DELAY)) },
                        description = stringResource(R.string.carlink_settings_audio_delay_detail))
                }
            }
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_adb), { if (adb != "CHECKING") checkAdb(ask = true) },
                stringResource(R.string.carlink_box_adb_detail), value = when (adb) {
                    "READY" -> stringResource(R.string.carlink_box_adb_ready)
                    "NOT_APPROVED" -> stringResource(R.string.carlink_box_adb_not_approved)
                    "UNREACHABLE", "UNSUPPORTED" -> stringResource(R.string.carlink_box_adb_unavailable)
                    else -> stringResource(R.string.carlink_box_adb_checking)
                })
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aibox_aa_size), boxSizeLabel(boxAa),
                { sheet = "aibox-size" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            if (boxAa.size == com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.CUSTOM) {
                GroupDivider()
                ChoiceRow(stringResource(R.string.carlink_box_aibox_aa_custom_percent), "PCT%".replace("PCT", boxAa.customPercent.toString()),
                    { sheet = "aibox-percent" }, description = next)
            }
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aibox_aa_resolution), boxResolutionLabel(boxAa.resolutionId),
                { sheet = "aibox-resolution" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aibox_media_level), levelLabel(boxAa.mediaLevelDb),
                { sheet = "aibox-media" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aibox_navigation_level), levelLabel(boxAa.navigationLevelDb),
                { sheet = "aibox-navigation" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow("Android Auto · " + stringResource(R.string.carlink_box_aibox_mic_gain), levelLabel(boxAa.micGainDb),
                { sheet = "aibox-mic" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            ChoiceRow(stringResource(R.string.carlink_box_aibox_mic_source), boxMicSourceLabel(boxAa.micSource),
                { sheet = "aibox-mic-source" }, description = stringResource(R.string.carlink_box_aibox_own_detail))
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_aibox_mic_aec), boxAa.micEchoCanceler,
                { com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMicEchoCanceler(context, it); reloadBoxAa() },
                description = next)
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_aibox_mic_ns), boxAa.micNoiseSuppressor,
                { com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMicNoiseSuppressor(context, it); reloadBoxAa() },
                description = next)
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_aibox_mic_agc), boxAa.micAutoGain,
                { com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMicAutoGain(context, it); reloadBoxAa() },
                description = next)
            GroupDivider()
            LinkRow(
                stringResource(R.string.carlink_box_aibox_forget_devices),
                {
                    com.carlink.core.entry.AiBoxAndroidMode.forgetRemembered(context)
                    rememberedCount = com.carlink.core.entry.AiBoxAndroidMode.rememberedCount(context)
                },
                stringResource(R.string.carlink_box_aibox_forget_devices_detail),
                value = if (rememberedCount > 0) rememberedCount.toString() else stringResource(R.string.carlink_box_aibox_forget_none),
            )
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_floating), aiBoxFloating,
                { aiBoxFloating = it; com.carlink.core.autokit.AiBoxFloatingButton.setEnabled(context, it) },
                description = stringResource(R.string.carlink_box_floating_detail))
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_guard), recovery,
                { recovery = it; AiBoxVideoProfile.setRecovery(context, it) },
                description = stringResource(R.string.carlink_box_guard_detail))
        }
    }
    if (showAutoKit) GlassGroup(header = { GroupHeader("AutoKit", icon = R.drawable.carlink_ic_usb) }) {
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
    if (sheet == "aibox-cp-size") {
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_carplay_size),
            body = stringResource(R.string.carlink_box_aibox_own_detail), nextConnection = true,
            options = AiBoxSettings.SIZE_CHOICES.map { Preset(it, stringResource(aiBoxCarPlaySizeLabel(it))) },
            selected = cpSize,
            onSelect = { mm -> AiBoxSettings.setWidthMm(context, mm); cpSize = mm; sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-cp-call" || sheet == "aibox-cp-mic") {
        val call = sheet == "aibox-cp-call"
        ChoiceSheet(
            title = "AI Box · CarPlay · " + stringResource(if (call) R.string.carlink_box_call_level else R.string.carlink_box_mic_level),
            body = stringResource(R.string.carlink_box_aibox_own_detail), nextConnection = true,
            options = listOf(Preset<Int?>(null, sameAsDirect)) +
                (if (call) AiBoxSettings.CALL_CHOICES else AiBoxSettings.MIC_CHOICES).map { Preset<Int?>(it, levelLabel(it)) },
            selected = if (call) cpCallDb else cpMicDb,
            onSelect = { db ->
                if (call) { AiBoxSettings.setCallLevelDb(context, db); cpCallDb = db }
                else { AiBoxSettings.setMicGainDb(context, db); cpMicDb = db }
                sheet = ""
            },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-size") {
        val sizes = listOf(com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.SMALL, com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.MEDIUM, com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.LARGE, com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.EXTRA_LARGE, com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.CUSTOM)
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_aibox_aa_size),
            body = stringResource(R.string.carlink_box_aibox_aa_size_detail), nextConnection = true,
            options = sizes.map { Preset(it, boxSizeLabel(boxAa.copy(size = it))) },
            selected = boxAa.size,
            onSelect = { z -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveSize(context, z); reloadBoxAa(); sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-percent") {
        val current = boxAa.customPercent
        val choices = (PERCENT_CHOICES + current).distinct().sorted()
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_aibox_aa_custom_percent),
            body = stringResource(R.string.carlink_box_aibox_aa_size_detail), nextConnection = true,
            options = choices.map { Preset(it, it.toString() + "%") },
            selected = current,
            onSelect = { pct -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveSize(context, com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.CUSTOM, pct); reloadBoxAa(); sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-resolution") {
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_aibox_aa_resolution),
            body = stringResource(R.string.carlink_box_aibox_aa_resolution_detail), nextConnection = true,
            options = com.carlink.core.settings.AiBoxAndroidAutoSettings.RESOLUTIONS.map { Preset(it, boxResolutionLabel(it)) },
            selected = boxAa.resolutionId,
            onSelect = { id -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveResolution(context, id); reloadBoxAa(); sheet = "" },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-media" || sheet == "aibox-navigation" || sheet == "aibox-mic") {
        val which = sheet
        val title = when (which) {
            "aibox-media" -> R.string.carlink_box_aibox_media_level
            "aibox-navigation" -> R.string.carlink_box_aibox_navigation_level
            else -> R.string.carlink_box_aibox_mic_gain
        }
        val choices = when (which) {
            "aibox-media" -> com.carlink.core.settings.AudioLevels.PLAYBACK_DB
            "aibox-navigation" -> com.carlink.core.settings.AudioLevels.NAVIGATION_DB
            else -> com.carlink.core.settings.AudioLevels.MIC_DB
        }
        ChoiceSheet(
            title = "AI Box · " + stringResource(title),
            body = stringResource(R.string.carlink_box_aibox_own_detail), nextConnection = true,
            options = choices.map { Preset(it, levelLabel(it)) },
            selected = when (which) {
                "aibox-media" -> boxAa.mediaLevelDb
                "aibox-navigation" -> boxAa.navigationLevelDb
                else -> boxAa.micGainDb
            },
            onSelect = { db ->
                when (which) {
                    "aibox-media" -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMediaLevel(context, db)
                    "aibox-navigation" -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveNavigationLevel(context, db)
                    else -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMicGain(context, db)
                }
                reloadBoxAa(); sheet = ""
            },
            onDismiss = { sheet = "" },
        )
    }
    if (sheet == "aibox-mic-source") {
        ChoiceSheet(
            title = "AI Box · " + stringResource(R.string.carlink_box_aibox_mic_source),
            body = stringResource(R.string.carlink_box_aibox_own_detail), nextConnection = true,
            options = com.carlink.core.settings.AiBoxAndroidAutoSettings.MIC_SOURCES.map { Preset(it, boxMicSourceLabel(it)) },
            selected = boxAa.micSource,
            onSelect = { src -> com.carlink.core.settings.AiBoxAndroidAutoSettings.saveMicSource(context, src); reloadBoxAa(); sheet = "" },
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

private val PERCENT_CHOICES = listOf(50, 60, 70, 75, 80, 90, 100, 120, 135, 150, 165, 200, 250, 300)

@Composable
private fun boxSizeName(size: com.carlink.core.settings.AiBoxAndroidAutoSettings.Size): String = stringResource(
    when (size) {
        com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.SMALL -> R.string.carlink_settings_size_small
        com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.MEDIUM -> R.string.carlink_settings_size_medium
        com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.LARGE -> R.string.carlink_settings_size_large
        com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.EXTRA_LARGE -> R.string.carlink_settings_size_extra_large
        com.carlink.core.settings.AiBoxAndroidAutoSettings.Size.CUSTOM -> R.string.carlink_box_aibox_aa_custom
    },
)

@Composable
private fun boxSizeLabel(v: com.carlink.core.settings.AiBoxAndroidAutoSettings.Values): String =
    // The percent shows that Small is direct's own size (100%), not the smallest one.
    boxSizeName(v.size) + " " + v.percent + "%"

@Composable
private fun boxResolutionLabel(id: Int): String = when (id) {
    com.carlink.core.settings.AiBoxAndroidAutoSettings.SAME_AS_DIRECT -> stringResource(R.string.carlink_box_aibox_same_as_direct)
    0 -> stringResource(R.string.carlink_box_codec_auto)
    1 -> "800 × 480"
    2 -> "1280 × 720"
    3 -> "1920 × 1080"
    4 -> "2560 × 1440"
    else -> stringResource(R.string.carlink_box_aibox_same_as_direct)
}

@Composable
private fun boxMicSourceLabel(source: Int): String = stringResource(
    when (source) {
        1 -> R.string.carlink_box_aibox_mic_raw
        2 -> R.string.carlink_box_aibox_mic_recognition
        3 -> R.string.carlink_box_aibox_mic_communication
        4 -> R.string.carlink_box_aibox_mic_bluetooth
        else -> R.string.carlink_box_codec_auto
    },
)

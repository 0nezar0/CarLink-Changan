package com.carlink.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.carlink.app.R
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile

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
    val next = stringResource(R.string.carlink_box_next_connection)
    val auto = stringResource(R.string.carlink_box_codec_auto)
    fun codecLabel(key: String) = when (key) {
        AiBoxVideoProfile.AVC -> "H.264 / AVC"
        else -> "H.265 / HEVC"
    }

    // CarLink: each box has its own switch, off until the driver turns it on. Off = the box is not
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
            ChoiceRow(stringResource(R.string.carlink_box_fps), "$autoKitFps FPS",
                { sheet = "autokit" }, description = next)
            GroupDivider()
            LinkRow(stringResource(R.string.carlink_box_codec), { sheet = "info" },
                stringResource(R.string.carlink_box_autokit_codec_detail), value = auto)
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
}

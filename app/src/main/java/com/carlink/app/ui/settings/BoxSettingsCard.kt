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

/** These settings are read only on the next matching USB-box session. */
@Composable
internal fun BoxSettingsCard() {
    val context = LocalContext.current
    var aiFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context)) }
    var autoKitFps by remember { mutableStateOf(AiBoxVideoProfile.fps(context, autoKit = true)) }
    var codec by remember { mutableStateOf(AiBoxVideoProfile.codec(context)) }
    var recovery by remember { mutableStateOf(AiBoxVideoProfile.recovery(context)) }
    var sheet by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val next = stringResource(R.string.carlink_box_next_connection)
    val auto = stringResource(R.string.carlink_box_codec_auto)
    fun codecLabel(key: String) = when (key) {
        AiBoxVideoProfile.AVC -> "H.264 / AVC"
        AiBoxVideoProfile.HEVC -> "H.265 / HEVC"
        else -> auto
    }

    GlassGroup(header = { GroupHeader(stringResource(R.string.carlink_box_settings)) }) {
        LinkRow(stringResource(R.string.carlink_box_manage), { expanded = !expanded },
            stringResource(R.string.carlink_box_manage_detail), R.drawable.carlink_ic_usb)
        if (expanded) {
            GroupDivider()
            ChoiceRow("AI Box · " + stringResource(R.string.carlink_box_fps), "$aiFps FPS",
                { sheet = "aibox" }, description = next)
            GroupDivider()
            ChoiceRow("AI Box · " + stringResource(R.string.carlink_box_codec), codecLabel(codec),
                { sheet = "codec" }, description = next)
            GroupDivider()
            SwitchRow(stringResource(R.string.carlink_box_guard), recovery,
                { recovery = it; AiBoxVideoProfile.setRecovery(context, it) },
                description = stringResource(R.string.carlink_box_guard_detail))
            GroupDivider()
            ChoiceRow("AutoKit · " + stringResource(R.string.carlink_box_fps), "$autoKitFps FPS",
                { sheet = "autokit" }, description = next)
            GroupDivider()
            LinkRow("AutoKit · " + stringResource(R.string.carlink_box_codec), { sheet = "info" },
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
            options = listOf(AiBoxVideoProfile.AUTO, AiBoxVideoProfile.AVC, AiBoxVideoProfile.HEVC).map { Preset(it, codecLabel(it)) },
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

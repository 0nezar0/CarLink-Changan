package com.carlink.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.carlink.app.R
import com.carlink.core.autokit.AiBoxFloatingButton
import com.carlink.core.entry.AiBoxIdentityConfirmation
import com.carlink.core.settings.AiBoxAndroidAutoSettings
import com.carlink.core.settings.AudioLevels
import com.carlink.core.settings.DayNight
import com.shilapi.xcertplay.airplay.AiBoxSettings

/** Only accessed inside the enabled AI Box tab. No display-size experiment or direct setting writes. */
@Composable
internal fun AiBoxIndependentSettings() {
    val context = LocalContext.current
    var aa by remember { mutableStateOf(AiBoxAndroidAutoSettings.load(context)) }
    var cpCall by remember { mutableStateOf(AiBoxSettings.callLevelDb(context)) }
    var cpMic by remember { mutableStateOf(AiBoxSettings.micGainDb(context)) }
    var cpNight by remember { mutableStateOf(AiBoxSettings.nightModeKey(context)) }
    val revision by AiBoxIdentityConfirmation.revision.collectAsState()
    val remembered = remember(revision) { AiBoxIdentityConfirmation.rememberedCount(context) }
    var floating by remember { mutableStateOf(AiBoxFloatingButton.enabled(context)) }
    var sheet by remember { mutableStateOf("") }
    val inherit = stringResource(R.string.carlink_box_aibox_same_as_direct)
    val detail = stringResource(R.string.carlink_box_aibox_own_detail)
    val on = stringResource(R.string.carlink_state_on)
    val off = stringResource(R.string.carlink_state_off)
    val nightChoices = listOf(null, DayNight.AUTOMATIC, DayNight.DAY, DayNight.NIGHT)
    val nightLabels = nightChoices.associateWith { if (it == null) inherit else dayNightLabel(it) }
    fun cpMode(key: String?) = when (key) {
        "system" -> DayNight.AUTOMATIC
        "day" -> DayNight.DAY
        "night" -> DayNight.NIGHT
        else -> null
    }
    fun nightKey(mode: DayNight?) = when (mode) {
        DayNight.AUTOMATIC -> "system"
        DayNight.DAY -> "day"
        DayNight.NIGHT -> "night"
        else -> null
    }
    val micLabels = mapOf(
        null to inherit,
        0 to stringResource(R.string.carlink_box_codec_auto),
        1 to stringResource(R.string.carlink_box_aibox_mic_raw),
        2 to stringResource(R.string.carlink_box_aibox_mic_recognition),
        3 to stringResource(R.string.carlink_box_aibox_mic_communication),
        4 to stringResource(R.string.carlink_box_aibox_mic_bluetooth),
    )
    fun booleanLabel(value: Boolean?) = when (value) { true -> on; false -> off; null -> inherit }
    val dayNight = stringResource(R.string.carlink_settings_daynight)
    val call = stringResource(R.string.carlink_box_call_level)
    val mic = stringResource(R.string.carlink_box_mic_level)
    val media = stringResource(R.string.carlink_box_aibox_media_level)
    val nav = stringResource(R.string.carlink_box_aibox_navigation_level)
    val aaMic = stringResource(R.string.carlink_box_aibox_mic_gain)
    val micSource = stringResource(R.string.carlink_box_aibox_mic_source)
    val aec = stringResource(R.string.carlink_box_aibox_mic_aec)
    val ns = stringResource(R.string.carlink_box_aibox_mic_ns)
    val agc = stringResource(R.string.carlink_box_aibox_mic_agc)
    LinkRow(stringResource(R.string.carlink_box_aibox_forget_devices), {
        AiBoxIdentityConfirmation.forgetRemembered(context)
    }, stringResource(R.string.carlink_box_aibox_forget_devices_detail),
        value = if (remembered > 0) remembered.toString() else stringResource(R.string.carlink_box_aibox_forget_none))
    GroupDivider()
    SwitchRow(stringResource(R.string.carlink_box_floating), floating, {
        floating = it; AiBoxFloatingButton.setEnabled(context, it)
        com.carlink.app.switcher.SwitcherController.onSettingChanged()
    }, description = stringResource(R.string.carlink_box_floating_detail))
    GroupDivider()
    ChoiceRow("CarPlay · " + call, cpCall?.let { levelLabel(it) } ?: inherit, { sheet = "cp-call" }, description = detail)
    GroupDivider()
    ChoiceRow("CarPlay · " + mic, cpMic?.let { levelLabel(it) } ?: inherit, { sheet = "cp-mic" }, description = detail)
    GroupDivider()
    ChoiceRow("CarPlay · " + dayNight, nightLabels.getValue(cpMode(cpNight)), { sheet = "cp-night" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + media, aa.mediaLevelDb?.let { levelLabel(it) } ?: inherit, { sheet = "aa-media" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + nav, aa.navigationLevelDb?.let { levelLabel(it) } ?: inherit, { sheet = "aa-nav" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + aaMic, aa.micGainDb?.let { levelLabel(it) } ?: inherit, { sheet = "aa-mic" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + micSource, micLabels[aa.micSource] ?: inherit, { sheet = "aa-source" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + aec, booleanLabel(aa.micEchoCanceler), { sheet = "aa-aec" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + ns, booleanLabel(aa.micNoiseSuppressor), { sheet = "aa-ns" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + agc, booleanLabel(aa.micAutoGain), { sheet = "aa-agc" }, description = detail)
    GroupDivider()
    ChoiceRow("Android Auto · " + dayNight, nightLabels[aa.nightMode] ?: inherit, { sheet = "aa-night" }, description = detail)

    val refresh = { aa = AiBoxAndroidAutoSettings.load(context); sheet = "" }
    when (sheet) {
        "cp-call", "cp-mic", "aa-media", "aa-nav", "aa-mic" -> {
            val which = sheet
            val (title, choices, selected) = when (which) {
                "cp-call" -> Triple("CarPlay · " + call, AiBoxSettings.CALL_CHOICES, cpCall)
                "cp-mic" -> Triple("CarPlay · " + mic, AiBoxSettings.MIC_CHOICES, cpMic)
                "aa-media" -> Triple("Android Auto · " + media, AudioLevels.PLAYBACK_DB, aa.mediaLevelDb)
                "aa-nav" -> Triple("Android Auto · " + nav, AudioLevels.NAVIGATION_DB, aa.navigationLevelDb)
                else -> Triple("Android Auto · " + aaMic, AudioLevels.MIC_DB, aa.micGainDb)
            }
            ChoiceSheet(title, detail, nextConnection = true,
                options = listOf(Preset<Int?>(null, inherit)) + choices.map { Preset<Int?>(it, levelLabel(it)) }, selected = selected,
                onSelect = {
                    when (which) {
                        "cp-call" -> { AiBoxSettings.setCallLevelDb(context, it); cpCall = AiBoxSettings.callLevelDb(context) }
                        "cp-mic" -> { AiBoxSettings.setMicGainDb(context, it); cpMic = AiBoxSettings.micGainDb(context) }
                        "aa-media" -> AiBoxAndroidAutoSettings.saveMediaLevel(context, it)
                        "aa-nav" -> AiBoxAndroidAutoSettings.saveNavigationLevel(context, it)
                        else -> AiBoxAndroidAutoSettings.saveMicGain(context, it)
                    }; refresh()
                }, onDismiss = { sheet = "" })
        }
        "aa-source" -> ChoiceSheet("Android Auto · " + micSource, detail, nextConnection = true,
            options = micLabels.map { Preset<Int?>(it.key, it.value) }, selected = aa.micSource,
            onSelect = { AiBoxAndroidAutoSettings.saveMicSource(context, it); refresh() }, onDismiss = { sheet = "" })
        "aa-aec", "aa-ns", "aa-agc" -> {
            val which = sheet
            val (title, selected) = when (which) {
                "aa-aec" -> aec to aa.micEchoCanceler
                "aa-ns" -> ns to aa.micNoiseSuppressor
                else -> agc to aa.micAutoGain
            }
            ChoiceSheet("Android Auto · " + title, detail, nextConnection = true,
                options = listOf(null, true, false).map { Preset<Boolean?>(it, booleanLabel(it)) }, selected = selected,
                onSelect = {
                    when (which) {
                        "aa-aec" -> AiBoxAndroidAutoSettings.saveMicEchoCanceler(context, it)
                        "aa-ns" -> AiBoxAndroidAutoSettings.saveMicNoiseSuppressor(context, it)
                        else -> AiBoxAndroidAutoSettings.saveMicAutoGain(context, it)
                    }; refresh()
                }, onDismiss = { sheet = "" })
        }
        "cp-night", "aa-night" -> {
            val cp = sheet == "cp-night"
            ChoiceSheet((if (cp) "CarPlay · " else "Android Auto · ") + dayNight, detail, nextConnection = true,
                options = nightChoices.map { Preset<DayNight?>(it, nightLabels.getValue(it)) },
                selected = if (cp) cpMode(cpNight) else aa.nightMode,
                onSelect = {
                    if (cp) { AiBoxSettings.setNightModeKey(context, nightKey(it)); cpNight = AiBoxSettings.nightModeKey(context) }
                    else AiBoxAndroidAutoSettings.saveNightMode(context, it)
                    refresh()
                }, onDismiss = { sheet = "" })
        }
    }
}

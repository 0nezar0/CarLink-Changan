package com.carlink.app.ui.switcher

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.switcher.ButtonGeometry
import com.carlink.app.switcher.SafeInsets
import com.carlink.app.switcher.Spot
import com.carlink.app.ui.components.CarLinkMark
import com.carlink.app.ui.premium.GlassButton
import com.carlink.app.ui.premium.IonButton
import com.carlink.app.ui.settings.SelectableGlass
import com.carlink.app.ui.theme.CarLinkTokens
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport
import com.carlink.core.detect.PairedPhone
import com.carlink.core.settings.InterfaceSize

enum class SwitcherPage { MAIN, PHONES, SIZE, CONFIRM_SWITCH, CONFIRM_DISCONNECT }

@Immutable
data class SwitcherUi(
    val link: LinkState,
    val connectedSince: Long? = null,
    val reconnecting: Boolean = false,
    val otherPhones: List<PairedPhone> = emptyList(),
    val usbKinds: Set<PhoneKind> = emptySet(),
    val interfaceSize: InterfaceSize = InterfaceSize.MEDIUM,
    val sizesThatGrow: List<InterfaceSize>? = null,
    val sizePercent: Int = 100,
    val sizeRange: IntRange = 50..200,
    val sizePending: Boolean = false,
    val dimmer: Int = 0,
    val page: SwitcherPage = SwitcherPage.MAIN,
    val confirmPhone: PairedPhone? = null,
    val wheel: Boolean = false,
)

interface SwitcherActions {
    fun showPage(page: SwitcherPage) {}
    fun askSwitch(phone: PairedPhone) {}
    fun switchTo(phone: PairedPhone) {}
    fun setDimmer(level: Int) {}
    fun setInterfaceSize(size: InterfaceSize) {}
    fun setSizePercent(percent: Int) {}
    fun reconnectForSize() {}
    fun openStereoLauncher() {}
    fun openHome() {}
    fun retry() {}
    fun disconnect() {}
}

enum class SwitcherStatus { OK, LIVE, WARN, ERR }
enum class SwitcherBody { SESSION, STEPS, PROBLEM }
enum class SwitchRow { NONE, ONE, LIST }

data class SwitcherContent(val status: SwitcherStatus, val body: SwitcherBody, val switchRow: SwitchRow)

fun switcherContent(link: LinkState, otherPhones: Int, prompting: Boolean = false): SwitcherContent {
    val body = when (link.stage) {
        LinkStage.CONNECTED -> SwitcherBody.SESSION
        LinkStage.FAILED -> SwitcherBody.PROBLEM
        else -> SwitcherBody.STEPS
    }
    val status = when {
        prompting -> SwitcherStatus.LIVE
        body == SwitcherBody.SESSION -> SwitcherStatus.OK
        body == SwitcherBody.PROBLEM -> SwitcherStatus.ERR
        else -> SwitcherStatus.WARN
    }
    val row = when {
        body != SwitcherBody.SESSION || otherPhones == 0 -> SwitchRow.NONE
        otherPhones == 1 -> SwitchRow.ONE
        else -> SwitchRow.LIST
    }
    return SwitcherContent(status, body, row)
}

@Composable
fun SwitcherOverlay(
    ui: SwitcherUi,
    actions: SwitcherActions,
    anchor: Spot,
    buttonPx: Int,
    insets: SafeInsets,
    onOutside: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOutside)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        SwitcherPanel(ui, actions)
    }
}

@Composable
fun SwitcherPanel(ui: SwitcherUi, actions: SwitcherActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .width(340.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            ui.link.phoneName ?: stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
        )
        IonButton(stringResource(R.string.app_name), actions::openHome, Modifier.fillMaxWidth())
        if (ui.link.stage == LinkStage.FAILED) {
            GlassButton(stringResource(R.string.carlink_home_try_again), actions::retry, Modifier.fillMaxWidth())
        }
        GlassButton(stringResource(R.string.carlink_home_disconnect), actions::disconnect, Modifier.fillMaxWidth())
    }
}

@Composable
fun SwitchPromptCard(
    phoneName: String,
    newEngine: Engine,
    currentEngine: Engine,
    newTransport: Transport,
    deadline: Long,
    totalMillis: Long,
    onSwitch: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .width(340.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.carlink_home_switch_title, phoneName),
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IonButton(stringResource(R.string.carlink_home_switch_action), onSwitch, Modifier.weight(1f))
            GlassButton(stringResource(R.string.carlink_switcher_not_now), onDecline, Modifier.weight(1f))
        }
    }
}

data class SwitcherIcon(@DrawableRes val res: Int?, val fraction: Float)

fun switcherIcon(engine: Engine?): SwitcherIcon = when (engine) {
    Engine.CARPLAY -> SwitcherIcon(R.drawable.carlink_ic_phone_iphone, 0.56f)
    Engine.ANDROID_AUTO -> SwitcherIcon(R.drawable.carlink_ic_android, 0.52f)
    null -> SwitcherIcon(null, 0.52f)
}

@Composable
fun SwitcherButton(engine: Engine?, status: SwitcherStatus, active: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val colors = CarLinkTokens.colors
    val dotColor = when (status) {
        SwitcherStatus.OK -> colors.success
        SwitcherStatus.LIVE -> scheme.primary
        SwitcherStatus.WARN -> colors.warning
        SwitcherStatus.ERR -> scheme.error
    }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = maxWidth * (ButtonGeometry.DISC_DP.toFloat() / ButtonGeometry.TOUCH_DP)
        Box(
            Modifier
                .size(size)
                .background(scheme.surface.copy(alpha = 0.92f), CircleShape)
                .border(if (active) 2.dp else 1.dp, if (active) scheme.primary else scheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val icon = switcherIcon(engine)
            if (icon.res != null) Icon(painterResource(icon.res), null, Modifier.size(size * icon.fraction), tint = scheme.onSurface)
            else CarLinkMark(Modifier.size(size * icon.fraction), primaryTint = scheme.onSurface, accentTint = scheme.primary)
        }
        val unit = size / ButtonGeometry.DISC_DP
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = unit * 6, end = unit * 6)
                .size(unit * 14)
                .background(dotColor, CircleShape),
        )
    }
}

fun switchCandidates(
    phones: List<PairedPhone>,
    currentAddress: String?,
    currentName: String?,
    currentEngine: Engine? = null,
): List<PairedPhone> =
    phones.filter { phone ->
        phone.kind != PhoneKind.UNKNOWN &&
            !com.carlink.core.detect.PhonesRepository.isSessionPhone(phone, currentAddress, currentName, currentEngine)
    }

/** Day -> Night -> Automatic cycle for the box floating panel. */
fun nextDayNight(current: com.carlink.core.settings.DayNight): com.carlink.core.settings.DayNight = when (current) {
    com.carlink.core.settings.DayNight.DAY -> com.carlink.core.settings.DayNight.NIGHT
    com.carlink.core.settings.DayNight.NIGHT -> com.carlink.core.settings.DayNight.AUTOMATIC
    else -> com.carlink.core.settings.DayNight.DAY
}

/** The dimmer tile's cycle over [steps] levels (0 = off). */
fun nextDimLevel(current: Int, steps: Int): Int = (current + 1).mod(steps)

@Composable
private fun QuickTile(icon: Int, label: String, value: String, active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dimens = CarLinkTokens.dimens
    SelectableGlass(active, onClick, modifier.fillMaxHeight(), role = androidx.compose.ui.semantics.Role.Button) {
        Column(Modifier.fillMaxWidth().defaultMinSize(minHeight = dimens.minTouch).padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(icon), null, Modifier.size(dimens.iconSecondary), tint = if (active) scheme.primary else scheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.labelMedium, color = if (active) scheme.primary else scheme.onSurface, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What the box's floating panel shows: the box, its engine, how long it has been connected. */
data class BoxSwitcherUi(
    val boxName: String,
    val engine: Engine?,
    val connectedSince: Long?,
    val dimmer: Int = 0,
    /** com.carlink.core.autokit.AutoKitNightMode: 0 automatic, 1 day, 2 night. */
    val nightMode: Int = 0,
    /** The size chosen for this engine through the box, as shown (applies from the next connection). */
    val sizeLabel: String = "",
    /** Shows Apply now without AutoKit: an AI Box size was changed, or a preview. */
    val canApplySize: Boolean = false,
    val edge: com.carlink.app.switcher.Edge = com.carlink.app.switcher.Edge.RIGHT,
    val safePadding: PaddingValues = PaddingValues(),
)

interface BoxSwitcherActions {
    fun cycleNightMode()
    fun cycleSize()
    fun close()
    fun openHome()
    fun disconnect()
    fun cycleDimmer()
    fun openStereoLauncher()
    /** Restarts the box so the chosen size applies now. */
    fun applySize() { if (com.carlink.core.autokit.BoxLink.restartBox()) close() }
}

/** The box's floating panel: only what belongs to the box, docked on the button's side. */
@Composable
fun BoxSwitcherOverlay(ui: BoxSwitcherUi, actions: BoxSwitcherActions, modifier: Modifier = Modifier) {
    val dimens = CarLinkTokens.dimens
    val car = CarLinkTokens.profile == com.carlink.app.ui.theme.UiProfile.CAR
    val noRipple = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val colors = CarLinkTokens.colors
    BoxWithConstraints(
        modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
            .clickable(noRipple, indication = null, onClick = actions::close)
            .padding(ui.safePadding).padding(dimens.gutter),
    ) {
        val width = (if (car) 560.dp else 400.dp).coerceAtMost(maxWidth)
        val shape = MaterialTheme.shapes.extraLarge
        Column(
            Modifier.align(if (ui.edge == com.carlink.app.switcher.Edge.LEFT) Alignment.CenterStart else Alignment.CenterEnd).width(width)
                .heightIn(max = maxHeight).clip(shape).background(scheme.surfaceContainer)
                .border(com.carlink.app.ui.premium.glassBorder(), shape)
                .pointerInput(Unit) { detectTapGestures {} }
                .verticalScroll(rememberScrollState()).padding(dimens.gutter * 1.25f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.carlink.app.ui.premium.IconTile(R.drawable.carlink_ic_box, tint = colors.success, size = dimens.avatarRow)
                Spacer(Modifier.width(dimens.gutter))
                Column(Modifier.weight(1f)) {
                    Text(ui.boxName, style = MaterialTheme.typography.titleLarge, color = scheme.onSurface, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    ui.engine?.let { Text(com.carlink.app.ui.components.engineName(it), style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant, maxLines = 1) }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(if (car) 12.dp else 8.dp).clip(CircleShape).background(colors.success))
                        Spacer(Modifier.width(8.dp))
                        val elapsed by com.carlink.app.ui.components.rememberElapsedMillis(ui.connectedSince)
                        Text(stringResource(R.string.carlink_switcher_connected_for, com.carlink.app.ui.components.formatElapsed(elapsed)),
                            style = MaterialTheme.typography.labelMedium, color = scheme.onSurface, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(12.dp))
                com.carlink.app.ui.settings.RoundGlassButton(R.drawable.carlink_ic_close, stringResource(R.string.carlink_switcher_close), actions::close)
            }
            Spacer(Modifier.height(dimens.gutter))
            val night = when (ui.nightMode) {
                1 -> com.carlink.core.settings.DayNight.DAY
                2 -> com.carlink.core.settings.DayNight.NIGHT
                else -> com.carlink.core.settings.DayNight.AUTOMATIC
            }
            var sizeChanged by remember { mutableStateOf(false) }
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(dimens.targetGap)) {
                QuickTile(com.carlink.app.ui.settings.dayNightIcon(night), stringResource(R.string.carlink_switcher_night),
                    com.carlink.app.ui.settings.dayNightLabel(night),
                    active = night != com.carlink.core.settings.DayNight.AUTOMATIC, actions::cycleNightMode, Modifier.weight(1f))
                QuickTile(R.drawable.carlink_ic_display_settings, stringResource(R.string.carlink_box_floating_size),
                    ui.sizeLabel, active = sizeChanged, { actions.cycleSize(); sizeChanged = true }, Modifier.weight(1f))
                QuickTile(R.drawable.carlink_ic_display_settings, stringResource(R.string.carlink_switcher_dimmer),
                    if (ui.dimmer == 0) stringResource(R.string.carlink_switcher_dimmer_off)
                    else stringResource(R.string.carlink_switcher_dimmer_level, ui.dimmer), active = ui.dimmer > 0,
                    actions::cycleDimmer, Modifier.weight(1f))
            }
            if ((sizeChanged && com.carlink.core.autokit.BoxLink.canRestart()) || ui.canApplySize) {
                Spacer(Modifier.height(dimens.targetGap))
                IonButton(stringResource(R.string.carlink_box_size_apply_now), actions::applySize, Modifier.fillMaxWidth(), icon = R.drawable.carlink_ic_restart_alt)
            }
            Spacer(Modifier.height(dimens.targetGap))
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(dimens.targetGap)) {
                GlassButton(stringResource(R.string.carlink_box_panel_home), actions::openHome, Modifier.weight(1f), icon = R.drawable.carlink_ic_home)
                GlassButton(stringResource(R.string.carlink_home_disconnect), actions::disconnect, Modifier.weight(1f), icon = R.drawable.carlink_ic_link_off)
            }
        }
    }
}

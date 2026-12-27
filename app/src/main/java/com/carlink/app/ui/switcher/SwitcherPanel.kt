package com.carlink.app.ui.switcher

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.switcher.ButtonGeometry
import com.carlink.app.switcher.SafeInsets
import com.carlink.app.switcher.Spot
import com.carlink.app.ui.components.CarLinkMark
import com.carlink.app.ui.premium.GlassButton
import com.carlink.app.ui.premium.IonButton
import com.carlink.app.ui.theme.CarLinkTokens
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport
import com.carlink.core.detect.PairedPhone
import com.carlink.core.settings.InterfaceSize

// TODO(Phase 3): replace with our full SwitcherPanel + Cs75NavigationOverlay when FCE bar-hider and navigation bar are ported.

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

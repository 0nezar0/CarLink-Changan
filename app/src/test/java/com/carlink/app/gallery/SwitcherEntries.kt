package com.carlink.app.gallery

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.carlink.app.switcher.ButtonGeometry
import com.carlink.app.switcher.Edge
import com.carlink.app.switcher.SafeInsets
import com.carlink.app.switcher.Spot
import com.carlink.app.ui.switcher.SwitchPromptCard
import com.carlink.app.ui.switcher.SwitcherActions
import com.carlink.app.ui.switcher.SwitcherBubble
import com.carlink.app.ui.switcher.SwitcherOverlay
import com.carlink.app.ui.switcher.SwitcherPage
import com.carlink.app.ui.switcher.SwitcherUi
import com.carlink.app.ui.theme.CarLinkTokens
import com.carlink.app.ui.theme.UiProfile
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport
import com.carlink.core.settings.DayNight
import com.carlink.core.settings.InterfaceSize
import com.carlink.core.settings.WirelessPath

private val switcherConfigs = setOf("car-landscape", "tablet", "tablet-landscape", "tablet-portrait")

private object GallerySwitcherActions : SwitcherActions

private enum class At(val fx: Float, val fy: Float) { RIGHT(1f, 0.33f), LEFT(0f, 0.7f), RIGHT_LOW(1f, 0.6f) }

internal fun switcherEntries(): List<GalleryEntry> = with(HomeFakes) {
    fun ui(page: SwitcherPage = SwitcherPage.MAIN, since: Long, edge: Edge = Edge.RIGHT) = SwitcherUi(
        phoneName = "Sara’s iPhone",
        engine = Engine.CARPLAY,
        transport = Transport.WIRELESS,
        path = WirelessPath.WIFI_DIRECT,
        connectedSince = since,
        otherPhones = listOf(pixel.copy(name = "Pixel 9")),
        usbKinds = setOf(PhoneKind.ANDROID),
        interfaceSize = InterfaceSize.MEDIUM,
        customSize = 133,
        dayNight = DayNight.AUTOMATIC,
        page = page,
        edge = edge,
    )
    fun entry(name: String, phone: Boolean = false, content: @Composable () -> Unit) =
        GalleryEntry("switcher", name, configs = if (phone) switcherConfigs + "phone-portrait" else switcherConfigs, content = content)
    fun minutesAgo(m: Int) = SystemClock.elapsedRealtime() - m * 60_000L
    listOf(
        entry("button-carplay") { Scene() },
        entry("panel", phone = true) {
            val since = remember { minutesAgo(42) }
            Scene(panel = ui(since = since))
        },
        entry("panel-left") {
            val since = remember { minutesAgo(42) }
            Scene(At.LEFT, panel = ui(since = since, edge = Edge.LEFT))
        },
        entry("panel-android-auto-usb") {
            val since = remember { minutesAgo(8) }
            Scene(At.RIGHT_LOW, panel = ui(since = since).copy(
                engine = Engine.ANDROID_AUTO, phoneName = "Pixel 9", transport = Transport.USB, path = null,
                otherPhones = emptyList(), dimmer = 2))
        },
        entry("panel-connection-type") {
            val since = remember { minutesAgo(42) }
            Scene(panel = ui(SwitcherPage.CONNECTION_TYPE, since))
        },
        entry("panel-custom-size", phone = true) {
            val since = remember { minutesAgo(42) }
            Scene(panel = ui(SwitcherPage.CUSTOM_SIZE, since).copy(interfaceSize = InterfaceSize.CUSTOM))
        },
        entry("panel-size-pending", phone = true) {
            val since = remember { minutesAgo(42) }
            Scene(panel = ui(since = since).copy(interfaceSize = InterfaceSize.LARGE, sizePending = true))
        },
        entry("switch-prompt", phone = true) {
            val deadline = remember { SystemClock.uptimeMillis() + 18_600 }
            Scene { anchor, button, insets ->
                PromptAt(anchor, button, insets) {
                    SwitchPromptCard("Pixel 9", Engine.ANDROID_AUTO, Engine.CARPLAY, Transport.USB, deadline, 30_000, {}, {})
                }
            }
        },
    )
}

@Composable
private fun Scene(at: At = At.RIGHT, panel: SwitcherUi? = null,
                  extra: (@Composable (Spot, Int, SafeInsets) -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        FakeProjection()
        val density = LocalDensity.current
        val car = CarLinkTokens.profile == UiProfile.CAR
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val unit = density.density
        val buttonDp = if (car) ButtonGeometry.CAR_BUTTON_DP else ButtonGeometry.HANDHELD_BUTTON_DP
        val geometry = ButtonGeometry(w, h, (buttonDp * unit).toInt(), (ButtonGeometry.EDGE_DP * unit).toInt(),
            rightHandDrive = false)
        val spot = geometry.fromFraction(at.fx, at.fy)
        if (panel == null) {
            Box(Modifier.offset { IntOffset(spot.x, spot.y) }.size(with(density) { geometry.button.toDp() })) {
                SwitcherBubble()
            }
        } else {
            SwitcherOverlay(panel, GallerySwitcherActions)
        }
        extra?.invoke(spot, geometry.button, SafeInsets())
    }
}

@Composable
private fun PromptAt(anchor: Spot, button: Int, insets: SafeInsets, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
        val gap = 16.dp.roundToPx()
        val card = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val spot = com.carlink.app.switcher.panelSpot(anchor, button, card.width, card.height, constraints.maxWidth,
                constraints.maxHeight, insets, gap)
            card.place(spot.x, spot.y)
        }
    }
}

@Composable
private fun FakeProjection() {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (dark) Color(0xFF1B2026) else Color(0xFFE9ECEF)
    val road = if (dark) Color(0xFF3A4350) else Color.White
    val minor = if (dark) Color(0xFF2A313A) else Color(0xFFF6F7F8)
    val route = if (dark) Color(0xFF4C8DFF) else Color(0xFF2F6BFF)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(bg)
        val w = size.width
        val h = size.height
        val thin = 10f * w / 1440f
        listOf(0.17f, 0.64f).forEach { drawLine(minor, Offset(0f, h * it), Offset(w, h * it), thin) }
        listOf(0.21f, 0.53f, 0.82f).forEach { drawLine(minor, Offset(w * it, 0f), Offset(w * it, h), thin) }
        val main = Path().apply { moveTo(0f, h * 0.44f); cubicTo(w * 0.25f, h * 0.41f, w * 0.44f, h * 0.52f, w, h * 0.47f) }
        drawPath(main, road, style = Stroke(22f * w / 1440f, cap = StrokeCap.Round))
        val cross = Path().apply { moveTo(w * 0.39f, h); cubicTo(w * 0.42f, h * 0.69f, w * 0.49f, h * 0.37f, w * 0.44f, 0f) }
        drawPath(cross, road, style = Stroke(22f * w / 1440f, cap = StrokeCap.Round))
        val path = Path().apply {
            moveTo(w * 0.42f, h); cubicTo(w * 0.44f, h * 0.74f, w * 0.46f, h * 0.58f, w * 0.63f, h * 0.49f)
            cubicTo(w * 0.75f, h * 0.47f, w * 0.87f, h * 0.47f, w, h * 0.46f)
        }
        drawPath(path, route, style = Stroke(12f * w / 1440f, cap = StrokeCap.Round))
        drawCircle(route, 18f * w / 1440f, Offset(w * 0.444f, h * 0.79f))
        drawCircle(Color.White, 18f * w / 1440f, Offset(w * 0.444f, h * 0.79f), style = Stroke(5f * w / 1440f))
    }
}

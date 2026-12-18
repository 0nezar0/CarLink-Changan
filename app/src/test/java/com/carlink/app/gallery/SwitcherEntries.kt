package com.carlink.app.gallery

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import com.carlink.core.settings.ConnectionMethod
import com.carlink.core.settings.WirelessPath
import com.carlink.app.switcher.Edge
import com.carlink.app.ui.switcher.SwitchPrompt
import com.carlink.app.ui.switcher.SwitcherActions
import com.carlink.app.ui.switcher.SwitcherBubble
import com.carlink.app.ui.switcher.SwitcherOverlay
import com.carlink.app.ui.switcher.SwitcherPage
import com.carlink.app.ui.switcher.SwitcherUi

private val switcherConfigs = setOf("car-landscape", "tablet", "tablet-landscape", "tablet-portrait")

private object GallerySwitcherActions : SwitcherActions

/**
 * The floating switcher and the USB switch prompt, drawn over a stand-in for the projection
 * (the real windows are overlays above CarPlay / Android Auto).
 */
internal fun switcherEntries(): List<GalleryEntry> = with(HomeFakes) {
    fun entry(name: String, content: @Composable () -> Unit) = GalleryEntry("switcher", name, configs = switcherConfigs, content = content)
    fun ui(page: SwitcherPage = SwitcherPage.MAIN, edge: Edge = Edge.RIGHT, since: Long) = SwitcherUi(
        phoneName = iphone.name, engine = Engine.CARPLAY, transport = Transport.WIRELESS, path = WirelessPath.WIFI_DIRECT,
        connectedSince = since, otherPhones = listOf(pixel, iphone.copy(address = "AA:BB:CC:00:00:09", name = "Work iPhone")),
        method = ConnectionMethod.AUTOMATIC, page = page, edge = edge,
    )
    listOf(
        // CS75 Plus navigation bar (CarLink's accessibility overlay), open at the right edge: the real
        // button views, the CarLink icon opens CarLink's Settings.
        navBarEntry("navigation-bar", null),
        navBarEntry("navigation-bar-ar", "ar"),
        entry("bubble") {
            FakeProjection {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).size(if (com.carlink.app.ui.theme.CarLinkTokens.profile ==
                    com.carlink.app.ui.theme.UiProfile.CAR) 64.dp else 56.dp)) { SwitcherBubble() }
            }
        },
        entry("panel") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection { SwitcherOverlay(ui(since = since), GallerySwitcherActions) }
        },
        GalleryEntry("switcher", "panel-ar", configs = switcherConfigs, locale = "ar") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection { SwitcherOverlay(ui(since = since), GallerySwitcherActions) }
        },
        // A wired CarPlay session, with an Android phone plugged in as well.
        // Quick toggles in use: Night mode forced on, the dimmer on its second step.
        entry("panel-toggles") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection {
                SwitcherOverlay(ui(since = since).copy(dayNight = com.carlink.core.settings.DayNight.NIGHT, dimmer = 2),
                    GallerySwitcherActions)
            }
        },
        entry("panel-usb") {
            val since = remember { SystemClock.elapsedRealtime() - 1_394_000 }
            FakeProjection {
                SwitcherOverlay(ui(since = since).copy(phoneName = "iPhone", transport = Transport.USB, path = null,
                    usbKinds = setOf(com.carlink.core.core.PhoneKind.IPHONE, com.carlink.core.core.PhoneKind.ANDROID)),
                    GallerySwitcherActions)
            }
        },
        entry("panel-left-connection-type") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection { SwitcherOverlay(ui(SwitcherPage.CONNECTION_TYPE, Edge.LEFT, since), GallerySwitcherActions) }
        },
        // #83: a Custom size between the presets, chosen in the panel (also at phone size).
        GalleryEntry("switcher", "panel-custom", configs = switcherConfigs + "phone-portrait") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection {
                SwitcherOverlay(ui(since = since).copy(interfaceSize = com.carlink.core.settings.InterfaceSize.CUSTOM, customSize = 133),
                    GallerySwitcherActions)
            }
        },
        GalleryEntry("switcher", "panel-size-pending", configs = switcherConfigs + "phone-portrait") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection {
                SwitcherOverlay(ui(since = since).copy(interfaceSize = com.carlink.core.settings.InterfaceSize.CUSTOM,
                    customSize = 95, sizePending = true), GallerySwitcherActions)
            }
        },
        GalleryEntry("switcher", "panel-custom-size", configs = switcherConfigs + "phone-portrait") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection { SwitcherOverlay(ui(SwitcherPage.CUSTOM_SIZE, since = since).copy(customSize = 133), GallerySwitcherActions) }
        },
        GalleryEntry("switcher", "panel-custom-size-aa", configs = switcherConfigs + "phone-portrait") {
            val since = remember { SystemClock.elapsedRealtime() - 754_000 }
            FakeProjection {
                SwitcherOverlay(ui(SwitcherPage.CUSTOM_SIZE, since = since).copy(engine = Engine.ANDROID_AUTO, phoneName = pixel.name,
                    customSize = 150), GallerySwitcherActions)
            }
        },
        entry("panel-switching") {
            val since = remember { SystemClock.elapsedRealtime() - 61_000 }
            FakeProjection { SwitcherOverlay(ui(since = since).copy(switchingTo = pixel.address), GallerySwitcherActions) }
        },
        entry("switch-prompt") {
            FakeProjection {
                SwitchPrompt("Ayush’s S25 Ultra", newEngine = Engine.ANDROID_AUTO, currentEngine = Engine.CARPLAY,
                    onSwitch = {}, onDecline = {})
            }
        },
    )
}

/** A dark, map-like stand-in for the CarPlay picture: a sidebar and a few tiles. */
@Composable
private fun FakeProjection(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF26323D), Color(0xFF16202A))))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.09f).background(Color(0xFF0B0F14)))
        listOf(0.18f to 0.15f, 0.55f to 0.2f, 0.3f to 0.6f, 0.7f to 0.65f).forEach { (x, y) ->
            Box(Modifier.fillMaxSize().padding(start = (x * 1000).dp.coerceAtMost(900.dp), top = (y * 700).dp)) {
                Box(Modifier.size(120.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF3A4A58)))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).size(80.dp).clip(CircleShape).background(Color(0xFF4F87C9)))
        content()
    }
}

private fun navBarEntry(name: String, locale: String?) = GalleryEntry("switcher", name, configs = setOf("car-landscape", "tablet"), locale = locale) {
    // The overlay sits on a physical edge (Gravity.RIGHT), width 11.5% of the screen height, as in
    // Cs75NavigationOverlay. In a right-to-left language the layout direction is mirrored, so the
    // physical right edge is the "start" side there; the real buttons then mirror their arrow too.
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    // The open bar is a pill: half-circle ends, and the same gap below the top and above the bottom of the
    // screen, taken from the system's status bar height, as in Cs75NavigationOverlay.
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val density = resources.displayMetrics.density
    val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
    val statusBarHeight = if (statusBarId > 0) resources.getDimensionPixelSize(statusBarId) else 0
    val localDensity = androidx.compose.ui.platform.LocalDensity.current
    val gapPx = com.carlink.app.switcher.NavigationBarPill.gap(statusBarHeight, density)
    FakeProjection {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenHeight = constraints.maxHeight
            val width = kotlin.math.round(screenHeight * 0.115f).toInt()
            val height = com.carlink.app.switcher.NavigationBarPill.height(screenHeight, gapPx, width)
            androidx.compose.ui.viewinterop.AndroidView(
                modifier = Modifier.align(if (rtl) Alignment.CenterStart else Alignment.CenterEnd)
                    .size(
                        width = with(localDensity) { width.toDp() },
                        height = with(localDensity) { height.toDp() },
                    ),
                factory = { context ->
                    android.widget.LinearLayout(context).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(android.graphics.Color.BLACK)
                            cornerRadius = com.carlink.app.switcher.NavigationBarPill.radius(width)
                        }
                        val pad = com.carlink.app.switcher.NavigationBarPill.endPadding(width, kotlin.math.round(4 * density).toInt())
                        setPadding(0, pad, 0, pad)
                        com.carlink.app.switcher.NavigationBarButtons.populate(this, context, {}, {}, {}, {}, {})
                    }
                },
            )
        }
    }
}

package com.carlink.app.ui.home

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlink.app.R
import com.carlink.app.ui.ConnectionPrefs
import com.carlink.app.ui.HomeActivity
import com.carlink.app.ui.HomeState
import com.carlink.app.ui.Route
import com.carlink.app.ui.UiPreferences
import com.carlink.app.ui.components.engineName
import com.carlink.app.ui.theme.CarLinkTheme
import com.carlink.app.ui.theme.CarLinkTokens
import com.carlink.app.ui.theme.UiProfileDetector
import com.carlink.core.autokit.BoxKind
import com.carlink.core.autokit.BoxLink
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport
import com.carlink.core.detect.BluetoothAvailability
import com.carlink.core.settings.CarLinkPreferences

/*
 * CarLink 10168: a connection box on Home, like the other ways to connect. The box gets a status
 * cell and a Connect button while plugged in, and its connection runs on Home's dial with the same
 * four steps (reaching the box, the box answered, the phone linked, the picture).
 */

/**
 * AutoKit runs outside the phone session, so its progress becomes Home's link while the phone
 * session is idle: the dial, steps and status bar then animate exactly as for a phone.
 */
internal fun HomeUi.withBox(): HomeUi {
    val b = box
    // CarLink 10176: a phone session that is not running (blocked or failed) gives way to the box too. Car log
    // 2026-12-21 14:23:10: wireless Android Auto was blocked on Same Wi-Fi when the AutoKit session started at
    // 14:24, so Home kept the phone's failure with only its Connect button, and the box could be reached
    // only from Settings. A phone session that is connecting or connected keeps Home as before.
    if (b.kind != BoxKind.AUTOKIT || !b.inSession ||
        (home.link.stage != LinkStage.IDLE && home.link.stage != LinkStage.FAILED)) return this
    val link = LinkState(
        stage = if (b.connected) LinkStage.CONNECTED else LinkStage.CONNECTING,
        engine = b.engine, transport = Transport.USB, phoneName = BoxKind.AUTOKIT.label,
        step = b.step, stepCount = 4,
    )
    return copy(home = home.copy(link = link, connectedSince = b.connectedAt))
}

/**
 * CarLink 10169: an AI Box in Android mode (18d1:4ee1, then 18d1:2d00/2d01 once switched to accessory
 * mode), while the AI Box switch is on. Display only: the device list is read, nothing is opened or
 * claimed, and the connection path is unchanged. A Pixel phone has the same 4ee1 identity and is shown
 * as the box too while the switch is on (no reliable way to tell them apart before access).
 * CarLink 10173: 2d00/2d01 is any Android phone in accessory mode (every wired Android Auto start), so
 * it counts only when the box's 4ee1 was seen just before it ([AndroidBoxSeen]).
 */
fun androidBoxPlugged(context: Context): Boolean = runCatching {
    com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context) &&
        AndroidBoxSeen.update(context.getSystemService(android.hardware.usb.UsbManager::class.java)?.deviceList?.values.orEmpty()
            .filter { it.vendorId == 0x18d1 }.map { it.productId }.toSet(), android.os.SystemClock.elapsedRealtime())
}.getOrDefault(false)

/** CarLink 10173: tells the AI Box's accessory mode from a phone's by what was on USB just before. */
internal object AndroidBoxSeen {
    const val BOX = 0x4ee1
    private val ACCESSORY = setOf(0x2d00, 0x2d01)
    /** The box re-enumerates in accessory mode within seconds of its 4ee1 identity. */
    const val FOLLOW_MS = 30_000L

    private var boxSeenAt: Long? = null
    private var accessoryPresent = false
    private var accessoryIsBox = false

    /** [products]: the Google (18d1) product ids on USB now. True when the AI Box is among them. */
    @Synchronized fun update(products: Set<Int>, now: Long): Boolean {
        if (BOX in products) boxSeenAt = now
        val accessory = products.any { it in ACCESSORY }
        if (accessory && !accessoryPresent) accessoryIsBox = boxSeenAt?.let { now - it in 0..FOLLOW_MS } == true
        if (!accessory) accessoryIsBox = false
        accessoryPresent = accessory
        return BOX in products || (accessory && accessoryIsBox)
    }

    @Synchronized internal fun resetForTest() { boxSeenAt = null; accessoryPresent = false; accessoryIsBox = false }
}

/** The box Home shows: the core's box, else an AI Box in Android mode on USB (Android Auto). */
internal fun shownBox(core: com.carlink.core.autokit.BoxLinkState, androidBox: Boolean): com.carlink.core.autokit.BoxLinkState =
    if (core.kind == null && androidBox) com.carlink.core.autokit.BoxLinkState(kind = BoxKind.AI_BOX,
        engine = com.carlink.core.core.Engine.ANDROID_AUTO) else core

/** The connection on Home goes through the box (AutoKit's own session, or an AI Box phone session on USB). */
internal fun boxSession(ui: HomeUi): Boolean = when (ui.box.kind) {
    BoxKind.AUTOKIT -> ui.box.inSession
    BoxKind.AI_BOX -> ui.home.link.transport == Transport.USB &&
        (ui.home.link.isActive || ui.home.link.stage == LinkStage.CONNECTED)
    null -> false
}

/** A box is plugged in and nothing is connecting: Home offers its Connect button. */
internal fun boxReady(mode: HomeMode, ui: HomeUi): Boolean = ui.box.attached && !boxSession(ui) &&
    (mode == HomeMode.READY_EMPTY || mode == HomeMode.READY_PHONE || mode == HomeMode.CABLE_ONLY || mode == HomeMode.BLUETOOTH_OFF)

@Composable
internal fun boxStepNames() = listOf(
    stringResource(R.string.carlink_box_step_reaching), stringResource(R.string.carlink_box_step_answered),
    stringResource(R.string.carlink_home_step_linking), stringResource(R.string.carlink_home_step_picture),
)

/** Home's headline and sentence for a box, or null when Home shows a phone. */
@Composable
internal fun boxCopy(mode: HomeMode, ui: HomeUi, elapsed: String): Pair<String, String>? {
    val name = ui.box.kind?.label ?: return null
    // CarLink 10186: the iPhone refused the box's CarPlay 3 times; pairing again ended it in the car (10185).
    if (ui.box.pairAgain && mode != HomeMode.CONNECTED && (boxReady(mode, ui) || boxSession(ui)))
        return stringResource(R.string.carlink_box_pair_again_title) to stringResource(R.string.carlink_box_pair_again_body, name)
    if (boxReady(mode, ui)) return stringResource(R.string.carlink_box_ready_title) to stringResource(R.string.carlink_box_ready_body, name)
    if (!boxSession(ui)) return null
    // CarLink 10173: a refused USB permission is said, not hidden behind "connecting".
    if (ui.box.permissionRefused && mode != HomeMode.CONNECTED)
        return stringResource(R.string.carlink_box_permission_title) to stringResource(R.string.carlink_box_permission_body, name)
    val engine = ui.home.link.engine?.let { engineName(it) }
    return when (mode) {
        HomeMode.CONNECTED -> stringResource(R.string.carlink_box_connected_title) to
            stringResource(R.string.carlink_box_connected_body, engine ?: name, name, elapsed)
        HomeMode.CONNECTING, HomeMode.NOT_ANSWERING -> stringResource(R.string.carlink_box_connecting_title) to when {
            ui.box.kind == BoxKind.AI_BOX -> stringResource(R.string.carlink_box_body_reaching, name)
            ui.home.link.step <= 1 -> stringResource(R.string.carlink_box_body_reaching, name)
            ui.home.link.step == 2 -> ui.box.boxName?.let { stringResource(R.string.carlink_box_body_phone_named, it) }
                ?: stringResource(R.string.carlink_box_body_phone)
            else -> stringResource(R.string.carlink_box_body_picture)
        }
        else -> null
    }
}

/** The box's cell in Home's status bar: its name and state; a tap connects or opens it. */
@Composable
internal fun boxStatusItem(mode: HomeMode, ui: HomeUi, onConnect: () -> Unit, onOpen: () -> Unit): StatusItem? {
    val kind = ui.box.kind ?: return null
    val session = boxSession(ui)
    val connected = session && mode == HomeMode.CONNECTED
    val state = stringResource(when {
        connected -> R.string.carlink_box_state_connected
        session -> R.string.carlink_box_state_connecting
        else -> R.string.carlink_box_state_attached
    })
    return StatusItem(stringResource(R.string.carlink_box_chip), "${kind.label} · $state", R.drawable.carlink_ic_box,
        if (connected) CarLinkTokens.colors.success else null,
        when { connected -> onOpen; session -> null; else -> onConnect })
}

/**
 * What the box screen shows until the picture appears: Home itself with the box's progress, so the
 * driver never sees a black screen with text (the owner's request for 10168).
 */
object BoxWaitingContent {
    fun create(context: Context): View = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        val preferences = UiPreferences(context)
        val connectionPrefs = CarLinkPreferences(context)
        val actions = object : HomeActions {
            override fun disconnect() { BoxLink.cancelSession() }
            override fun retry() { BoxLink.cancelSession() }
            override fun navigate(route: Route) = openHome(context)
            override fun fix(problem: LinkProblem) = openHome(context)
            override fun openBluetoothSettings() = openHome(context)
        }
        setContent {
            val box by BoxLink.state.collectAsStateWithLifecycle()
            val profile = UiProfileDetector.detect(context, preferences.uiProfileMode)
            CarLinkTheme(profile, preferences.themeMode, preferences.interfaceScale,
                com.carlink.app.ui.theme.RenderingPolicy.lite(context, preferences.renderingMode)) {
                HomeContent(
                    HomeUi(
                        home = HomeState(LinkState.Idle, emptyList(), BluetoothAvailability.READY, null, null),
                        connection = ConnectionPrefs(connectionPrefs.autoConnectUsb, connectionPrefs.autoConnectBluetooth,
                            connectionPrefs.startOnBoot, connectionPrefs.autoConnectPaused),
                        network = null,
                        permissionsNeeded = false,
                        box = box,
                    ),
                    actions,
                )
            }
        }
    }

    private fun openHome(context: Context) {
        context.startActivity(Intent(context, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }
}


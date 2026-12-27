package com.carlink.core.connection

import android.app.Application
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Looper
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.PhoneKind
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * [SessionManager] with fake engines. The USB/Bluetooth rules each broke on the driver's head
 * unit once (v1 EngineCoordinatorTest); the path and stop-completion rules come from the engine
 * dissections (design/REBUILD_V2.md).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class SessionManagerTest {
    private val log = mutableListOf<String>()
    private val applied = mutableListOf<SessionPlan>()
    private val remembered = mutableListOf<Pair<String, WirelessPath>>()
    private val rememberedKinds = mutableListOf<Pair<String, PhoneKind?>>()
    private var problems: (SessionRequest, WirelessPath?) -> List<Problem> = { _, _ -> emptyList() }
    private var paths = listOf(WirelessPath.WIFI_DIRECT, WirelessPath.CAR_HOTSPOT)
    private var usbPresent = false
    private val engaged = mutableListOf<Engine?>()

    private inner class FakeAdapter(override val engine: Engine) : EngineAdapter {
        var listener: ((AdapterEvent) -> Unit)? = null
        var plan: SessionPlan? = null
        var session = false
        /** When false, stop completions are held until [completeStop]. */
        var stopsAtOnce = true
        private val pendingStops = mutableListOf<() -> Unit>()

        override fun start(plan: SessionPlan, listener: (AdapterEvent) -> Unit) {
            check(!session) { "started while a session still runs" }
            log += "$engine start ${plan.transport} ${plan.path}"
            this.plan = plan
            this.listener = listener
            session = true
        }

        override fun stop(onStopped: () -> Unit) = stop(false, onStopped)

        override fun stop(keepWirelessNetwork: Boolean, onStopped: () -> Unit) {
            log += "$engine stop" + if (keepWirelessNetwork) " keep" else ""
            if (stopsAtOnce) { session = false; onStopped() } else pendingStops += { session = false; onStopped() }
        }

        override fun hasSession() = session

        /** A start-up report found the engine's process alive but idle (e.g. prewarmed). */
        var orphanIdle = false
        override fun whenOrphanKnown(decide: (projecting: Boolean) -> Unit) {
            if (orphanIdle) session = false
            decide(false)
        }

        val recovered = mutableListOf<RecoveryAction>()
        var recoverWorks = true
        override fun recover(action: RecoveryAction): Boolean { recovered += action; return recoverWorks }

        fun completeStop() { pendingStops.toList().forEach { it() }; pendingStops.clear() }

        fun emit(event: AdapterEvent) = listener!!.invoke(event)
    }

    private val carPlay = FakeAdapter(Engine.CARPLAY)
    private val androidAuto = FakeAdapter(Engine.ANDROID_AUTO)

    private val env = object : SessionManager.Environment {
        override var autoConnectUsb = true
        override var autoConnectBluetooth = true
        override var autoConnectPaused = false
        /** Blocks wireless for both engines; [blockedFor] decides per engine when set. */
        var wirelessUnavailable = false
        var blockedFor: ((Engine) -> Boolean)? = null
        override fun wirelessUnavailable(engine: Engine) = blockedFor?.invoke(engine) ?: wirelessUnavailable
        var stereoChanged: (() -> Unit)? = null
        override fun recheckStereo(engine: Engine, changed: () -> Unit) { stereoChanged = changed }
        override fun preflight(request: SessionRequest, path: WirelessPath?) = problems(request, path)
        override fun wirelessPaths(request: SessionRequest) = paths
        var fixedWirelessChoice: WirelessPathChoice? = null
        override fun wirelessPathChoice(request: SessionRequest) = fixedWirelessChoice ?: WirelessPathChoice(paths)
        var noPictures = 0
        override fun carPlayPictureNeverCame() { noPictures++ }
        override fun rememberWorkingPath(engine: Engine, phoneAddress: String, path: WirelessPath) { remembered += phoneAddress to path }
        val serverMisses = mutableListOf<String>()
        override fun headUnitServerMissed(engine: Engine, phoneAddress: String) { serverMisses += phoneAddress }
        override fun rememberPhone(phoneAddress: String, kind: PhoneKind?, name: String?) { rememberedKinds += phoneAddress to kind }
        var connected: List<PhoneOption> = emptyList()
        var moduleWait: Long? = null
        var serials: (Intent?) -> String? = { null }
        override fun usbSerial(attach: Intent?) = serials(attach)
        override fun modulePhoneWaitMillis(request: SessionRequest) = moduleWait
        override fun connectedPhones() = connected
        override fun usbPhonePresent(engine: Engine) = usbPresent
        var boxHeld = false
        var blockOtherUsb = false
        override fun usbPriorityPresent() = boxHeld || (autoConnectUsb && usbPresent)
        override fun boxBlocksOtherUsb(attach: Intent?) = blockOtherUsb
        override fun onEngaged(engine: Engine?) { engaged += engine }
        override fun returnHome() { log += "home" }
        override fun log(message: String) { notes += message }
        var warmUps = 0
        var warmUpDone: (() -> Unit)? = null
        var warmUpAvailable = false
        var hotspotTries = 0
        var hotspotDone: ((Boolean) -> Unit)? = null
        var hotspotAvailable = false
        var wifiJoined = true
        var savedHotspotDetails = true
        override fun hasSavedCarHotspotDetails() = savedHotspotDetails
        override fun stationJoined() = wifiJoined
        var iphoneHotspot = false
        var liveHotspotLink = false
        override fun liveLinkOnCarHotspot() = liveHotspotLink
        override fun onIphoneHotspot() = iphoneHotspot
        override fun turnOnCarHotspot(done: (Boolean) -> Unit): Boolean {
            if (!hotspotAvailable) return false
            hotspotTries++
            hotspotDone = done
            return true
        }
        var checkHotspotClients = false
        var clientReading: SessionManager.CarHotspotClientReading? = null
        var hotspotRestarts = 0
        var hotspotRestartDone: ((Boolean) -> Unit)? = null
        override fun canCheckCarHotspotClients() = checkHotspotClients
        override fun watchCarHotspotClients() = object : SessionManager.CarHotspotClientWatch {
            override fun reading() = clientReading
            override fun close() {}
        }
        override fun restartEmptyCarHotspot(stillEmpty: () -> Boolean, done: (Boolean) -> Unit): Boolean {
            if (!stillEmpty()) return false
            hotspotRestarts++
            hotspotRestartDone = done
            return true
        }
        override fun warmUp(request: SessionRequest, done: () -> Unit): Boolean {
            if (!warmUpAvailable) return false
            warmUps++
            warmUpDone = done
            return true
        }
    }
    private val notes = mutableListOf<String>()
    private var profiles = ConnectionProfiles()

    private fun manager(owners: SessionOwners? = null) = SessionManager(
        mapOf(Engine.CARPLAY to carPlay, Engine.ANDROID_AUTO to androidAuto), env,
        applySettings = { applied += it }, worker = { it.run() }, profiles = profiles, owners = owners,
    )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun advance(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    private val starts get() = log.filter { "start" in it }

    @Test fun replacementTagsTheOldAttemptAndDelayedStopWithTheOldTrace() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.stopsAtOnce = false
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue(notes.any { it == "CARPLAY attempt 1 closed: stopped #s1" })
        assertTrue(notes.any { it.startsWith("start ANDROID_AUTO") && it.endsWith("#s2") })
        assertEquals(1, notes.count { it == "#s1 ended: replaced by #s2 (state=Active)" })
        assertTrue(notes.none { it.startsWith("CARPLAY stopped in") })
        carPlay.completeStop(); idle()
        assertEquals(1, notes.count { it.startsWith("CARPLAY stopped in") && it.endsWith("#s1") })
        assertTrue(notes.none { it.startsWith("CARPLAY stopped in") && it.endsWith("#s2") })
        m.stop(); m.stop(); idle()
        assertEquals(1, notes.count { it.startsWith("#s2 ended:") })
    }

    @Test fun blockedSettingsRecheckKeepsTraceAndReclaimsTheSameNumberWithANewToken() {
        problems = { _, _ -> listOf(Problem.WIFI_OFF) }
        val store = MemoryOwnerStore()
        val owners = SessionOwners(store, 100, { 10_000L }, { true }, {})
        val m = manager(owners)
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(OwnerPhase.IDLE, owners.read().phase)
        assertEquals(100, owners.read().lastReleasedPid)
        assertEquals(1, owners.read().session)
        problems = { _, _ -> emptyList() }
        m.onSettingsChanged(); idle()
        assertEquals(1, applied.single().diagnosticSession)
        assertEquals(1, owners.read().session)
        assertTrue(owners.read().token.isNotEmpty())
        assertEquals(m.ownerToken, owners.read().token)
        assertTrue(notes.any { it == "settings changed; checking the blocked request again #s1" })
        assertEquals(1, notes.count { it.startsWith("start CARPLAY ") })
        assertTrue(notes.none { it.startsWith("#s1 ended:") })
    }

    @Test fun blockedSettingsRecheckLinksOneNewClaimWhenAnotherProcessUsedTheRecord() {
        problems = { _, _ -> listOf(Problem.WIFI_OFF) }
        val store = MemoryOwnerStore()
        val owners = SessionOwners(store, 100, { 10_000L }, { true }, {})
        val other = SessionOwners(store, 200, { 10_000L }, { true }, {})
        val m = manager(owners)
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        val intervening = other.claimUser("ANDROID_AUTO", "WIRELESS", null)
        other.publish(intervening.token, OwnerPhase.IDLE, null)
        m.onSettingsChanged(); idle()
        assertEquals(3, owners.read().session)
        problems = { _, _ -> emptyList() }
        m.onSettingsChanged(); idle()
        assertEquals(3, owners.read().session)
        assertEquals(m.ownerToken, owners.read().token)
        assertEquals(1, applied.single().diagnosticSession)
        assertEquals(listOf("trace #s1 now holds claim #s3"), notes.filter { it.startsWith("trace #s") })
    }

    @Test fun replacingBlockedRequestEndsItsTraceAndKeepsTheNewOwner() {
        problems = { request, _ -> if (request.engine == Engine.CARPLAY) listOf(Problem.WIFI_OFF) else emptyList() }
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val m = manager(owners)
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, notes.count { it == "#s1 ended: replaced by #s2 (state=Blocked)" })
        assertEquals(2, owners.read().session)
        assertEquals(m.ownerToken, owners.read().token)
        assertTrue(owners.read().token.isNotEmpty())
    }

    // --- Basic flow ---------------------------------------------------------------------------

    @Test fun connectWritesSettingsThenStartsOnTheFirstPath() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel")
        idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT"), starts)
        assertEquals(WirelessPath.WIFI_DIRECT, applied.single().path)
        assertEquals(Engine.ANDROID_AUTO, engaged.last())
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertEquals(listOf("AA:BB" to WirelessPath.WIFI_DIRECT), remembered)
    }

    @Test fun confirmingTheAiBoxRestartsTheRunningUsbSessionOnce() {
        val m = manager(SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {}))
        m.onUsbPhone(PhoneKind.ANDROID, "Box", Intent()); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertFalse(applied.single().aiBox)
        m.restartAsAiBox(); idle()
        assertEquals(2, starts.size)
        assertTrue(applied.last().aiBox)
        assertNull(applied.last().usbAttach)
        m.restartAsAiBox(); idle()
        assertEquals(2, starts.size)
    }

    @Test fun aRetryOfTheAiBoxIsStillTheBoxAndALaterPhoneIsNot() {
        val m = manager()
        m.connect(null, PhoneKind.ANDROID, null, Transport.USB, aiBox = true); idle()
        m.retry(); idle()
        assertEquals(listOf(true, true), applied.map { it.aiBox })
        m.stop(); idle()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", Intent()); idle()
        assertFalse(applied.last().aiBox)
    }

    @Test fun confirmingTheAiBoxLeavesOtherSessionsAlone() {
        val m = manager()
        m.restartAsAiBox(); idle()
        assertTrue(starts.isEmpty())
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        m.restartAsAiBox(); idle()
        assertEquals(1, starts.size)
    }

    @Test fun aTapDoesNotSaveTheListedTypeButAConnectionDoes() { // module stereo, 2026-11-08
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Car phone"); idle()
        assertEquals(listOf<Pair<String, PhoneKind?>>("AA:BB" to null), rememberedKinds)
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals("AA:BB" to PhoneKind.ANDROID, rememberedKinds.last())
    }

    @Test fun anIdleEngineProcessFoundAtStartUpIsNotStopped() { // 2026-11-10: prewarmed ":aa"
        androidAuto.session = true
        androidAuto.orphanIdle = true
        manager(); idle()
        assertTrue(log.none { "stop" in it })
        assertTrue(notes.none { "orphaned" in it })
    }

    @Test fun connectingTheSamePhoneAgainKeepsTheRunningAttempt() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.connect("aa:bb", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(1, starts.size)
        m.connect("CC:DD", PhoneKind.IPHONE, "Other"); idle()
        assertEquals(2, starts.size)
    }

    @Test fun blockedRequestsNeverOpenAnEngine() {
        problems = { _, _ -> listOf(Problem.BLUETOOTH_OFF) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone")
        idle()
        assertTrue(starts.isEmpty())
        assertEquals(listOf(Problem.BLUETOOTH_OFF), (m.state.value as SessionState.Blocked).problems)
        problems = { _, _ -> emptyList() }
        m.retry(); idle()
        assertEquals(1, starts.size)
    }

    @Test fun anOffCarHotspotIsSwitchedOnOnceAndTheStartTriedAgain() { // #36
        problems = { _, _ -> listOf(Problem.CAR_HOTSPOT_OFF) }
        env.hotspotAvailable = true
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, env.hotspotTries)
        problems = { _, _ -> emptyList() }
        env.hotspotDone!!(true); idle()
        assertEquals(1, starts.size)
    }

    @Test fun aHotspotReadAsOffUnderALiveLinkIsNeverSwitchedOn() { // CS75 2026-12-16: tethering restarted under a connected session
        problems = { _, _ -> listOf(Problem.CAR_HOTSPOT_OFF) }
        env.hotspotAvailable = true
        env.liveHotspotLink = true
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(0, env.hotspotTries)
        assertTrue(notes.any { it.startsWith("car hotspot reads off, but a live link runs on it") })
        // Without a live link the hotspot is switched on as before.
        env.liveHotspotLink = false
        m.connect("CC:DD", PhoneKind.ANDROID, "Other"); idle()
        assertEquals(1, env.hotspotTries)
    }

    @Test fun aHotspotThatStaysOffIsTriedOnlyOncePerStart() { // #36
        problems = { _, _ -> listOf(Problem.CAR_HOTSPOT_OFF) }
        env.hotspotAvailable = true
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        env.hotspotDone!!(false); idle()
        m.onSettingsChanged(); idle()
        assertEquals(1, env.hotspotTries)
        assertTrue(m.state.value is SessionState.Blocked)
        // Another problem alongside it: no try.
        problems = { _, _ -> listOf(Problem.CAR_HOTSPOT_OFF, Problem.LOCATION_OFF) }
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, env.hotspotTries)
    }

    @Test fun aSettingsChangeChecksABlockedRequestAgain() { // tablet 2026-10-20: stuck on "Add your Wi-Fi password"
        problems = { _, _ -> listOf(Problem.SAME_WIFI_DETAILS) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        problems = { _, _ -> emptyList() }
        m.onSettingsChanged(); idle()
        assertEquals(1, starts.size)
        // A running session is left alone.
        m.onSettingsChanged(); idle()
        assertEquals(1, starts.size)
    }

    @Test fun aLostPairingBlocksThatPhoneAndStopsItsAttemptButNotAnotherPhonesSession() {
        val m = manager()
        m.onPairingLost("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        val blocked = m.state.value as SessionState.Blocked
        assertEquals(listOf(Problem.PAIRING_LOST), blocked.problems)
        assertEquals(LinkProblem.PAIRING_LOST, blocked.toLinkState().problem)
        assertEquals("iPhone", blocked.toLinkState().phoneName)
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onPairingLost("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        m.onPairingLost("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(m.state.value is SessionState.Active)
    }

    @Test fun retryRestartsARunningAttempt() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.retry(); idle()
        assertEquals(2, starts.size)
    }

    // --- Paths --------------------------------------------------------------------------------

    @Test fun onlyPathRelatedFailuresMoveToTheNextPathAndTheDriverSeesNoFailureInBetween() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.PHONE_REFUSED_WIFI)); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT", "ANDROID_AUTO start WIRELESS CAR_HOTSPOT"), starts)
        assertTrue(m.state.value is SessionState.Active)
        assertEquals(2, (m.state.value as SessionState.Active).attempt)
        // The last path failing is shown.
        androidAuto.emit(AdapterEvent.Failed(FailureReason.PHONE_REFUSED_WIFI)); idle()
        assertTrue(m.state.value is SessionState.Failed)
    }

    @Test fun bluetoothFailuresDoNotAbandonThePath() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Failed(FailureReason.BLUETOOTH)); idle()
        assertEquals(1, starts.size)
        assertEquals(FailureReason.BLUETOOTH, (m.state.value as SessionState.Failed).reason)
        assertEquals("Home names the step it failed on", ProgressStage.WAITING_FOR_PHONE, (m.state.value as SessionState.Failed).stage)
    }

    @Test fun theNextSessionStartsOnlyAfterTheEngineFinishedStopping() {
        carPlay.stopsAtOnce = false
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Failed(FailureReason.PHONE_NEVER_REACHED_CAR)); idle()
        assertEquals("the next path waits for the old teardown", 1, starts.size)
        carPlay.completeStop(); idle()
        assertEquals(2, starts.size)
    }

    @Test fun switchingEnginesStopsTheOtherFirst() {
        androidAuto.stopsAtOnce = false
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        m.connect("CC:DD", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(1, starts.size)
        androidAuto.completeStop(); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT", "CARPLAY start WIRELESS WIFI_DIRECT"), starts)
    }

    @Test fun eventsFromAStoppedSessionAreIgnored() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        val old = androidAuto.listener!!
        m.stop(); idle()
        old(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Idle, m.state.value)
    }

    // --- Triggers (ported v1 regressions) -----------------------------------------------------

    @Test fun usbReattachDuringAUsbSessionIsLeftToTheEngine() {
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED)); idle()
        repeat(5) { m.onUsbPhone(PhoneKind.IPHONE, "iPhone", Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED)) }
        idle()
        assertEquals(listOf("CARPLAY start USB null"), starts)
    }

    @Test fun usbAttachRightAfterTheDriverStoppedDoesNotRestart() {
        val m = manager()
        usbPresent = true // still plugged in when the driver stops: the next attach is re-enumeration
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        m.disconnect(); idle()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        assertEquals(1, starts.size)
        advance(SessionManager.REENUMERATION_WINDOW_MILLIS + 1)
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        assertEquals(2, starts.size)
    }

    @Test fun aPhoneUnpluggedBeforeTheDriverStoppedStartsWhenPluggedIn() { // tablet 2026-10-20
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        usbPresent = false
        m.disconnect(); idle()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        assertEquals(2, starts.size)
    }

    @Test fun bluetoothNeverInterruptsARunningSessionAndRespectsThePause() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, starts.size)
        // It is offered instead, once.
        assertEquals("Pixel", m.pendingSwitch.value?.phoneName)
        assertEquals(Transport.WIRELESS, m.pendingSwitch.value?.transport)
        m.declineSwitch()
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(null, m.pendingSwitch.value)
        m.disconnect(); idle()
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, starts.size)
    }

    @Test fun aPluggedInPhoneIsNeverStartedWirelesslyByItself() {
        usbPresent = true
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onBluetoothPhone("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(starts.isEmpty())
        // During its USB session, the same phone's Bluetooth is not offered as a wireless switch.
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        m.onBluetoothPhone("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(listOf("CARPLAY start USB null"), starts)
        assertEquals(null, m.pendingSwitch.value)
        // With USB auto-start off, the driver chose not to use the cable: wireless starts as before.
        m.stop(); idle()
        env.autoConnectUsb = false
        m.onBluetoothPhone("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals("CARPLAY start WIRELESS WIFI_DIRECT", starts.last())
    }

    @Test fun attachedBoxBlocksBothAutomaticWirelessEnginesEvenWithoutUsbAutoStart() {
        val m = manager()
        env.boxHeld = true
        env.autoConnectUsb = false
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Android"); idle()
        assertTrue(starts.isEmpty())
        assertEquals(null, m.pendingChoice.value)
        assertEquals(null, m.pendingSwitch.value)
        env.boxHeld = false
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Android"); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT"), starts)
    }

    @Test fun automaticWirelessYieldsToTheOtherUsbEngineAfterStop() {
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        carPlay.stopsAtOnce = false
        usbPresent = true
        m.onUsbPhone(PhoneKind.ANDROID, "Android", null); idle()
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT"), starts)
        carPlay.completeStop(); idle()
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT", "ANDROID_AUTO start USB null"), starts)
    }

    @Test fun autoKitWaitsForTheAutomaticWirelessEngineToStopAndHonoursManualChoice() {
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.stopsAtOnce = false
        var opened = 0
        assertTrue(m.yieldAutomaticWirelessToBox { opened++ })
        idle()
        assertEquals(0, opened)
        carPlay.completeStop(); idle()
        assertEquals(1, opened)
        env.boxHeld = true
        m.connect("CC:DD", PhoneKind.ANDROID, "Android"); idle()
        assertFalse(m.yieldAutomaticWirelessToBox { opened++ })
        assertEquals(1, opened)
    }

    @Test fun automaticStartFallsBackIfThePreferredCarHotspotCannotStart() {
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val order = listOf(WirelessPath.CAR_HOTSPOT, WirelessPath.SAME_WIFI, WirelessPath.WIFI_DIRECT)
        env.fixedWirelessChoice = WirelessPathChoice(order, "order=$order reason=test")
        problems = { _, path -> if (path == WirelessPath.CAR_HOTSPOT) listOf(Problem.CAR_HOTSPOT_OFF) else emptyList() }
        env.hotspotAvailable = false
        val m = manager(owners)
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(WirelessPath.SAME_WIFI, carPlay.plan!!.path)
        assertTrue(m.ownsSession())
    }

    @Test fun automaticStartFallsBackIfEnablingTheCarHotspotFailsLater() {
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val order = listOf(WirelessPath.CAR_HOTSPOT, WirelessPath.SAME_WIFI, WirelessPath.WIFI_DIRECT)
        env.fixedWirelessChoice = WirelessPathChoice(order, "order=$order reason=test")
        problems = { _, path -> if (path == WirelessPath.CAR_HOTSPOT) listOf(Problem.CAR_HOTSPOT_OFF) else emptyList() }
        env.hotspotAvailable = true
        val m = manager(owners)
        m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Android"); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        assertTrue(m.ownsSession())
        env.hotspotDone!!(false); idle()
        assertEquals(WirelessPath.SAME_WIFI, androidAuto.plan!!.path)
        assertTrue(m.ownsSession())
    }

    @Test fun confirmedBoxRejectsAutomaticStartFromAnotherUsbDevice() {
        val m = manager()
        env.blockOtherUsb = true
        m.onUsbPhone(PhoneKind.ANDROID, "Passenger", null); idle()
        assertTrue(starts.isEmpty())
        env.blockOtherUsb = false
        m.onUsbPhone(PhoneKind.ANDROID, "Box", null); idle()
        assertEquals(listOf("ANDROID_AUTO start USB null"), starts)
    }

    @Test fun pendingWirelessOfferClearsWhenUsbAppears() {
        val m = manager()
        env.connected = listOf(PhoneOption("EE:FF", "iPhone", PhoneKind.IPHONE, present = true))
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue(m.pendingChoice.value != null)
        env.boxHeld = true
        m.onUsbInventoryChanged()
        assertEquals(null, m.pendingChoice.value)
    }

    // --- A stereo whose Bluetooth is an external module ------------------------------------------

    @Test fun wirelessIsBlockedForBothEnginesBeforeAnyEngineStarts() {
        env.wirelessUnavailable = true
        env.warmUpAvailable = true
        val m = manager()
        for (kind in listOf(PhoneKind.IPHONE, PhoneKind.ANDROID)) {
            m.connect("AA:BB", kind, "Phone"); idle()
            val blocked = m.state.value as SessionState.Blocked
            assertEquals(kind.engine, blocked.request.engine)
            assertEquals(listOf(Problem.EXTERNAL_BLUETOOTH), blocked.problems)
            assertEquals(com.carlink.core.core.LinkProblem.EXTERNAL_BLUETOOTH, m.state.value.toLinkState().problem)
        }
        // No engine, no settings write (no Wi-Fi Direct group), no Bluetooth warm-up.
        assertTrue(starts.isEmpty())
        assertTrue(applied.isEmpty())
        assertEquals(0, env.warmUps)
        // Try again stays blocked; it does not loop through the engines.
        m.retry(); idle()
        assertTrue(starts.isEmpty())
        assertTrue(m.state.value is SessionState.Blocked)
    }

    @Test fun usbIsNeverBlockedOnAStereoWithAnExternalModule() {
        env.wirelessUnavailable = true
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        assertEquals(listOf("ANDROID_AUTO start USB null"), starts)
        m.stop(); idle()
        m.connect(null, PhoneKind.IPHONE, "iPhone", Transport.USB); idle()
        assertEquals("CARPLAY start USB null", starts.last())
        assertTrue(m.state.value is SessionState.Active)
    }

    @Test fun automaticWirelessStartsAreSkippedOnAStereoWithAnExternalModule() {
        env.wirelessUnavailable = true
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue(starts.isEmpty())
        // Skipped, not blocked: Home keeps its ready state instead of showing a failure on its own.
        assertEquals(SessionState.Idle, m.state.value)
        // And a USB session gets no wireless switch offer.
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        m.onBluetoothPhone("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(null, m.pendingSwitch.value)
    }

    @Test fun twoPhonesOfBothKindsOnBluetoothAskInsteadOfRacing() {
        val m = manager()
        env.connected = listOf(PhoneOption("EE:FF", "iPhone", PhoneKind.IPHONE, present = true))
        m.onBluetoothPhone("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue("nothing starts while the driver chooses", starts.isEmpty())
        assertEquals(listOf("EE:FF", "CC:DD"), m.pendingChoice.value?.map { it.address })
        m.choosePhone(m.pendingChoice.value!!.first { it.kind == PhoneKind.IPHONE }); idle()
        assertEquals(null, m.pendingChoice.value)
        assertEquals(Engine.CARPLAY, (m.state.value as SessionState.Active).request.engine)
        // One phone only: it starts as before.
        m.stop(); idle(); env.connected = emptyList()
    }

    @Test fun theModuleSettingUnblocksAndroidAutoAndModuleCarPlay() {
        // DeviceEnvironment: blocked only for the four external classifications; the setting lifts it for Android Auto only.
        for (stereo in com.carlink.core.detect.StereoBluetooth.entries) {
            val expected = stereo == com.carlink.core.detect.StereoBluetooth.ZLINK_DAEMON ||
                stereo == com.carlink.core.detect.StereoBluetooth.ZJ_SOCKET ||
                stereo == com.carlink.core.detect.StereoBluetooth.FYT_MODULE ||
                stereo == com.carlink.core.detect.StereoBluetooth.EXTERNAL_UNKNOWN
            for (engine in Engine.entries) {
                // An answering ZLink daemon carries Android Auto without the opt-in (moduleEnabled).
                val auto = stereo == com.carlink.core.detect.StereoBluetooth.ZLINK_DAEMON && engine == Engine.ANDROID_AUTO
                assertEquals("$stereo $engine", expected && !auto, DeviceEnvironment.wirelessBlocked(stereo, moduleOn = false, engine))
            }
            assertEquals(stereo.name, false, DeviceEnvironment.wirelessBlocked(stereo, moduleOn = true, Engine.ANDROID_AUTO))
            // CarPlay through the module: an answering ZLink daemon (#24) or FYT's /dev/rf_serial (#11), only with the opt-in.
            val zbt = stereo == com.carlink.core.detect.StereoBluetooth.ZLINK_DAEMON ||
                stereo == com.carlink.core.detect.StereoBluetooth.FYT_MODULE
            assertEquals(stereo.name, expected && !zbt, DeviceEnvironment.wirelessBlocked(stereo, moduleOn = true, Engine.CARPLAY))
        }
        env.blockedFor = { DeviceEnvironment.wirelessBlocked(com.carlink.core.detect.StereoBluetooth.EXTERNAL_UNKNOWN, moduleOn = true, it) }
        val m = manager()
        // Home's wireless auto-start still skips an iPhone (checked first: a session end starts a cooldown).
        m.onHomeShown("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(starts.isEmpty())
        assertEquals(SessionState.Idle, m.state.value)
        // Android Auto starts wirelessly...
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT"), starts)
        m.stop(); idle()
        // ...CarPlay stays blocked with "Wireless isn't available on this stereo yet", before any engine.
        m.connect("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        val blocked = m.state.value as SessionState.Blocked
        assertEquals(listOf(Problem.EXTERNAL_BLUETOOTH), blocked.problems)
        assertEquals(com.carlink.core.core.LinkProblem.EXTERNAL_BLUETOOTH, m.state.value.toLinkState().problem)
        assertEquals(1, starts.size)
    }

    @Test fun aStartBlockedByAnEarlyStereoProbeStartsWhenTheProbeChanges() {
        // 2026-11-15: the car woke, the first probe said "external module", the next said otherwise.
        env.wirelessUnavailable = true
        val m = manager()
        m.connect("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(listOf(Problem.EXTERNAL_BLUETOOTH), (m.state.value as SessionState.Blocked).problems)
        env.wirelessUnavailable = false
        env.stereoChanged!!.invoke(); idle()
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT"), starts)
    }

    @Test fun aStereoProbeThatStillBlocksDoesNotRestart() {
        env.wirelessUnavailable = true
        val m = manager()
        m.connect("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        env.stereoChanged!!.invoke(); idle()
        assertTrue(starts.isEmpty())
        assertTrue(m.state.value is SessionState.Blocked)
    }

    @Test fun aStereoProbeAfterTheDriverMovedOnDoesNothing() {
        env.wirelessUnavailable = true
        val m = manager()
        m.connect("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        m.stop()
        env.wirelessUnavailable = false
        env.stereoChanged!!.invoke(); idle()
        assertTrue(starts.isEmpty())
    }

    @Test fun theEnginesOwnRefusalStillShowsTheExternalBluetoothProblem() {
        env.blockedFor = { DeviceEnvironment.wirelessBlocked(com.carlink.core.detect.StereoBluetooth.EXTERNAL_UNKNOWN, moduleOn = true, it) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.EXTERNAL_BLUETOOTH, "this unit's Bluetooth is an external module")); idle()
        val failed = m.state.value as SessionState.Failed
        assertEquals(FailureReason.EXTERNAL_BLUETOOTH, failed.reason)
        assertEquals("not path-related: no second path", 1, starts.size)
        assertEquals(com.carlink.core.core.LinkProblem.EXTERNAL_BLUETOOTH, failed.toLinkState().problem)
    }

    @Test fun theModuleSettingPicksTheEngineRouteOnlyWhereAModuleWasFound() {
        val zbt = com.andrerinas.openheadunit.connection.ExternalBtTransportPolicy.Route.ZBT
        val blink = com.andrerinas.openheadunit.connection.ExternalBtTransportPolicy.Route.BLINK
        val zj = com.andrerinas.openheadunit.connection.ExternalBtTransportPolicy.Route.ZJ_SOCKET
        for (stereo in com.carlink.core.detect.StereoBluetooth.entries) {
            val auto = if (stereo == com.carlink.core.detect.StereoBluetooth.ZLINK_DAEMON) zbt else null
            assertEquals(stereo.name, auto, DeviceEnvironment.moduleRoute(stereo, moduleOn = false))
            val expected = when (stereo) {
                com.carlink.core.detect.StereoBluetooth.ZLINK_DAEMON, com.carlink.core.detect.StereoBluetooth.EXTERNAL_UNKNOWN -> zbt
                com.carlink.core.detect.StereoBluetooth.FYT_MODULE -> blink
                com.carlink.core.detect.StereoBluetooth.ZJ_SOCKET -> zj
                else -> null
            }
            assertEquals(stereo.name, expected, DeviceEnvironment.moduleRoute(stereo, moduleOn = true))
            // Every stereo the setting unblocks gets a module route; none is unblocked onto Android's own radio.
            if (stereo.blocksWireless) assertEquals(stereo.name, true, DeviceEnvironment.moduleRoute(stereo, true) != null)
        }
    }

    @Test fun anUnreachableModuleFailsOnceAndPointsToTheCable() {
        env.blockedFor = { DeviceEnvironment.wirelessBlocked(com.carlink.core.detect.StereoBluetooth.EXTERNAL_UNKNOWN, moduleOn = true, it) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.EXTERNAL_MODULE, "the stereo's Bluetooth module could not be reached over BLINK")); idle()
        val failed = m.state.value as SessionState.Failed
        assertEquals(FailureReason.EXTERNAL_MODULE, failed.reason)
        assertEquals("not path-related: no second path", 1, starts.size)
        assertEquals(com.carlink.core.core.LinkProblem.EXTERNAL_MODULE, failed.toLinkState().problem)
    }

    @Test fun anEventAfterTheSessionFailedIsIgnoredAndNamedInTheLog() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.EXTERNAL_MODULE, "the module did not answer")); idle()
        val failed = m.state.value
        androidAuto.emit(AdapterEvent.Retrying(1, FailureReason.BLUETOOTH, "late")); idle()
        assertEquals("a late event changes nothing", failed, m.state.value)
        assertTrue(notes.toString(), notes.any { it.startsWith("ANDROID_AUTO attempt ") && " closed: failed" in it })
        assertTrue(notes.toString(), notes.any { "ANDROID_AUTO ignored Retrying from attempt " in it && "attempt none is current" in it })
        assertTrue(notes.toString(), notes.none { "retrying at" in it })
    }

    @Test fun usbSessionEndsWhenThePhoneStaysUnplugged() {
        usbPresent = true
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        usbPresent = false
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_AA_START_GRACE_MILLIS - 1)
        assertTrue(m.state.value is SessionState.Active)
        advance(2)
        assertEquals(SessionState.Idle, m.state.value)
        assertEquals(listOf("ANDROID_AUTO stop", "home"), log.takeLast(2))
        assertTrue(env.autoConnectPaused)
    }

    @Test fun usbSessionSurvivesAReenumerationDetach() {
        usbPresent = true
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        usbPresent = false
        m.onUsbDetached()
        // 10208 ended the session after 3.5 s, before the box came back at 5–6 s.
        advance(6_000)
        assertTrue(m.state.value is SessionState.Active)
        m.onBluetoothPhone("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onHomeShown("CC:DD", PhoneKind.ANDROID, "Phone"); idle()
        assertEquals(listOf("ANDROID_AUTO start USB null"), starts)
        assertEquals(null, m.pendingSwitch.value)
        usbPresent = true
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        advance(SessionManager.USB_GONE_AA_START_GRACE_MILLIS + 1)
        assertEquals(SessionState.Phase.Connected, active(m).phase)
        assertEquals(listOf("ANDROID_AUTO start USB null"), starts)
        assertTrue(notes.none { "unplugged; ending" in it })
        assertTrue(log.none { it == "ANDROID_AUTO stop" })
    }

    @Test fun wiredCarPlayStillUsesTheOriginalStartupDetachGrace() {
        usbPresent = true
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        usbPresent = false
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_GRACE_MILLIS + 1)
        assertEquals(SessionState.Idle, m.state.value)
    }

    @Test fun unpluggingWiredAndroidAutoAfterTheFirstPictureStillReturnsHomeQuickly() {
        usbPresent = true
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        usbPresent = false
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_CONNECTED_GRACE_MILLIS + 1)
        assertEquals(SessionState.Idle, m.state.value)
        assertEquals(listOf("ANDROID_AUTO stop", "home"), log.takeLast(2))
    }

    @Test fun anOrphanedSessionIsStoppedAtStartup() {
        androidAuto.session = true
        manager()
        idle()
        assertEquals(listOf("ANDROID_AUTO stop"), log)
    }

    @Test fun theDriverExitingPausesAutomaticStarts() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Ended(byUser = true)); idle()
        assertEquals(SessionState.Idle, m.state.value)
        assertTrue(env.autoConnectPaused)
    }

    @Test fun aSecondUsbPhoneAsksBeforeTakingOver() {
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        assertEquals("nothing replaced yet", 1, starts.size)
        assertEquals("Pixel", m.pendingSwitch.value?.phoneName)
        m.declineSwitch(); idle()
        assertEquals(null, m.pendingSwitch.value)
        assertEquals(1, starts.size)
        m.onUsbPhone(PhoneKind.ANDROID, "Pixel", null); idle()
        m.acceptSwitch(); idle()
        assertEquals(listOf("CARPLAY start USB null", "ANDROID_AUTO start USB null"), starts)
    }

    @Test fun aRealPlugInRightAfterStoppingAWirelessSessionStarts() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        m.disconnect(); idle()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT", "CARPLAY start USB null"), starts)
    }

    @Test fun unpluggingAConnectedUsbPhoneReturnsHomeQuickly() {
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_CONNECTED_GRACE_MILLIS + 1)
        assertEquals(SessionState.Idle, m.state.value)
        assertEquals("home", log.last())
    }

    @Test fun unpluggingAPhoneClearsItsBlockedUsbRequest() { // tablet 2026-10-20: "Allow" stayed after unplugging
        val m = manager()
        problems = { _, _ -> listOf(Problem.VPN_CONSENT) }
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        usbPresent = false
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_GRACE_MILLIS + 1)
        assertEquals(SessionState.Idle, m.state.value)
    }

    @Test fun aReplugWithinTheGraceKeepsTheBlockedRequest() {
        val m = manager()
        problems = { _, _ -> listOf(Problem.VPN_CONSENT) }
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        usbPresent = true // the phone is back within the grace
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_GRACE_MILLIS + 1)
        assertTrue(m.state.value is SessionState.Blocked)
    }

    @Test fun homeShownConnectsTheLastPhoneOnceAndRespectsThePause() {
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT"), starts)
        m.stop(); idle()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals("cooldown", 1, starts.size)
        advance(SessionManager.HOME_AUTO_START_COOLDOWN_MILLIS + 1)
        env.autoConnectPaused = true
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals("paused by the driver", 1, starts.size)
    }

    @Test fun accOnLiftsTheHomeCooldownsButNotThePause() {
        val m = manager()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.stop(); idle()
        m.onCarStarted()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals("the car started: no cooldown", 2, starts.size)
        m.stop(); idle()
        env.autoConnectPaused = true
        m.onCarStarted()
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals("paused by the driver", 2, starts.size)
    }

    @Test fun unpluggingAUsbPhoneNeverStartsTheLastWirelessPhone() {
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "S25", null); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_CONNECTED_GRACE_MILLIS + 1)
        m.onHomeShown("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(listOf("ANDROID_AUTO start USB null"), starts)
        assertTrue(env.autoConnectPaused)
    }

    // --- RELIABILITY_AUDIT 2026-10-09: truthful progress and the stall watchdog -----------------

    private fun active(m: SessionManager) = m.state.value as SessionState.Active
    private fun link(m: SessionManager) = m.state.value.toLinkState()

    @Test fun aUsbPhoneThatNeverAnswersIsSaidSoAfterTenSeconds() {
        // K4.4: the hint was wireless-only, so a locked phone or a stale accessory showed a busy bar.
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "S25", null); idle()
        androidAuto.emit(AdapterEvent.Progress(1, 3, ProgressStage.WAITING_FOR_PHONE)); idle()
        advance(SessionManager.NOT_ANSWERING_MILLIS - 100)
        assertEquals(ProgressStage.WAITING_FOR_PHONE, (active(m).phase as SessionState.Phase.Progress).stage)
        advance(200)
        assertEquals(ProgressStage.PHONE_NOT_ANSWERING, (active(m).phase as SessionState.Phase.Progress).stage)
        assertEquals(DETAIL_PHONE_NOT_ANSWERING, link(m).detail)
        assertEquals(Notice.Kind.PHONE_NOT_ANSWERING, active(m).notice?.kind)
    }

    @Test fun anotherPhoneSwappedOntoTheCableIsOfferedNotTakenForReEnumeration() {
        val first = Intent("first"); val second = Intent("second")
        env.serials = { it?.action?.let { a -> "SERIAL-$a" } }
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone A", first); idle()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone A", first); idle()
        assertEquals("the same phone re-enumerating is left to the engine", null, m.pendingSwitch.value)
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone B", second); idle()
        assertEquals("iPhone B", m.pendingSwitch.value?.phoneName)
    }

    @Test fun aModuleStereoWaitsForTheModulesOwnPageBeforeSayingNotAnswering() {
        // 2026-11-04: "not answering" at 10 s while the module's cold page took 25 s made the driver tap again.
        env.moduleWait = 30_000L
        val m = manager()
        m.connect("EE:FF", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(1, 6, ProgressStage.WAITING_FOR_PHONE)); idle()
        advance(SessionManager.NOT_ANSWERING_MILLIS + 5_000)
        assertEquals(ProgressStage.WAITING_FOR_PHONE, (active(m).phase as SessionState.Phase.Progress).stage)
        advance(20_000)
        assertEquals(ProgressStage.PHONE_NOT_ANSWERING, (active(m).phase as SessionState.Phase.Progress).stage)
    }

    @Test fun aModuleHandshakeIsNotRestartedAtTheFastPhonesFloor() {
        // 2026-11-04 #s7: the 6 s floor restarted Android Auto while the engine was still repeating its opener over the module.
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "AA:BB", "Pixel")
        repeat(3) { profiles.recordStage(request, WirelessPath.WIFI_DIRECT, ProgressStage.HANDSHAKE, 900) }
        env.moduleWait = 20_000L
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Progress(2, 4, ProgressStage.HANDSHAKE)); idle()
        advance(10_001)
        assertEquals("the driver is still told", Notice.Kind.SLOW, active(m).notice?.kind)
        advance(SessionManager.MODULE_HANDSHAKE_MILLIS - 10_001 - 1)
        assertEquals(1, starts.size)
        advance(2)
        assertEquals(2, starts.size)
    }

    @Test fun aDialLoopCannotHideThatThePhoneIsNotAnswering() {
        // K4.2 / C8: Progress and Retrying every 7.7 s re-armed the 10 s timer forever.
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        advance(7_700)
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.BLUETOOTH, "the iPhone did not answer over Bluetooth")); idle()
        advance(2_500)
        assertEquals("still a retry, now with the silent phone named", LinkStage.WAITING, link(m).stage)
        assertEquals(DETAIL_PHONE_NOT_ANSWERING, link(m).detail)
        carPlay.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        assertEquals(ProgressStage.PHONE_NOT_ANSWERING, (active(m).phase as SessionState.Phase.Progress).stage)
    }

    @Test fun aWifiDirectGroupThatCannotBeMadeMovesToTheNextPathInTheSameSession() {
        // CS75 2026-12-15: DiPlay retried the group without end while the watchdog nudged and gave up
        // as "did not answer"; the car hotspot (or Same Wi-Fi) is tried at once instead.
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.WIFI_SETUP_FAILED)); idle()
        assertEquals("CARPLAY start WIRELESS CAR_HOTSPOT", starts.last())
        assertTrue("still one session for the driver", m.state.value is SessionState.Active)
        assertTrue(notes.any { it.contains("on WIFI_DIRECT could not set up its Wi-Fi") })
    }

    @Test fun aWifiDirectGroupFailureWithNoOtherPathIsLeftToTheEnginesRetry() {
        paths = listOf(WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.WIFI_SETUP_FAILED)); idle()
        assertEquals(1, starts.size)
        assertTrue(active(m).phase is SessionState.Phase.Retrying)
        // Other paths' Wi-Fi retries are not moved either.
        paths = listOf(WirelessPath.CAR_HOTSPOT, WirelessPath.WIFI_DIRECT)
        m.stop(); idle()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.WIFI_SETUP_FAILED)); idle()
        assertEquals("CARPLAY start WIRELESS CAR_HOTSPOT", starts.last())
        assertEquals(2, starts.size)
    }

    @Test fun aSameWifiFailureOnAnIphoneHotspotIsNotHeldAgainstSameWifi() {
        // Owner's car: Same Wi-Fi failed 5 of 5 on the iPhone's own hotspot and works on other networks.
        paths = listOf(WirelessPath.SAME_WIFI, WirelessPath.WIFI_DIRECT)
        val request = SessionRequest(Engine.CARPLAY, Transport.WIRELESS, "AA:BB", "iPhone")
        env.iphoneHotspot = true
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Failed(FailureReason.PHONE_NEVER_REACHED_CAR, "no TCP")); idle()
        assertEquals("CARPLAY start WIRELESS WIFI_DIRECT", starts.last())
        assertTrue(profiles.healthOf(request)?.paths.orEmpty().none { it.path == WirelessPath.SAME_WIFI.name })
        assertTrue(notes.any { it.contains("not counted against Same Wi-Fi") })
        // On another network the same failure counts as before.
        m.stop(); idle()
        env.iphoneHotspot = false
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Failed(FailureReason.PHONE_NEVER_REACHED_CAR, "no TCP")); idle()
        assertEquals(1, profiles.healthOf(request)?.paths.orEmpty().single { it.path == WirelessPath.SAME_WIFI.name }.attempts)
    }

    @Test fun aRetryKeepsItsRealStepAndReason() {
        // K4.1: Retrying was always drawn as step 2, "Phone answered".
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.BLUETOOTH, "the iPhone did not answer over Bluetooth")); idle()
        assertEquals(1, link(m).step)
        assertEquals("Retrying: the iPhone did not answer over Bluetooth", link(m).detail)
        carPlay.emit(AdapterEvent.Progress(3, 4, ProgressStage.JOINING_WIFI)); idle()
        carPlay.emit(AdapterEvent.Retrying(2, FailureReason.PHONE_NEVER_REACHED_CAR)); idle()
        val retry = active(m).phase as SessionState.Phase.Retrying
        assertEquals(ProgressStage.JOINING_WIFI, retry.stage)
        assertEquals(3, link(m).step)
        assertEquals("Retrying: the iPhone did not connect over the car's Wi-Fi", link(m).detail)
    }

    @Test fun aPictureThatNeverComesIsRetriedThenTheNextPathThenAFailure() {
        // K1 remaining risk: nothing timed out on "Picture".
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(AdaptiveDeadlines.HINT_MILLIS + 1)
        assertEquals("the driver is told before anything is torn down", Notice.Kind.SLOW, active(m).notice?.kind)
        assertEquals(1, starts.size)
        assertEquals("a slow picture is not yet a failed one", 0, env.noPictures)
        advance(10_000)
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT", "CARPLAY start WIRELESS WIFI_DIRECT"), starts)
        assertEquals("told before the retry writes its settings (HEVC fallback)", 1, env.noPictures)
        assertEquals(RecoveryAction.RETRY_STEP, active(m).notice?.action)
        assertTrue(active(m).phase.let { it is SessionState.Phase.Retrying || it is SessionState.Phase.Starting })
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(20_001)
        assertEquals("CARPLAY start WIRELESS CAR_HOTSPOT", starts.last())
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(20_001)
        assertEquals(4, starts.size)
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(20_001)
        val failed = m.state.value as SessionState.Failed
        assertEquals(FailureReason.LINK_TOO_WEAK, failed.reason)
        assertEquals(4, starts.size)
        // Every stall is in the phone's record.
        val health = m.health.value.single()
        assertEquals(4, health.attempts)
        assertEquals(0, health.successes)
        assertEquals(AttemptOutcome.STALL_PICTURE, health.lastProblems.first().kind)
    }

    @Test fun onlyACarPlayPictureStallCountsAsNoPicture() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(3, 4, ProgressStage.JOINING_WIFI)); idle()
        advance(30_001)
        assertEquals("a Wi-Fi stall says nothing about the codec", 0, env.noPictures)
        m.stop(); idle()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(30_001)
        assertEquals("Android Auto has its own codec rule", 0, env.noPictures)
    }

    @Test fun aUsbAndroidAutoHandshakeStallIsReswitchedThenNeedsAReplug() {
        val m = manager()
        m.onUsbPhone(PhoneKind.ANDROID, "S25", null); idle()
        androidAuto.emit(AdapterEvent.Progress(2, 3, ProgressStage.HANDSHAKE)); idle()
        advance(10_001)
        assertEquals("told first", Notice.Kind.SLOW, active(m).notice?.kind)
        advance(2_000)
        assertEquals("the phone may be showing its prompt", listOf(RecoveryAction.NUDGE), androidAuto.recovered)
        advance(12_000)
        assertEquals(listOf(RecoveryAction.NUDGE, RecoveryAction.RESWITCH_USB), androidAuto.recovered)
        assertTrue(m.state.value is SessionState.Active)
        advance(12_000)
        val failed = m.state.value as SessionState.Failed
        assertEquals(FailureReason.USB, failed.reason)
        assertTrue(failed.detail!!.startsWith("unplug the phone and plug it in again"))
    }

    @Test fun aSilentWirelessPhoneIsWokenTwiceThenReportedWithAReason() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Progress(1, 4, ProgressStage.WAITING_FOR_PHONE)); idle()
        advance(10_001)
        assertEquals(listOf(RecoveryAction.NUDGE), androidAuto.recovered)
        assertEquals(DETAIL_PHONE_NOT_ANSWERING, link(m).detail)
        advance(10_000)
        assertEquals(listOf(RecoveryAction.NUDGE, RecoveryAction.NUDGE), androidAuto.recovered)
        advance(10_000)
        val failed = m.state.value as SessionState.Failed
        assertEquals(FailureReason.PHONE_DID_NOT_ANSWER, failed.reason)
        assertTrue(failed.detail!!.contains("did not answer in 30 s"))
    }

    @Test fun deadlinesFollowThisPhonesOwnTimings() {
        // A phone whose picture always starts in 8 s gets 20 s (2.5 x 8), not the 15 s floor.
        val request = SessionRequest(Engine.CARPLAY, Transport.WIRELESS, "AA:BB", "iPhone")
        repeat(3) { profiles.recordStage(request, WirelessPath.WIFI_DIRECT, ProgressStage.STARTING_PROJECTION, 8_000) }
        assertEquals(20_000, profiles.deadline(request, WirelessPath.WIFI_DIRECT, ProgressStage.STARTING_PROJECTION))
        val fast = SessionRequest(Engine.CARPLAY, Transport.WIRELESS, "CC:DD", "iPhone 2")
        repeat(3) { profiles.recordStage(fast, WirelessPath.WIFI_DIRECT, ProgressStage.STARTING_PROJECTION, 1_000) }
        val m = manager()
        m.connect("CC:DD", PhoneKind.IPHONE, "iPhone 2"); idle()
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(15_001)
        assertEquals("the fast phone is retried at the 15 s floor", 2, starts.size)
    }

    @Test fun aConnectionTeachesTheProfileItsPhaseTimesAndHealth() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        advance(1_000)
        androidAuto.emit(AdapterEvent.Progress(2, 4, ProgressStage.HANDSHAKE)); idle()
        advance(2_000)
        androidAuto.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        advance(1_500)
        androidAuto.emit(AdapterEvent.Connected); idle()
        val health = m.health.value.single()
        assertEquals(1, health.successes)
        assertEquals(1f, health.successRate)
        assertEquals("WIFI_DIRECT", health.bestPath)
        val took = health.medianTimeToPictureMillis!!
        assertTrue("about 4.5 s, was $took", took in 4_400..4_700)
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "AA:BB", "Pixel")
        assertEquals(null, profiles.usualMillis(request, WirelessPath.WIFI_DIRECT, ProgressStage.HANDSHAKE))
    }

    @Test fun aSameEnginePlugDuringAWirelessAttemptSwitchesToUsbWithoutAsking() {
        // K14: plugging in is deliberate; asking cost 2.5-3 s and a tap.
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        assertEquals(null, m.pendingSwitch.value)
        assertEquals(listOf("CARPLAY start WIRELESS WIFI_DIRECT", "CARPLAY start USB null"), starts)
        // Once projecting wirelessly, the driver is still asked.
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        assertEquals(Transport.USB, m.pendingSwitch.value?.transport)
        // The other engine's phone is always a question.
        m.declineSwitch()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        m.onUsbPhone(PhoneKind.ANDROID, "S25", null); idle()
        assertEquals(Engine.ANDROID_AUTO, m.pendingSwitch.value?.engine)
    }

    @Test fun pathsThatKeepFailingForThisPhoneAreTriedLater() {
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "AA:BB", "Pixel")
        repeat(2) { profiles.recordFailure(request, WirelessPath.WIFI_DIRECT, FailureReason.PHONE_REFUSED_WIFI.name, ProgressStage.JOINING_WIFI, null) }
        // A Bluetooth failure is not the path's fault and changes nothing.
        val other = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "CC:DD", "Pixel 2")
        repeat(3) { profiles.recordFailure(other, WirelessPath.WIFI_DIRECT, FailureReason.BLUETOOTH.name, ProgressStage.WAITING_FOR_PHONE, null) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals("ANDROID_AUTO start WIRELESS CAR_HOTSPOT", starts.last())
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel 2"); idle()
        assertEquals("ANDROID_AUTO start WIRELESS WIFI_DIRECT", starts.last())
    }

    @Test fun aBlockedIphoneIsNotPaged() {
        // Issue #20: paging a blocked iPhone woke its Bluetooth, which restarted the blocked session.
        env.warmUpAvailable = true
        problems = { _, _ -> listOf(Problem.BLUETOOTH_OFF) }
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(0, env.warmUps)
        problems = { _, _ -> emptyList() }
        m.retry(); idle()
        assertEquals(1, env.warmUps)
    }

    @Test fun theIphoneIsPagedWithoutHoldingTheEngine() {
        // Plan item 7: the page overlaps the stop and the launch; only DiPlay's dial waits for it
        // (holding the engine cost up to 5.3 s past the stop, tablet 2026-11-04).
        env.warmUpAvailable = true
        androidAuto.stopsAtOnce = false
        val m = manager()
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(1, env.warmUps)
        assertEquals("waits for the stop", 1, starts.size)
        androidAuto.completeStop(); idle()
        assertEquals("CARPLAY start WIRELESS WIFI_DIRECT", starts.last())
        // From idle the page still overlaps the projection's launch.
        m.stop(); idle()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertEquals(2, env.warmUps)
        assertEquals("CARPLAY start WIRELESS WIFI_DIRECT", starts.last())
        // Android Auto is never paged here.
        m.connect("CC:DD", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(2, env.warmUps)
    }

    @Test fun eventsFromAnAttemptTheWatchdogReplacedAreIgnored() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        val old = carPlay.listener!!
        advance(20_001)
        assertEquals(2, starts.size)
        old(AdapterEvent.Connected); idle()
        assertTrue(active(m).phase != SessionState.Phase.Connected)
    }

    @Test fun aUsbSessionThatHadAPictureEndsQuicklyWhenUnpluggedWhileRetrying() {
        // K15: a retrying session that once projected used the 3.5 s grace.
        val m = manager()
        m.onUsbPhone(PhoneKind.IPHONE, "iPhone", null); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        carPlay.emit(AdapterEvent.Retrying(1, FailureReason.USB)); idle()
        m.onUsbDetached()
        advance(SessionManager.USB_GONE_CONNECTED_GRACE_MILLIS + 1)
        assertEquals(SessionState.Idle, m.state.value)
    }

    @Test fun aStuckLinkIsRestartedAtOnceTwiceThenThePlaybookDecides() { // tablet 2026-10-20 #s5
        paths = listOf(WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        repeat(2) {
            carPlay.emit(AdapterEvent.Progress(3, 4, ProgressStage.JOINING_WIFI))
            carPlay.emit(AdapterEvent.Stalled(FailureReason.PHONE_NEVER_REACHED_CAR, "stuck")); idle()
        }
        assertEquals(3, starts.size)
        val retrying = (m.state.value as SessionState.Active).phase as SessionState.Phase.Retrying
        assertEquals(ProgressStage.JOINING_WIFI, retrying.stage)
        carPlay.emit(AdapterEvent.Progress(3, 4, ProgressStage.JOINING_WIFI))
        carPlay.emit(AdapterEvent.Stalled(FailureReason.PHONE_NEVER_REACHED_CAR, "stuck")); idle()
        assertEquals(4, starts.size) // the playbook's fresh Wi-Fi Direct
        carPlay.emit(AdapterEvent.Progress(3, 4, ProgressStage.JOINING_WIFI))
        carPlay.emit(AdapterEvent.Stalled(FailureReason.PHONE_NEVER_REACHED_CAR, "stuck")); idle()
        assertEquals(FailureReason.PHONE_NEVER_REACHED_CAR, (m.state.value as SessionState.Failed).reason)
    }

    @Test fun aTurnedScreenRestartsTheSameSessionWithoutAFailure() { // #31
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        androidAuto.emit(AdapterEvent.Restart("the screen turned portrait")); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS WIFI_DIRECT", "ANDROID_AUTO start WIRELESS WIFI_DIRECT"), starts)
        assertEquals(SessionState.Phase.Starting, (m.state.value as SessionState.Active).phase)
        assertEquals(false, env.autoConnectPaused)
        assertTrue("the working Wi-Fi Direct group is kept for the restart", "ANDROID_AUTO stop keep" in log)
    }

    @Test fun onlyABluetoothStageRetryKeepsTheGroupAWifiStageOneGetsAFreshGroup() {
        fun firstStopAfterStall(stage: ProgressStage): String {
            log.clear()
            val m = manager()
            m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
            androidAuto.emit(AdapterEvent.Progress(2, 4, stage)); idle()
            repeat(120) { if (log.none { it.startsWith("ANDROID_AUTO stop") }) advance(1_000) }
            m.stop(); idle()
            return log.first { it.startsWith("ANDROID_AUTO stop") }
        }
        assertEquals("a Bluetooth handshake retry keeps the group", "ANDROID_AUTO stop keep", firstStopAfterStall(ProgressStage.HANDSHAKE))
        assertEquals("a Wi-Fi stage retry gets a fresh group", "ANDROID_AUTO stop", firstStopAfterStall(ProgressStage.JOINING_WIFI))
    }

    @Test fun aWirelessPhoneThatLeftReturnsHome() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        carPlay.emit(AdapterEvent.Ended(byUser = false)); idle()
        assertEquals(SessionState.Idle, m.state.value)
        assertTrue("home" in log)
        assertEquals(false, env.autoConnectPaused) // it may come back by itself
    }

    @Test fun aLostPictureGetsFreshDeadlines() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Progress(4, 4, ProgressStage.STARTING_PROJECTION)); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        advance(120_000)
        androidAuto.emit(AdapterEvent.Retrying(1, FailureReason.LINK_TOO_WEAK)); idle()
        advance(1_000)
        assertTrue("no instant restart from stale timers", m.state.value is SessionState.Active)
        assertEquals(1, starts.size)
    }

    // --- Android Auto on this screen (Self Mode) -------------------------------------------------

    @Test fun selfModeSkipsPreflightAndWirelessPaths() {
        problems = { _, _ -> listOf(Problem.BLUETOOTH_OFF) }
        env.wirelessUnavailable = true
        val m = manager()
        m.startSelf(); idle()
        assertEquals(listOf("ANDROID_AUTO start WIRELESS null"), starts)
        assertTrue(androidAuto.plan!!.selfMode)
        assertEquals(null, (m.state.value as SessionState.Active).path)
        assertEquals("no cable or wireless badge", null, m.state.value.toLinkState().transport)
        // A USB device leaving is not this session's phone.
        m.onUsbDetached(); advance(SessionManager.USB_GONE_GRACE_MILLIS + 1)
        assertTrue(m.state.value is SessionState.Active)
    }

    @Test fun selfModeNeverTearsDownOnAPhaseDeadline() {
        val m = manager()
        m.startSelf(); idle()
        advance(60_000)
        assertEquals("no nudge, retry or next path", emptyList<RecoveryAction>(), androidAuto.recovered)
        assertEquals(1, starts.size)
        assertTrue(m.state.value is SessionState.Active)
        // The whole-attempt backstop still ends it, so it never waits forever.
        advance(AdaptiveDeadlines.bounds(null, Transport.WIRELESS).default)
        assertTrue(m.state.value is SessionState.Failed)
    }

    @Test fun selfModeHeadUnitServerOffFailsWithItsOwnProblem() {
        val m = manager()
        m.startSelf(); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.HEAD_UNIT_SERVER_OFF, "closed")); idle()
        val failed = m.state.value as SessionState.Failed
        assertEquals(LinkProblem.HEAD_UNIT_SERVER_OFF, failed.toLinkState().problem)
        // Try again starts Self Mode again, not a phone session.
        m.retry(); idle()
        assertEquals(2, starts.size)
        assertTrue(androidAuto.plan!!.selfMode)
    }

    @Test fun theHeadUnitServerPathIsNeverTornDownForASlowPhase() {
        paths = listOf(WirelessPath.HEADUNIT_SERVER)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Stalled(FailureReason.ENGINE, "slow")); idle()
        advance(60_000)
        assertEquals("no nudge, retry or next path", emptyList<RecoveryAction>(), androidAuto.recovered)
        assertEquals("no restart: it would leave the phone's server deaf", 1, starts.size)
        assertTrue(m.state.value is SessionState.Active)
    }

    @Test fun aStuckHeadUnitServerFailsWithItsOwnProblem() {
        val m = manager()
        m.startSelf(); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.HEAD_UNIT_SERVER_STUCK, "silent")); idle()
        assertEquals(LinkProblem.HEAD_UNIT_SERVER_STUCK, (m.state.value as SessionState.Failed).toLinkState().problem)
    }

    @Test fun wirelessFailureAfterServerDetectionOffersRestartInsteadOfChangingPaths() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        val path = androidAuto.plan!!.path
        repeat(1 + SessionManager.MAX_SERVER_STUCK_RETRIES) {
            androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
            androidAuto.emit(AdapterEvent.Failed(FailureReason.LINK_TOO_WEAK, "silent")); idle()
            assertEquals("the same path every time", path, androidAuto.plan!!.path)
        }
        assertEquals(LinkProblem.HEAD_UNIT_SERVER_STUCK, (m.state.value as SessionState.Failed).toLinkState().problem)
        assertEquals("fresh starts on the same path, never the next one", 1 + SessionManager.MAX_SERVER_STUCK_RETRIES, starts.size)
    }

    @Test fun aSilentPhoneServerIsStartedAgainBeforeTheFailureShows() {
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.HEAD_UNIT_SERVER_STUCK, "silent")); idle()
        assertTrue("started again, not failed", m.state.value is SessionState.Active)
        assertEquals(2, starts.size)
        // The fresh start reaches the picture: an ordinary connected session.
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertTrue((m.state.value as SessionState.Active).phase == SessionState.Phase.Connected)
    }

    @Test fun ordinaryWirelessFailureDoesNotBlameAnUndetectedServer() {
        paths = listOf(WirelessPath.HEADUNIT_SERVER)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Failed(FailureReason.PHONE_DID_NOT_ANSWER, "no server answered")); idle()
        assertEquals(LinkProblem.PHONE_DID_NOT_ANSWER, (m.state.value as SessionState.Failed).toLinkState().problem)
    }

    @Test fun directSelectionViaPhoneServerDoesNotRememberDirect() {
        paths = listOf(WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertTrue("Direct not credited", remembered.none { it.second == WirelessPath.WIFI_DIRECT })
        assertEquals("the server is what works for this phone", listOf("AA:BB" to WirelessPath.HEADUNIT_SERVER), remembered)
        assertEquals("AA:BB" to PhoneKind.ANDROID, rememberedKinds.last())
        assertTrue(notes.any { "P2P not verified" in it })
    }

    @Test fun cs75ServerOrderSurvivesProfileRankingAndFallsBackToHotspotAfterFifteenSeconds() {
        val order = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.CAR_HOTSPOT, WirelessPath.WIFI_DIRECT)
        val reason = "path choice order=$order reason=cs75-aa-native-bt-refused lastWorking=none canProbe=false"
        env.fixedWirelessChoice = WirelessPathChoice(order, reason)
        env.hotspotAvailable = true
        var hotspotOn = false
        problems = { _, path ->
            if (path == WirelessPath.CAR_HOTSPOT && !hotspotOn) listOf(Problem.CAR_HOTSPOT_OFF) else emptyList()
        }
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "AA:BB", "Pixel")
        repeat(2) { profiles.recordSuccess(request, WirelessPath.WIFI_DIRECT, 3_000) }
        assertEquals(WirelessPath.WIFI_DIRECT, profiles.rankPaths(request, order).first())
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(WirelessPath.HEADUNIT_SERVER, androidAuto.plan!!.path)
        assertEquals(1, notes.count { it.startsWith(reason) })
        advance(14_999)
        assertEquals(1, starts.size)
        assertEquals(0, env.hotspotTries)
        advance(2)
        assertEquals(1, env.hotspotTries)
        hotspotOn = true
        env.hotspotDone!!(true); idle()
        assertEquals(WirelessPath.CAR_HOTSPOT, androidAuto.plan!!.path)
        assertEquals(2, notes.count { it.startsWith(reason) })
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
    }

    private fun startWithEarlyHotspot(
        joined: Boolean = false,
        missingDetails: Boolean = false,
        liveLink: Boolean = false,
    ): Pair<SessionManager, BooleanArray> {
        paths = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.CAR_HOTSPOT, WirelessPath.WIFI_DIRECT)
        val on = booleanArrayOf(false)
        problems = { _, path ->
            if (path != WirelessPath.CAR_HOTSPOT || on[0]) emptyList()
            else if (missingDetails) listOf(Problem.CAR_HOTSPOT_OFF, Problem.CAR_HOTSPOT_DETAILS)
            else listOf(Problem.CAR_HOTSPOT_OFF)
        }
        env.hotspotAvailable = true
        env.wifiJoined = joined
        env.savedHotspotDetails = !missingDetails
        env.liveHotspotLink = liveLink
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(WirelessPath.HEADUNIT_SERVER, (m.state.value as SessionState.Active).path)
        return m to on
    }

    @Test fun earlyHotspotStartsOnceWhileTheServerStillRuns() {
        val (m, on) = startWithEarlyHotspot()
        assertEquals(1, env.hotspotTries)
        assertEquals(WirelessPath.HEADUNIT_SERVER, androidAuto.plan!!.path)
        on[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(WirelessPath.HEADUNIT_SERVER, (m.state.value as SessionState.Active).path)
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(WirelessPath.CAR_HOTSPOT, (m.state.value as SessionState.Active).path)
        assertEquals(1, env.hotspotTries)
    }

    @Test fun joinedWifiKeepsTheExistingHotspotFallback() {
        startWithEarlyHotspot(joined = true)
        assertEquals(0, env.hotspotTries)
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(1, env.hotspotTries)
        assertFalse(notes.any { "switching the car hotspot on early" in it })
    }

    @Test fun missingHotspotSettingsNeverStartItEarly() {
        startWithEarlyHotspot(missingDetails = true)
        assertEquals(0, env.hotspotTries)
    }

    @Test fun aLiveHotspotLinkDoesNotTriggerEarlyStartup() {
        startWithEarlyHotspot(liveLink = true)
        assertEquals(0, env.hotspotTries)
    }

    @Test fun fallbackWaitsForAnEarlyHotspotStartThatIsStillPending() {
        val (m, on) = startWithEarlyHotspot()
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertTrue(m.state.value is SessionState.Blocked)
        assertTrue(notes.any { "waiting for the early car hotspot start" in it })
        assertEquals(1, env.hotspotTries)
        on[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(WirelessPath.CAR_HOTSPOT, androidAuto.plan!!.path)
        assertEquals(1, env.hotspotTries)
    }

    @Test fun aFailedEarlyHotspotStartIsNotRepeated() {
        val (m, _) = startWithEarlyHotspot()
        env.hotspotDone!!(false); idle()
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(listOf(Problem.CAR_HOTSPOT_OFF), (m.state.value as SessionState.Blocked).problems)
        assertEquals(1, env.hotspotTries)
    }

    @Test fun anEarlyHotspotResultAfterStopCannotResumeTheSession() {
        val (m, on) = startWithEarlyHotspot()
        m.stop(); idle()
        on[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(SessionState.Idle, m.state.value)
        assertFalse(notes.any { "car hotspot is on (early)" in it })
    }

    private fun startHotspotWithClients(count: Int?, enabled: Boolean = true, liveLink: Boolean = false): SessionManager {
        paths = listOf(WirelessPath.CAR_HOTSPOT)
        env.checkHotspotClients = enabled
        env.liveHotspotLink = liveLink
        env.clientReading = count?.let { SessionManager.CarHotspotClientReading(it, 0L.takeIf { _ -> it == 0 }) }
        return manager().also { it.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle() }
    }

    @Test fun emptyHotspotRestartsOnlyOnceAndGetsAFreshAttempt() {
        val m = startHotspotWithClients(0)
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS - 1)
        assertEquals(0, env.hotspotRestarts)
        advance(2)
        assertEquals(1, env.hotspotRestarts)
        assertTrue(m.state.value is SessionState.Active)
        androidAuto.emit(AdapterEvent.Failed(FailureReason.PHONE_DID_NOT_ANSWER)); idle()
        env.hotspotRestartDone!!(true); idle()
        assertEquals(2, starts.size)
        advance(29_999)
        assertTrue(m.state.value is SessionState.Active)
        advance(2)
        assertEquals(1, env.hotspotRestarts)
        assertTrue(m.state.value is SessionState.Failed)
    }

    @Test fun anAssociatedClientPreventsHotspotRestart() {
        startHotspotWithClients(1)
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS + 1)
        assertEquals(0, env.hotspotRestarts)
        assertTrue(notes.any { "car hotspot associated clients=1" in it })
    }

    @Test fun anUnreadableClientCountDoesNotAuthorizeRestart() {
        startHotspotWithClients(null)
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS + 1)
        assertEquals(0, env.hotspotRestarts)
        assertTrue(notes.any { "car hotspot associated clients=unknown" in it })
    }

    @Test fun anExistingLiveHotspotLinkIsNotRestarted() {
        startHotspotWithClients(0, liveLink = true)
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS + 1)
        assertEquals(0, env.hotspotRestarts)
    }

    @Test fun disablingAutomaticHotspotPreventsRestart() {
        startHotspotWithClients(0, enabled = false)
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS + 1)
        assertEquals(0, env.hotspotRestarts)
    }

    @Test fun detectingThePhoneServerDisarmsHotspotRecovery() {
        startHotspotWithClients(0)
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        advance(SessionManager.HOTSPOT_EMPTY_MILLIS + 1)
        assertEquals(0, env.hotspotRestarts)
    }

    @Test fun aRememberedServerThatDoesNotAnswerGivesWayToTheUsualPaths() {
        paths = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(WirelessPath.HEADUNIT_SERVER, androidAuto.plan!!.path)
        advance(SessionManager.SERVER_FIRST_MILLIS - 1_000)
        assertEquals("still waiting for the server", 1, starts.size)
        advance(1_001)
        assertEquals(WirelessPath.WIFI_DIRECT, androidAuto.plan!!.path)
        assertEquals(listOf("AA:BB"), env.serverMisses)
        assertTrue(m.state.value is SessionState.Active)
        assertTrue(notes.any { "head unit server did not answer" in it })
    }

    @Test fun aRememberedServerThatAnswersIsNotInterrupted() {
        paths = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(1, starts.size)
        assertEquals(WirelessPath.HEADUNIT_SERVER, androidAuto.plan!!.path)
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertTrue(env.serverMisses.isEmpty())
        assertEquals(listOf("AA:BB" to WirelessPath.HEADUNIT_SERVER), remembered)
    }

    @Test fun theServerIsLearnedWhateverPathWasChosen() {
        paths = listOf(WirelessPath.SAME_WIFI)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.ViaHeadUnitServer); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertEquals(listOf("AA:BB" to WirelessPath.HEADUNIT_SERVER), remembered)
    }

    @Test fun carPlayStillRemembersItsOwnPath() {
        paths = listOf(WirelessPath.SAME_WIFI)
        val m = manager()
        m.connect("11:22", PhoneKind.IPHONE, "iPhone"); idle()
        carPlay.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertEquals(listOf("11:22" to WirelessPath.SAME_WIFI), remembered)
    }

    @Test fun theServerAloneHasNoFallbackTimer() {
        paths = listOf(WirelessPath.HEADUNIT_SERVER)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(1, starts.size)
        assertTrue(env.serverMisses.isEmpty())
        assertTrue(m.state.value is SessionState.Active)
    }

    @Test fun directSelectionWithoutPhoneServerRemembersDirect() {
        paths = listOf(WirelessPath.WIFI_DIRECT)
        val m = manager()
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertTrue(("AA:BB" to WirelessPath.WIFI_DIRECT) in remembered)
    }

    @Test fun theLogNamesSelfMode() {
        assertEquals("SELF_MODE", where(null, selfMode = true))
        assertEquals("USB", where(null, selfMode = false))
        assertEquals("HEADUNIT_SERVER", where(WirelessPath.HEADUNIT_SERVER, selfMode = false))
    }

    /** CS75 2026-12-18 #s8: the head unit server did not answer, the car hotspot was off and got switched on. */
    private fun startUntilHotspotWait(owners: SessionOwners, hotspotOn: BooleanArray): SessionManager {
        val order = listOf(WirelessPath.HEADUNIT_SERVER, WirelessPath.CAR_HOTSPOT, WirelessPath.WIFI_DIRECT)
        env.fixedWirelessChoice = WirelessPathChoice(order, "order=$order reason=cs75-aa-native-bt-refused")
        env.hotspotAvailable = true
        problems = { _, path ->
            if (path == WirelessPath.CAR_HOTSPOT && !hotspotOn[0]) listOf(Problem.CAR_HOTSPOT_OFF) else emptyList()
        }
        val m = manager(owners)
        m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(WirelessPath.HEADUNIT_SERVER, androidAuto.plan!!.path)
        // The engine stops slowly, so it is still stopping when the hotspot wait begins.
        androidAuto.stopsAtOnce = false
        advance(SessionManager.SERVER_FIRST_MILLIS + 1)
        assertEquals(1, env.hotspotTries)
        assertTrue(m.state.value is SessionState.Blocked)
        // The engine finishes stopping while the session waits for the hotspot.
        androidAuto.completeStop(); idle()
        return m
    }

    @Test fun aSessionThatWaitsForTheCarHotspotKeepsOwningItselfAndConnectsAsOwner() {
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val hotspotOn = booleanArrayOf(false)
        val m = startUntilHotspotWait(owners, hotspotOn)
        assertTrue("still the owner while waiting for the hotspot", m.ownsSession())
        assertEquals(OwnerPhase.CONNECTING, owners.read().phase)
        val token = m.ownerToken
        hotspotOn[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(WirelessPath.CAR_HOTSPOT, androidAuto.plan!!.path)
        androidAuto.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertTrue(m.ownsSession())
        assertEquals(token, m.ownerToken)
        assertEquals(OwnerPhase.CONNECTED, owners.read().phase)
    }

    @Test fun aSessionWhoseCarHotspotStaysOffGoesIdleAsBefore() {
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val m = startUntilHotspotWait(owners, booleanArrayOf(false))
        env.hotspotDone!!(false); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        assertEquals(OwnerPhase.IDLE, owners.read().phase)
        assertFalse(m.ownsSession())
    }

    @Test fun aDriverStopWhileWaitingForTheCarHotspotGoesIdleAndDoesNotResume() {
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val hotspotOn = booleanArrayOf(false)
        val m = startUntilHotspotWait(owners, hotspotOn)
        m.stop(); idle()
        androidAuto.completeStop(); idle()
        assertEquals(SessionState.Idle, m.state.value)
        assertEquals(OwnerPhase.IDLE, owners.read().phase)
        assertFalse(m.ownsSession())
        val startsBefore = starts.size
        hotspotOn[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(SessionState.Idle, m.state.value)
        assertEquals(startsBefore, starts.size)
        assertEquals(OwnerPhase.IDLE, owners.read().phase)
    }

    /** Task 13b: CarPlay starts with the car hotspot as its first path, the hotspot is off, and no engine is stopping. */
    private fun startCarPlayOnHotspotOff(owners: SessionOwners, hotspotOn: BooleanArray): SessionManager {
        val order = listOf(WirelessPath.CAR_HOTSPOT, WirelessPath.WIFI_DIRECT)
        env.fixedWirelessChoice = WirelessPathChoice(order, "order=$order reason=test")
        problems = { _, path ->
            if (path == WirelessPath.CAR_HOTSPOT && !hotspotOn[0]) listOf(Problem.CAR_HOTSPOT_OFF) else emptyList()
        }
        carPlay.stopsAtOnce = true
        val m = manager(owners)
        m.connect("AA:BB", PhoneKind.IPHONE, "iPhone"); idle()
        assertTrue(m.state.value is SessionState.Blocked)
        assertTrue(starts.isEmpty())
        return m
    }

    @Test fun aCarPlayStartBlockedOnTheCarHotspotWithNothingStoppingKeepsOwningItself() {
        env.hotspotAvailable = true
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val hotspotOn = booleanArrayOf(false)
        val m = startCarPlayOnHotspotOff(owners, hotspotOn)
        assertEquals(1, env.hotspotTries)
        assertTrue("still the owner while waiting for the hotspot", m.ownsSession())
        assertEquals(OwnerPhase.CONNECTING, owners.read().phase)
        val token = m.ownerToken
        hotspotOn[0] = true
        env.hotspotDone!!(true); idle()
        assertEquals(WirelessPath.CAR_HOTSPOT, carPlay.plan!!.path)
        carPlay.emit(AdapterEvent.Connected); idle()
        assertEquals(SessionState.Phase.Connected, (m.state.value as SessionState.Active).phase)
        assertTrue(m.ownsSession())
        assertEquals(token, m.ownerToken)
        assertEquals(OwnerPhase.CONNECTED, owners.read().phase)
    }

    @Test fun aCarPlayStartBlockedOnTheCarHotspotThatCannotBeSwitchedOnGoesIdleAsBefore() {
        env.hotspotAvailable = false
        val owners = SessionOwners(MemoryOwnerStore(), 100, { 10_000L }, { true }, {})
        val m = startCarPlayOnHotspotOff(owners, booleanArrayOf(false))
        assertEquals(0, env.hotspotTries)
        assertTrue(m.state.value is SessionState.Blocked)
        assertEquals(OwnerPhase.IDLE, owners.read().phase)
        assertFalse(m.ownsSession())
    }
}

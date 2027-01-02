package com.carlink.core.connection

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * One session across CarLink processes: each [Proc] is a main process with its own [SessionManager]
 * and fake engines, all on one shared owner record (a CS75 quick boot left two main processes,
 * 2026-12-16). The real two-process run is the car's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class SessionGuardTest {
    private val store = MemoryOwnerStore()
    private val alive = mutableSetOf(100, 200, 300, 900)
    private val procs = mutableListOf<Proc>()
    private val main = Handler(Looper.getMainLooper())

    private inner class FakeAdapter(override val engine: Engine, val log: MutableList<String>) : EngineAdapter {
        var listener: ((AdapterEvent) -> Unit)? = null
        var lastPlan: SessionPlan? = null
        var session = false
        var stopsAtOnce = true
        var projecting = false
        private val pendingStops = mutableListOf<() -> Unit>()
        override fun start(plan: SessionPlan, listener: (AdapterEvent) -> Unit) {
            check(!session) { "started while a session still runs" }
            log += "$engine start ${plan.path}"
            this.lastPlan = plan
            this.listener = listener
            session = true
        }
        override fun stop(onStopped: () -> Unit) = stop(false, onStopped)
        override fun stop(keepWirelessNetwork: Boolean, onStopped: () -> Unit) {
            log += "$engine stop"
            if (stopsAtOnce) { session = false; onStopped() } else pendingStops += { session = false; onStopped() }
        }
        override fun hasSession() = session
        override fun whenOrphanKnown(decide: (projecting: Boolean) -> Unit) = decide(projecting)
        override fun forget() { log += "$engine forget"; session = false }
        fun completeStop() { pendingStops.toList().forEach { it() }; pendingStops.clear() }
        fun emit(event: AdapterEvent) = listener!!.invoke(event)
    }

    private inner class Proc(val pid: Int, projecting: Boolean = false) {
        val log = mutableListOf<String>()
        val notes = mutableListOf<String>()
        var lost = 0
        var adopted = 0
        var homes = 0
        var paths = listOf(WirelessPath.CAR_HOTSPOT)
        val aa = FakeAdapter(Engine.ANDROID_AUTO, log).apply { if (projecting) { session = true; this.projecting = true } }
        val cp = FakeAdapter(Engine.CARPLAY, log)
        val owners: SessionOwners = SessionOwners(store, pid, { android.os.SystemClock.elapsedRealtime() + 1_000 }, { it in alive },
            changed = { main.post { procs.forEach { it.m.onOwnerRecordChanged() } } })
        val env: SessionManager.Environment = object : SessionManager.Environment {
            override val autoConnectUsb = true
            override val autoConnectBluetooth = true
            override var autoConnectPaused = false
            override fun preflight(request: SessionRequest, path: WirelessPath?) = emptyList<Problem>()
            override fun wirelessPaths(request: SessionRequest) = paths
            override fun rememberWorkingPath(engine: Engine, phoneAddress: String, path: WirelessPath, once: Boolean) {}
            override fun rememberPhone(phoneAddress: String, kind: PhoneKind?, name: String?) {}
            override fun usbPhonePresent(engine: Engine) = false
            override fun returnHome() { homes++ }
            override fun onEngaged(engine: Engine?) { log += "engaged $engine" }
            override fun log(message: String) { notes += message }
            override fun onOwnershipLost() { lost++ }
            override fun onAdopted(engine: Engine) { adopted++ }
        }
        val m: SessionManager = SessionManager(mapOf(Engine.CARPLAY to cp, Engine.ANDROID_AUTO to aa), env, applySettings = {},
            worker = { it.run() }, owners = owners)
        val starts get() = log.count { it.contains(" start ") }
        init { procs += this }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun connected(p: Proc) {
        p.m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        p.aa.emit(AdapterEvent.Connected); idle()
        assertTrue(p.m.state.value.let { it is SessionState.Active && it.phase == SessionState.Phase.Connected })
    }

    @Test fun bootHomeAndBluetoothFromThreeProcessesStartOneSession() {
        val boot = Proc(100)
        val home = Proc(200)
        val bt = Proc(300)
        boot.m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Pixel", "boot")
        home.m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Pixel", "home")
        bt.m.onBluetoothPhone("AA:BB", PhoneKind.ANDROID, "Pixel")
        idle()
        assertEquals(1, procs.sumOf { it.starts })
        assertNotNull("owner token reaches the engine plan", boot.aa.lastPlan?.ownerToken)
        val ignored = procs.flatMap { it.notes }.filter { it.startsWith("start ANDROID_AUTO ignored: session #s1 already") }
        assertEquals(2, ignored.size)
    }

    @Test fun homeDuringAConnectedSessionOnTheHotspotIsIgnoredAndLeavesItInFront() {
        val first = Proc(100)
        connected(first)
        val second = Proc(200)
        second.m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Pixel", "boot"); idle()
        assertEquals(0, second.starts)
        assertTrue(second.notes.any { it == "start ANDROID_AUTO ignored: session #s1 already connected on CAR_HOTSPOT (requested by boot, owner pid=100)" })
        assertFalse(first.log.contains("ANDROID_AUTO stop"))
        assertEquals(1, first.starts)
        assertEquals(0, first.homes)
        assertTrue(first.m.state.value.let { it is SessionState.Active && it.phase == SessionState.Phase.Connected })
    }

    @Test fun anIgnoredRequestLeavesNoTimerNoNumberAndNoState() {
        val first = Proc(100)
        connected(first)
        val second = Proc(200)
        second.m.onBluetoothPhone("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
        assertEquals(SessionState.Idle, second.m.state.value)
        assertEquals(0, second.starts)
        assertFalse(second.notes.any { it.contains("#s") && !it.contains("ignored") })
        assertEquals(1, store.record.seq)
    }

    @Test fun thePauseSetInOneProcessBlocksEveryAutomaticStartAndNotTheDriver() {
        val first = Proc(100)
        first.owners.setPaused(true)
        val second = Proc(200)
        second.m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Pixel", "boot"); idle()
        second.m.onCarStarted()
        second.m.onHomeShown("AA:BB", PhoneKind.ANDROID, "Pixel", "acc"); idle()
        second.m.onBluetoothPhone("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(0, procs.sumOf { it.starts })
        assertEquals(3, second.notes.count { it.startsWith("start ANDROID_AUTO ignored: automatic starts are paused by the driver") })
        second.m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, second.starts)
    }

    @Test fun sessionNumbersAreUniqueAcrossProcessesAfterADisconnect() {
        val first = Proc(100)
        connected(first)
        first.m.disconnect(); idle()
        val second = Proc(200)
        second.m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue(first.notes.any { it.startsWith("start ANDROID_AUTO WIRELESS") && it.endsWith("#s1") })
        assertTrue(second.notes.any { it.startsWith("start ANDROID_AUTO WIRELESS") && it.endsWith("#s2") })
    }

    @Test fun aStartWhileAnotherProcessStopsIsDeferredNotRejected() {
        val first = Proc(100)
        connected(first)
        first.aa.stopsAtOnce = false
        first.m.stop(); idle()
        assertEquals(OwnerPhase.STOPPING, store.record.phase)
        val second = Proc(200)
        second.m.onBluetoothPhone("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertTrue(second.notes.any { it.startsWith("start ANDROID_AUTO deferred until session #s1 has stopped") })
        assertEquals(0, second.starts)
        first.aa.completeStop(); idle()
        assertEquals(1, second.starts)
    }

    @Test fun driverStartInSecondProcessTransfersOwnershipAndForgetsInFirst() {
        val first = Proc(100)
        connected(first)
        val second = Proc(200)
        second.m.connect("AA:BB", PhoneKind.ANDROID, "Pixel"); idle()
        assertEquals(1, first.lost)
        assertTrue(first.log.contains("ANDROID_AUTO forget"))
        assertEquals(SessionState.Idle, first.m.state.value)
        assertEquals(1, second.starts)
    }
}

package com.carlink.app.ui.home

import com.carlink.app.gallery.HomeFakes
import com.carlink.core.autokit.BoxKind
import com.carlink.core.autokit.BoxLinkState
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

// CarLink 10176: car log 2026-12-21 14:23-14:44, a blocked wireless Android Auto session hid the running AutoKit
// session on Home, which then offered only the phone's Connect.
class BoxOverPhoneTest {
    private val running = BoxLinkState(kind = BoxKind.AUTOKIT, connected = true, step = 4, engine = Engine.ANDROID_AUTO, connectedAt = 1L)
    private fun mode(ui: HomeUi) = homeMode(ui.home, ui.permissionsNeeded, ui.cableOnly, ui.bluetoothViaModule)

    @Test fun aBlockedPhoneSessionGivesWayToTheRunningBox() {
        val blocked = HomeFakes.failed(LinkProblem.SAME_WIFI_NOT_JOINED, Engine.ANDROID_AUTO)
        val ui = HomeFakes.ui(link = blocked, phones = listOf(HomeFakes.pixel)).copy(box = running).withBox()
        assertEquals(LinkStage.CONNECTED, ui.home.link.stage)
        assertEquals(Transport.USB, ui.home.link.transport)
        assertEquals(HomeMode.CONNECTED, mode(ui))
        assertEquals(true, boxSession(ui))
    }

    @Test fun anIdlePhoneGivesWayAsBefore() {
        val ui = HomeFakes.ui(phones = listOf(HomeFakes.pixel)).copy(box = running).withBox()
        assertEquals(HomeMode.CONNECTED, mode(ui))
    }

    @Test fun aPhoneSessionThatIsConnectingKeepsHome() {
        val connecting = LinkState(LinkStage.CONNECTING, Engine.ANDROID_AUTO, Transport.WIRELESS, HomeFakes.pixel.name, 2, 4)
        val before = HomeFakes.ui(link = connecting, phones = listOf(HomeFakes.pixel)).copy(box = running)
        assertSame(before, before.withBox())
    }
}

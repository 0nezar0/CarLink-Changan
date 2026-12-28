package com.carlink.app.ui.home

import com.carlink.app.gallery.HomeFakes
import com.carlink.app.ui.NetworkPreview
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.0.0's hint while wireless Android Auto waits for the phone's head unit server (#70). */
class HeadUnitServerHintTest {
    private val waiting = LinkState(LinkStage.WAITING, Engine.ANDROID_AUTO, Transport.WIRELESS, "Pixel 8")

    @Test fun showsWhileTheAttemptDialsTheHeadUnitServer() {
        // Since 2.0.1 the preview path is the network plan (here the car hotspot), never the server.
        val ui = HomeFakes.ui(link = waiting, network = HomeFakes.hotspot).copy(attemptPath = WirelessPath.HEADUNIT_SERVER)
        assertTrue(headUnitServer(ui))
    }

    @Test fun hiddenWhenTheAttemptIsOnAnotherPath() {
        val ui = HomeFakes.ui(link = waiting, network = HomeFakes.hotspot).copy(attemptPath = WirelessPath.WIFI_DIRECT)
        assertFalse(headUnitServer(ui))
        assertFalse(headUnitServer(HomeFakes.ui(link = waiting, network = HomeFakes.hotspot)))
    }

    @Test fun hiddenForCarPlayUsbAndSelfMode() {
        val server = WirelessPath.HEADUNIT_SERVER
        val carPlay = waiting.copy(engine = Engine.CARPLAY)
        assertFalse(headUnitServer(HomeFakes.ui(link = carPlay).copy(attemptPath = server)))
        assertFalse(headUnitServer(HomeFakes.ui(link = waiting.copy(transport = Transport.USB)).copy(attemptPath = server)))
        assertFalse(headUnitServer(HomeFakes.ui(link = waiting.copy(transport = null)).copy(attemptPath = server)))
    }

    @Test fun v200PreviewPathStillCounts() {
        val ui = HomeFakes.ui(link = waiting, network = NetworkPreview(WirelessPath.HEADUNIT_SERVER, ssid = null))
        assertTrue(headUnitServer(ui))
    }
}

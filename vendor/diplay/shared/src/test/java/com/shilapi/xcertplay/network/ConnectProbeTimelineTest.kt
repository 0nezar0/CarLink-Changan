package com.shilapi.xcertplay.network

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectProbeTimelineTest {
    private var now = 1_000L
    private val timeline = ConnectProbeTimeline { now }
    private val endpoint = CarPlayBonjourEndpoint("phone", "fe80::1%wlan0", 7000, null)

    @Test fun noProbeBeforeSetupMeansNotProbedNotAFailure() {
        assertEquals("connect-probe at-setup probes=0 state=not-probed note=not-a-failure", timeline.setup())
        assertNull("only the first SETUP is reported", timeline.setup())
    }

    @Test fun aProbeBeforeSetupIsTimedFromIt() {
        timeline.onEvent(CarPlayBonjourEvent.ProbeProgress(CarPlayBonjourEvent.ProbeProgress.Stage.CONNECTING, 1, false))
        assertEquals(
            "connect-probe result=2xx family=IPv4 setup=pending evidence=supporting-only",
            timeline.onEvent(CarPlayBonjourEvent.Probed(endpoint, 1, "HTTP/1.1 200 OK", null)),
        )
        now += 850
        assertEquals(
            "connect-probe at-setup probes=1 ok=1 state=2xx-seen last=2xx family=IPv4 lastProbe=before-850ms evidence=supporting-only",
            timeline.setup(),
        )
    }

    @Test fun aFailedProbeAfterSetupIsTimedAfterIt() {
        timeline.setup()
        now += 2_000
        assertEquals(
            "connect-probe result=failed family=IPv6 setup=after+2000ms",
            timeline.onEvent(CarPlayBonjourEvent.Probed(endpoint, 3, null, IOException("refused"))),
        )
        timeline.reset()
        assertEquals("connect-probe at-setup probes=0 state=not-probed note=not-a-failure", timeline.setup())
    }

    @Test fun otherBonjourEventsWriteNothing() {
        assertNull(timeline.onEvent(CarPlayBonjourEvent.ProbeProgress(CarPlayBonjourEvent.ProbeProgress.Stage.CONNECTING, 1, true)))
    }
}

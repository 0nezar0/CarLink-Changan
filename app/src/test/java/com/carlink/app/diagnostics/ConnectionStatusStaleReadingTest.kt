package com.carlink.app.diagnostics

import com.carlink.core.connection.SessionRequest
import com.carlink.core.connection.SessionState
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport
import com.carlink.core.diagnostics.AaMediaSnapshotStore
import com.carlink.core.diagnostics.MediaLinkCounters
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** An old Android Auto snapshot of this connection still fills the fixed video fields, marked with its age. */
class ConnectionStatusStaleReadingTest {
    private val counters = MediaLinkCounters(width = 1920, height = 1080, configuredFps = 60, codec = "H264",
        decoderName = "OMX.allwinner.video.decoder.avc", received = 900, dropped = 2, late = 1, bytes = 5_000_000,
        atNanos = 5_000_000_000L)
    private val link = LinkState(stage = LinkStage.CONNECTED, engine = Engine.ANDROID_AUTO, transport = Transport.WIRELESS, phoneName = "Pixel")
    private val session = SessionState.Active(SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, null, "Pixel"),
        WirelessPath.CAR_HOTSPOT, 1, SessionState.Phase.Connected)

    @Test fun staleReadingKeepsTheFixedFieldsAndCarriesItsAge() {
        val collector = ConnectionStatusCollector(aaLastReading = { AaMediaSnapshotStore.LastReading(counters, 20_000L) })
        val status = collector.collect(link, session, connectedSince = 1_000L, now = 400_000L)
        assertEquals(1920, status.video?.width)
        assertEquals("H.264", status.video?.codec)
        assertEquals(2L, status.video?.droppedFrames)
        assertNull(status.video?.incomingFps)
        assertNull(status.video?.bitrateKbps)
        assertEquals(20_000L, status.staleReadingAgeMs)
        assertEquals(WirelessPath.CAR_HOTSPOT, status.wirelessPath)
    }

    @Test fun freshReadingHasNoStaleAge() {
        val collector = ConnectionStatusCollector(aaLastReading = { AaMediaSnapshotStore.LastReading(counters, 500L) })
        val status = collector.collect(link, session, connectedSince = 1_000L, now = 400_000L)
        assertNotNull(status.video)
        assertNull(status.staleReadingAgeMs)
    }

    @Test fun noReadingOfThisConnectionStaysUnavailable() {
        val collector = ConnectionStatusCollector(aaLastReading = { null })
        val status = collector.collect(link, session, connectedSince = 1_000L, now = 400_000L)
        assertNull(status.video)
        assertNull(status.staleReadingAgeMs)
    }
}

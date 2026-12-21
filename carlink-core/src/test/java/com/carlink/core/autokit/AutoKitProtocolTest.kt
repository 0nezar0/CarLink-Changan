package com.carlink.core.autokit

import org.junit.Assert.*
import org.junit.Test

class AutoKitProtocolTest {
    @Test fun exactDongleIdentity() {
        fun match(vid: Int = 0x1314, pid: Int = 0x1520, dc: Int = 0, sc: Int = 0xff,
                  extra: Int = 0, maker: String? = null, name: String? = null) =
            AutoKitIdentity.matches(vid, pid, dc, 255, sc, 0, 1, 1, extra, maker, name)
        assertTrue(match())
        assertTrue(match(pid = 0x1521, dc = 0xef, sc = 0xf0))
        assertFalse(match(pid = 0x1521))
        assertTrue(match(pid = 0x1521, sc = 0xf0, maker = "Magic Communication Tec.", name = "Auto Box"))
        assertFalse(match(pid = 0x1521, maker = "Carlinkit", name = "TBox Plus"))
        assertFalse(match(vid = 0x18d1, pid = 0x2d00))
        assertFalse(match(vid = 0x05ac))
        assertFalse(match(extra = 1))
    }

    @Test fun fragmentedBoxMessage() {
        val bytes = CarPlayBoxMessages.command(23)
        val decoder = CarPlayBoxFrameCodec.Decoder()
        assertTrue(decoder.feed(bytes, 0, 5).isEmpty())
        val message = decoder.feed(bytes, 5, bytes.size - 5).single() as CarPlayBoxFrameCodec.Decoded.Message
        assertEquals(CarPlayBoxMessages.TYPE_COMMAND, message.frame.type)
        assertEquals(23, CarPlayBoxMessages.parseCommand(message.frame.payload))
    }

    @Test fun heartbeatAndOpenAreSeparateFromPhoneTransport() {
        val initial = CarPlayBoxLinkSession.reduce(CarPlayBoxLinkSession.State(), CarPlayBoxLinkSession.Event.Started, 0)
        assertTrue(initial.actions.contains(CarPlayBoxLinkSession.Action.SendInit))
        val tick = CarPlayBoxLinkSession.reduce(initial.state, CarPlayBoxLinkSession.Event.Tick, 2000)
        assertTrue(tick.actions.contains(CarPlayBoxLinkSession.Action.SendHeartBeat))
        assertTrue(tick.actions.contains(CarPlayBoxLinkSession.Action.SendOpen))
    }
    @Test fun wirelessProfileUsesRealViewport() {
        val bytes = CarPlayBoxMessages.wirelessProfile(1921, 721)
        val frame = (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame
        assertEquals(CarPlayBoxMessages.TYPE_BOX_SETTINGS, frame.type)
        assertEquals("""{"androidAutoSizeW":1920,"androidAutoSizeH":720,"autoConn":1}""", String(frame.payload, Charsets.UTF_8))
    }
    // CarLink 10181: the box's clock and media delay, as node-carplay sends them
    @Test fun wirelessProfileCarriesTheClock() {
        val bytes = CarPlayBoxMessages.wirelessProfile(1920, 720, 1_797_900_000L)
        val frame = (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame
        assertEquals("""{"androidAutoSizeW":1920,"androidAutoSizeH":720,"autoConn":1,"mediaDelay":300,"syncTime":1797900000}""",
            String(frame.payload, Charsets.UTF_8))
    }
    // CarLink 10181: CarPlay at HD as in the maker's app (30 fps, HD), the screen's shape kept
    @Test fun carPlayHdSizeKeepsTheShape() {
        assertEquals(1280 to 480, CarPlayBoxMessages.carPlayHdSize(1920, 720))
        assertEquals(1280 to 720, CarPlayBoxMessages.carPlayHdSize(1920, 1080))
        assertEquals(1024 to 600, CarPlayBoxMessages.carPlayHdSize(1024, 600))
        assertEquals(1280 to 750, CarPlayBoxMessages.carPlayHdSize(1281, 751))
    }
    @Test fun wirelessConnectOnceAndNeverInterruptPhone() {
        val started = CarPlayBoxLinkSession.reduce(CarPlayBoxLinkSession.State(), CarPlayBoxLinkSession.Event.Started, 0)
        val opened = CarPlayBoxLinkSession.reduce(started.state, CarPlayBoxLinkSession.Event.OpenEchoed, 100)
        assertTrue(opened.actions.contains(CarPlayBoxLinkSession.Action.SendWirelessProfile))
        val early = CarPlayBoxLinkSession.reduce(opened.state, CarPlayBoxLinkSession.Event.Tick, 1500)
        assertFalse(early.actions.contains(CarPlayBoxLinkSession.Action.ConnectWireless))
        val due = CarPlayBoxLinkSession.reduce(early.state, CarPlayBoxLinkSession.Event.Tick, 1600)
        assertTrue(due.actions.contains(CarPlayBoxLinkSession.Action.ConnectWireless))
        assertFalse(CarPlayBoxLinkSession.reduce(due.state, CarPlayBoxLinkSession.Event.Tick, 3000).actions.contains(CarPlayBoxLinkSession.Action.ConnectWireless))
        val phone = CarPlayBoxLinkSession.reduce(opened.state, CarPlayBoxLinkSession.Event.PhoneConnected, 1000)
        assertFalse(CarPlayBoxLinkSession.reduce(phone.state, CarPlayBoxLinkSession.Event.Tick, 1600).actions.contains(CarPlayBoxLinkSession.Action.ConnectWireless))
    }
    @Test fun aspectRatioAndRecoveryBudget() {
        assertEquals(1280 to 720, AutoKitRecovery.fit(1920, 720, 1280, 720))
        assertEquals(1920 to 720, AutoKitRecovery.fit(1920, 720, 1920, 720))
        assertEquals(1920 to 1080, AutoKitRecovery.fit(1920, 1080, 1280, 720))
        assertFalse(AutoKitRecovery.validVideoSize(0, 720))
        assertTrue(AutoKitRecovery.recoverable("USB detached"))
        assertFalse(AutoKitRecovery.recoverable("user exit"))
        assertTrue(AutoKitRecovery.canRetry(100, 1000, 3))
        assertFalse(AutoKitRecovery.canRetry(100, 1000, 4))
        assertFalse(AutoKitRecovery.canRetry(1000, 1000, 0))
    }
    @Test fun detectActualVideoCodecWithAnnexBParameterSets() {
        val avc = byteArrayOf(0,0,0,1,0x67,0x42,0x01)
        val hevc = byteArrayOf(0,0,1,0x40,0x01,0x0c)
        assertEquals(AutoKitVideoCodec.AVC, AutoKitVideoCodec.detect(avc, 0, avc.size))
        assertEquals(AutoKitVideoCodec.HEVC, AutoKitVideoCodec.detect(hevc, 0, hevc.size))
        val unknown = byteArrayOf(0,0,0,1,0x65,0x11,0x22)
        assertNull(AutoKitVideoCodec.detect(unknown, 0, unknown.size))
    }
}

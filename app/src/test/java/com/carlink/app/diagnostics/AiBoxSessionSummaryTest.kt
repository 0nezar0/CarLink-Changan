package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CarLink 10199: AI Box sessions in the exported log's summary, Android Auto and CarPlay apart. */
class AiBoxSessionSummaryTest {
    private fun cl(t: Long, text: String) = LogLine(t, LogSource.CARLINK, null, text)
    private fun cp(t: Long, text: String) = LogLine(t, LogSource.CARPLAY, null, text)
    private fun aa(t: Long, text: String) = LogLine(t, LogSource.ANDROID_AUTO, null, text)
    private fun usb(t: Long, event: String, id: String, carPlay: Boolean = false, switch: Boolean = true) = cl(t,
        "AIBox-USB: event=$event vidpid=$id aiBoxSwitch=$switch autoKitSwitch=true kind=IPHONE boxHint=none compatibleCarPlay=$carPlay permission=true deviceClass=0/0/0 usbVersion=2.00 configs=1")

    private fun summary(vararg lines: LogLine) = SessionFactsSummary.summarize(lines.toList().shuffled(java.util.Random(1)))

    private val androidAuto = arrayOf(
        usb(1_000, "route", "18d1:4ee1"),
        cl(1_100, "CarLink: start ANDROID_AUTO USB known=false #s4"),
        aa(5_000, "Decoder capability: codec=OMX.allwinner.video.decoder.avc mime=video/avc target=1920x1080@30"),
        aa(5_100, "Configuring decoder: OMX.allwinner.video.decoder.avc for 1920x1080, max-input-size=1530KB"),
        aa(6_300, "First frame rendered (hardware decode)"),
        cl(6_400, "CarLink: ANDROID_AUTO connected on USB in 5300 ms #s4"),
        cl(60_000, "CarLink: ANDROID_AUTO stopped in 90 ms #s4"),
        usb(60_100, "detach", "18d1:4ee1"),
    )
    private val carPlay = arrayOf(
        usb(100_000, "route", "18d1:4ee1", carPlay = true),
        cl(100_100, "CarLink: start CARPLAY USB known=false #s5"),
        cp(100_500, "CONNECTION_DIAGNOSTIC attempt=3 run=1 phase=USB_DISCOVERY AIBox-USB decision vidpid=18d1:4ee1 carPlaySignature=true aiBox=true action=use reenumerationAttempts=0"),
        cp(103_000, "Video: decoder=OMX.allwinner.video.decoder.hevc mime=video/hevc size=1920x720 operatingRate=30"),
        cp(103_600, "Video: first frame rendered"),
        cl(103_700, "CarLink: CARPLAY connected on USB in 3600 ms #s5"),
        cp(133_000, "AIBox video window=30000ms frames=660 keyframes=2 maxKeyframeGapMs=9000 sinceKeyframeMs=100 maxSenderGapMs=80 rejected=1 resyncs=1"),
        cp(163_000, "AIBox video window=30000ms frames=720 keyframes=2 maxKeyframeGapMs=9000 sinceKeyframeMs=100 maxSenderGapMs=80 rejected=0 resyncs=0"),
    )

    @Test fun androidAutoThenCarPlayGetTheirOwnEntries() {
        val text = summary(*androidAuto, *carPlay)
        val expected = """
            ==== Last session facts ====
            AI BOX
              AI Box sessions in this log: 2 (Android Auto 1, CarPlay 1)
              Newest session: CarPlay, still running at export
            ANDROID_AUTO through the AI Box #s4 (last session)
              Connection type: the AI Box on USB
              Recognised by: its USB id 18d1:4ee1 (a Pixel phone has the same id)
              Video codec: H.264 1920x1080
              Decoder: OMX.allwinner.video.decoder.avc
              First picture: 5.2 s after the session start
              Ended: stopped
            CARPLAY through the AI Box #s5 (current session)
              Connection type: the AI Box on USB
              Recognised by: its CarPlay USB signature
              Video codec: HEVC 1920x720
              Decoder: OMX.allwinner.video.decoder.hevc
        """.trimIndent()
        assertTrue(text, text.startsWith(expected))
        assertTrue(text, text.endsWith("""
              First picture: 3.5 s after the session start
              Picture from the box: 23.0 frames a second on average, 1 rejected, 1 resyncs
              Ended: still running at export
        """.trimIndent().prependIndent("  ")))
        // Written once, under the box.
        assertEquals(1, Regex("(?m)^CARPLAY").findAll(text).count())
        assertEquals(1, Regex("(?m)^ANDROID_AUTO").findAll(text).count())
    }

    /** CarLink 10202: Android Auto through the box gets its pictures a second from the engine's Throughput lines. */
    @Test fun androidAutoThroughTheBoxCountsItsPicturesASecond() {
        val text = summary(*androidAuto,
            aa(11_400, "Throughput over 5000ms: rendered=110 (22fps), fed=112 (22fps), dropped=1, skipped=0, inputWait=40ms, codec=OMX.allwinner.video.decoder.avc"),
            aa(16_400, "Throughput over 5000ms: rendered=120 (24fps), fed=121 (24fps), dropped=0, skipped=0, inputWait=10ms, codec=OMX.allwinner.video.decoder.avc"))
        assertTrue(text, text.contains("""
              First picture: 5.2 s after the session start
              Picture from the box: 23.0 frames a second shown on average, 23.3 received, 1 dropped, over 10 s
              Ended: stopped
        """.trimIndent().prependIndent("  ")))
    }

    @Test fun anOlderThroughputLineWithoutFedStillCounts() {
        val text = summary(*androidAuto, aa(11_400, "Throughput over 5000ms: rendered=100 (20fps), dropped=2, codec=OMX.allwinner.video.decoder.avc"))
        assertTrue(text, text.contains("  Picture from the box: 20.0 frames a second shown on average, 2 dropped, over 5 s\n"))
    }

    @Test fun androidAutoWithoutThroughputLinesHasNoPictureLine() {
        val text = summary(*androidAuto)
        assertFalse(text, text.contains("Picture from the box"))
    }

    @Test fun theExportFilterLeavesTheSummaryReadable() {
        val text = summary(*androidAuto, *carPlay)
        assertEquals(text, text.lines().joinToString("\n", transform = ExportLogPrivacy()::redact))
    }

    @Test fun aNewerDirectSessionIsShownNextToTheBox() {
        val text = summary(*carPlay, cl(200_000, "CarLink: CARPLAY stopped in 80 ms #s5"),
            cl(300_000, "CarLink: start CARPLAY WIRELESS known=true #s6"), cl(300_100, "CarLink: CARPLAY starting on CAR_HOTSPOT (attempt 1) #s6"))
        assertTrue(text, text.contains("AI Box sessions in this log: 1 (Android Auto 0, CarPlay 1)"))
        assertTrue(text, text.contains("CARPLAY through the AI Box #s5 (last session)"))
        assertTrue(text, text.contains("\nCARPLAY #s6 (current session)\n  Connection type: CAR_HOTSPOT"))
    }

    @Test fun aWiredIphoneIsNotTheBox() {
        val text = summary(
            usb(1, "route", "05ac:12a8", carPlay = false), cl(2, "CarLink: start CARPLAY USB known=false #s1"),
            cp(3, "CONNECTION_DIAGNOSTIC attempt=3 run=1 phase=USB_DISCOVERY AIBox-USB decision vidpid=05ac:12a8 carPlaySignature=true aiBox=false action=use"))
        assertFalse(text, text.contains("AI B"))
        assertTrue(text, text.contains("CARPLAY #s1 (current session)\n  Connection type: USB"))
    }

    @Test fun aWiredAndroidPhoneIsNotTheBox() {
        val phone = summary(usb(1, "route", "04e8:6860"), cl(2, "CarLink: start ANDROID_AUTO USB known=false #s1"), usb(900, "route", "18d1:2d00"),
            cl(1_000, "CarLink: start ANDROID_AUTO USB known=false #s2"))
        assertFalse(phone, phone.contains("AI B"))
        // Its accessory mode long after the box was unplugged.
        val later = summary(usb(1, "route", "18d1:4ee1"), usb(2, "detach", "18d1:4ee1"), usb(200_000, "route", "18d1:2d00"),
            cl(200_100, "CarLink: start ANDROID_AUTO USB known=false #s1"))
        assertFalse(later, later.contains("AI B"))
    }

    @Test fun theBoxInAccessoryModeIsStillTheBox() {
        val text = summary(usb(1, "route", "18d1:4ee1"), usb(3_000, "detach", "18d1:4ee1"),
            cl(4_000, "AIBox-USB: inventory changed count=1"), usb(4_001, "inventory", "18d1:2d00"),
            cl(400_000, "AIBox-USB: inventory changed count=1"), usb(400_001, "inventory", "18d1:2d00"),
            cl(500_000, "CarLink: start ANDROID_AUTO USB known=false #s3"), cl(530_000, "CarLink: ANDROID_AUTO failed: PHONE_DID_NOT_ANSWER #s3"))
        assertTrue(text, text.contains("Newest session: Android Auto, ended (PHONE_DID_NOT_ANSWER)"))
        assertTrue(text, text.contains("  First picture: unknown (no first picture line for this session in the log)"))
    }

    /** The merged export reverses lines written in the same millisecond. */
    @Test fun aUsbListOfOneMillisecondIsReadInAnyOrder() {
        val written = listOf(cl(1_000, "AIBox-USB: inventory changed count=1"), usb(1_000, "inventory", "18d1:4ee1", carPlay = true),
            cl(1_500, "CarLink: start CARPLAY USB known=false #s1"))
        val text = SessionFactsSummary.summarize(ConnectionLog.merge(written))
        assertTrue(text, text.contains("CARPLAY through the AI Box #s1 (current session)"))
    }

    @Test fun withTheSwitchOffNothingIsCalledTheBox() {
        val text = summary(usb(1, "route", "18d1:4ee1", switch = false), cl(2, "CarLink: start ANDROID_AUTO USB known=false #s1"))
        assertFalse(text, text.contains("AI B"))
    }

    @Test fun aWirelessSessionWhileTheBoxIsPluggedInIsNotTheBox() {
        val text = summary(usb(1, "route", "18d1:4ee1"), cl(2, "CarLink: start ANDROID_AUTO WIRELESS known=true #s1"))
        assertFalse(text, text.contains("AI B"))
    }
}

package com.carlink.app.diagnostics

import android.app.Application
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.diagnostics.LogMasking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class ConnectionLogTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()

    @After fun clearEvents() = EventLog.clear()

    @Test fun bluetoothStackSectionRequiresKnownStackPidAndMasksAddresses() {
        val own = "12-17 07:51:30.637  3951  4300 I BluetoothSocket: app line"
        val vendor = "12-17 07:51:30.638   777   788 V bt_sdp: AA:BB:CC:DD:EE:FF"
        val unknown = "12-17 07:51:30.639   777   788 V OtherTag: irrelevant"
        val output = sequenceOf("--------- beginning of main", own, vendor, unknown)
        val view = ConnectionLog.bluetoothLogView(output, setOf(777), ConnectionLog::maskLogcat)
        assertEquals("Bluetooth stack log: readable=yes lines=1 reason=stack-pid-matched", view.status)
        assertTrue(view.lines.single().contains("[address]"))
        assertTrue(ConnectionLog.bluetoothLogView(sequenceOf(own), setOf(777), ConnectionLog::maskLogcat)
            .status.contains("readable=no lines=0"))
    }

    @Test fun oldSavedEventsRedactPrivateLocationAndTelephoneOnRead() {
        val line = "1793734323164 [CarLink] fix latitudeDegrees=12.345 callerNumber=0551234567 state=up"
        assertEquals("fix latitudeDegrees=**** callerNumber=**** state=up", ConnectionLog.parseSaved(line)?.message)
        assertEquals("Last known location: ****", ConnectionLog.parseSaved("1793734323164 [GPS] Last known location: 12.345, 54.321")?.message)
        assertEquals("gps=**** active=true", ConnectionLog.parseSaved("1793734323164 [GPS] gps=12.345, 54.321 active=true")?.message)
        assertEquals("Last known location: available", LogMasking.mask("Last known location: available"))
    }

    @Test fun completeSharedLogMasksPrivateHeaderAndPersistedEvents() {
        val log = File(context.filesDir, "logs/carlink.log")
        log.parentFile!!.mkdirs()
        val existed = log.exists()
        val previous = if (existed) log.readBytes() else null
        try {
            log.writeText("1793734323164 [CarLink] Caller callerNumber=0551234567 latitudeE7=241230000\n")
            val result = ConnectionLog.export(context, "Gps Location[gps 24.123,46.456]").readText()
            assertTrue(result, "Gps Location[****]" in result)
            assertTrue(result, "callerNumber=**** latitudeE7=****" in result)
            assertTrue(result, "==== System log (CarLink processes) ====" in result)
            for (raw in listOf("0551234567", "241230000", "24.123,46.456")) assertTrue(raw !in result)
        } finally {
            if (previous != null) log.writeBytes(previous) else log.delete()
        }
    }

    @Test fun masksBluetoothAddressesLikeDiAuto() {
        assertEquals("Phone [address] connected", LogMasking.mask("Phone AA:bb:01:23:45:67 connected"))
        assertEquals("id [address]", LogMasking.mask("id aa-bb-cc-dd-ee-ff"))
        // Times and versions are left alone.
        assertEquals("12:04:33.120 v1.2.3", LogMasking.mask("12:04:33.120 v1.2.3"))
    }

    @Test fun masksPasswordValues() {
        assertEquals("joined password=[hidden], psk: [hidden]", LogMasking.mask("joined password=s3cret!, psk: abc123"))
        assertEquals("passphrase=[hidden] ok", LogMasking.mask("passphrase=\"two words\" ok"))
        // Words alone are left alone.
        assertEquals("wrong password, try again", LogMasking.mask("wrong password, try again"))
    }

    @Test fun eventLogMasksAndKeepsOnlyTheNewestEntries() {
        repeat(EventLog.CAPACITY + 5) { EventLog.add("Test", "event $it") }
        EventLog.add("Bluetooth", "11:22:33:44:55:66 bonded")
        val entries = EventLog.entries.value
        assertEquals(EventLog.CAPACITY, entries.size)
        assertEquals("[address] bonded", entries.last().message)
    }

    @Test fun parsesDiAutoJournalLines() {
        val lines = ConnectionLog.parseDiAuto(listOf("1760000000000 [6] Handshake failed", "garbage", "1760000000500 [4] Started"))
        assertEquals(2, lines.size)
        assertEquals('E', lines[0].level)
        assertEquals(LogSource.ANDROID_AUTO, lines[0].source)
        assertEquals("Started", lines[1].text)
        assertEquals(1760000000500, lines[1].timeMillis)
    }

    @Test fun dropsDiAutoThreadIdPrefix() {
        val lines = ConnectionLog.parseDiAuto(listOf("1760000000000 [4] [2] Decoder stopped: New surface"))
        assertEquals("Decoder stopped: New surface", lines.single().text)
    }

    @Test fun datesDiPlayLinesFromTheHeaderAndRollsOverMidnight() {
        val lines = ConnectionLog.parseDiPlay(listOf(
            "DiPlay log started 2026-10-09 23:59:58.000 pid=1 path=x",
            "23:59:59.500  Video start failed",
            "00:00:01.000  Retrying",
        ), 0)
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        assertEquals(2, lines.size)
        assertEquals("2026-10-09 23:59:59.500", format.format(lines[0].timeMillis))
        assertEquals("2026-10-10 00:00:01.000", format.format(lines[1].timeMillis))
        assertEquals('E', lines[0].level)
    }

    @Test fun hiddenReceiveCountersAreNormalFromAndroid10ButNotBefore() {
        val hidden = "wireless snapshot receiveCounters windowMs=10002 udpScope=device udp4=unavailable failureClass=FileNotFoundException"
        assertEquals(null, ConnectionLog.diPlayLevel(hidden, sdk = 29))
        assertEquals('E', ConnectionLog.diPlayLevel(hidden, sdk = 28))
        assertEquals('E', ConnectionLog.diPlayLevel(
            "wireless snapshot receiveCounters windowMs=10002 udpScope=device udp4=unavailable failureClass=IOException", sdk = 29))
        assertEquals(null, ConnectionLog.diPlayLevel(
            "wireless snapshot receiveCounters windowMs=10002 udpScope=device ifaceRx=sampled ifaceRxErrorsDelta=0", sdk = 28))
    }

    @Test fun anIdleWiredControlReadIsNotAProblemButAFailureIs() {
        val counters = "elapsedMs=100 readCalls=1833 writeCalls=40 readTimeouts=1797 ends=0 failures=0 maxReadMs=104 maxWriteMs=6"
        val prefix = "CONNECTION_DIAGNOSTIC attempt=12 run=1 phase=CONTROL wired io"
        val lines = ConnectionLog.parseDiPlay(listOf(
            "DiPlay log started 2026-10-23 17:43:00.000 pid=1 path=x",
            "17:46:52.356  $prefix operation=READ result=TIMED_OUT $counters", // issue #5, every 10 s
            "17:46:52.400  $prefix operation=READ result=COMPLETED $counters",
            "17:46:52.500  CONNECTION_DIAGNOSTIC attempt=12 run=1 phase=CONTROL wired io final readCalls=9 readTimeouts=8",
            "17:46:53.000  $prefix operation=READ result=FAILED $counters",
            "17:46:54.000  $prefix operation=READ result=ENDED $counters",
            "17:46:55.000  AirPlay timeout waiting for RTSP SETUP",
        ), 0)
        assertEquals(listOf(null, null, null, 'E', 'W', 'W'), lines.map { it.level })
    }

    @Test fun readsEngineFilesAndEventsNewestFirstAndExportsThem() {
        File(context.filesDir, "diagnostics").apply { mkdirs() }.resolve("current.log")
            .writeText("1760000001000 [4] aa first\n1760000003000 [4] aa second\n")
        EventLog.add("Coordinator", "carlink event", 1760000002000)
        val lines = ConnectionLog.read(context)
        assertEquals(listOf("aa second", "Coordinator: carlink event", "aa first"), lines.map { it.text })

        val file = ConnectionLog.export(context, "header")
        assertTrue(file.path.contains("/cache/shared/"))
        val text = file.readText()
        assertTrue(text.startsWith("header"))
        assertTrue(text.indexOf("aa first") < text.indexOf("aa second"))
    }

    @Test fun theSharedLogCarriesTheStereoBluetoothBlockAfterTheHeader() {
        val file = ConnectionLog.export(context, "CarLink connection log")
        val text = file.readText()
        assertTrue(text.startsWith("CarLink connection log\n\nExternal Bluetooth probe: classification="))
        assertTrue("advancedDiagnostics=off since=none\nRFCOMM listener probe:" in text)
        assertTrue("(advanced diagnostics off: not run)" in text)
        for (part in listOf("diauto.evidence=", "prop sys.fyt.bluetooth_type=", "node /dev/auto_serial=", "port ****",
            "packages=", "adapter present=", "bonded=", "knownPhones=")) {
            assertTrue("missing $part", part in text)
        }
    }

    @Test fun savedCarLinkLinesComeBackForReportsAfterARestart() {
        val e = ConnectionLog.parseSaved("1793734323164 [CarLink] start CARPLAY WIRELESS known=true #s1")!!
        org.junit.Assert.assertEquals(1793734323164L, e.timeMillis)
        org.junit.Assert.assertEquals("CarLink", e.tag)
        org.junit.Assert.assertEquals("start CARPLAY WIRELESS known=true #s1", e.message)
        org.junit.Assert.assertNull(ConnectionLog.parseSaved("  signals=none"))
    }

    @Test fun theSystemLogHidesPasswordsAndAddresses() {
        val line = ConnectionLog.maskLogcat("11-17 10:00:00.000  123  456 I Hotspot: ssid=Car psk=secret123 password: hunter22 peer AA:BB:CC:DD:EE:FF")
        assertTrue(line, "secret123" !in line && "hunter22" !in line)
        assertTrue(line, "psk=[hidden]" in line && "password=[hidden]" in line)
        assertTrue(line, "AA:BB:CC:DD:EE:FF" !in line)
        assertTrue(line, "ssid=Car" in line)
    }

    @Test fun exportPrivacyRemovesPrivateFieldsWithoutChangingUsefulDiagnostics() {
        val input = """deviceName="Nizar Test Phone" peer=fe80::aee0:91ff%wlan0 password="temporary test phrase" seed=privateSeed"""
        val privacy = ExportLogPrivacy()
        val first = privacy.redact(input)
        for (raw in listOf("Nizar Test Phone", "fe80::aee0:91ff", "temporary test phrase", "privateSeed")) {
            assertTrue(first, raw !in first)
        }
        assertTrue(first, "password=****" in first)
        assertTrue(first, "seed=****" in first)
        assertEquals(first, privacy.redact(input))
        assertEquals(first, ExportLogPrivacy().redact(input))
        assertEquals("GPS: Last known location: ****", privacy.redact("GPS: Last known location: 21.12345, 39.98765"))
    }

    @Test fun theLocationLabelStillMasksPrivateFieldsBeforeIt() {
        val output = ExportLogPrivacy().redact("ssid=HomeNet peer=192.0.2.5 Last known location: 24.1234, 46.5678")
        for (sensitive in listOf("HomeNet", "192.0.2.5", "24.1234", "46.5678")) {
            assertTrue(output, sensitive !in output)
        }
        assertEquals("ssid=**** peer=**** Last known location: ****", output)
    }

    @Test fun exportPrivacyMasksJsonValuesAndStillKeepsTheConnectionResult() {
        val privacy = ExportLogPrivacy()
        val output = privacy.redact("""{"phoneName":"private \"display\" name","password":"test password"} peer=192.0.2.11 bt=02:12:34:56:78:9a Connected on CAR_HOTSPOT""")
        for (sensitive in listOf("private", "display", "test password", "192.0.2.11", "02:12:34:56:78:9a")) {
            assertTrue(output, sensitive !in output)
        }
        assertTrue(output, "Connected on CAR_HOTSPOT" in output)
    }

    @Test fun exportStillWritesACompleteFileWithPrivateFieldsMasked() {
        val app = RuntimeEnvironment.getApplication()
        val header = """CarLink regression check: ssid="private Wi-Fi" peer=192.0.2.99 password="some private key""""
        val text = ConnectionLog.export(app, header).readText()
        assertTrue(text, text.startsWith("CarLink regression check:"))
        assertTrue("External Bluetooth probe:" in text)
        assertTrue("==== System log (CarLink processes) ====" in text)
        assertTrue(text, "==== Wheel and media keys (system log, as far back as it goes) ====" in text)
        for (sensitive in listOf("private Wi-Fi", "192.0.2.99", "some private key")) {
            assertTrue(sensitive !in text)
        }
    }

    @Test fun fullExportUsesStarsWithoutChangingTheDiagnosticFields() {
        val privacy = ExportLogPrivacy()
        val line = "location=24.1234, 46.1234 phoneNumber=+966 555 012 345 serial=example screen=1920x720 android=9 and [address]"
        val output = privacy.redact(line)
        assertEquals("location=**** phoneNumber=**** serial=**** screen=1920x720 android=9 and ****", output)
        assertEquals("password=****", fullLogStars("password=[hidden]"))
    }

    @Test fun anExportCarriesTheSystemLogSection() {
        val app = RuntimeEnvironment.getApplication()
        val text = ConnectionLog.export(app, "header").readText()
        assertTrue(text.startsWith("header"))
        assertTrue("==== System log (CarLink processes) ====" in text)
    }

    @Test fun theKeySectionAsksTheSystemLogForDiPlaysKeyTagsOnly() {
        val command = ConnectionLog.keyLogcatCommand()
        assertEquals(listOf("logcat", "-d", "-v", "threadtime", "-t", "400", "-s", "DiPlay-MediaKeys:V", "DiPlay-WheelKeys:V"), command)
    }

    @Test fun keyLinesSurviveTheExportPrivacyFilter() {
        val privacy = ExportLogPrivacy()
        // Synthetic lines in the form DiPlay writes them.
        for (line in listOf(
            "12-10 16:20:01.123  3610  3610 I DiPlay-MediaKeys: media key KEYCODE_MEDIA_NEXT -> CarPlay 4 sent=true",
            "12-10 16:20:01.140  3610  3610 I DiPlay-MediaKeys: media key KEYCODE_MEDIA_PLAY -> CarPlay 3 sent=true",
            "12-10 16:20:05.002  3610  3610 I DiPlay-MediaKeys: media key KEYCODE_MEDIA_STOP not used by CarPlay",
        )) {
            assertEquals(line, privacy.redact(line))
        }
    }

    @Test fun aaExportKeepsOlderLinesWhileTheScreenStillShowsOnly400() {
        val files = ConnectionLog.diAutoFiles(context)
        files.first().parentFile!!.mkdirs()
        try {
            files.first().writeText((0 until 300).joinToString("\n", postfix = "\n") {
                "${1760000000000L + it} [4] older-$it"
            })
            val current = ConnectionLog.AA_EXPORT_LINES + 200
            files.last().writeText((0 until current).joinToString("\n", postfix = "\n") {
                "${1760000000300L + it} [4] current-$it"
            })
            val exported = ConnectionLog.exportAa(files)
            assertEquals(ConnectionLog.AA_EXPORT_LINES, exported.size)
            assertEquals("current-200", exported.first().text)
            assertEquals("current-${current - 1}", exported.last().text)
            assertEquals(400, ConnectionLog.readEngines(context).first().size)
        } finally {
            files.forEach { it.delete() }
        }
    }

    @Test fun rfcommProbeIsInExportHeaderEvenWithoutAnEngineLog() {
        val saved = File(context.filesDir, "aa-rfcomm-probe.txt")
        try {
            saved.writeText("captured=test boot=unknown\nrandomSecure=ACCEPT_FAILED acceptMs=4")
            val output = ConnectionLog.export(context, "header").readText()
            assertTrue(output.indexOf("External Bluetooth probe:") < output.indexOf("RFCOMM listener probe (boot not verified):"))
            assertTrue("randomSecure=ACCEPT_FAILED acceptMs=4" in output)
            assertTrue(output.indexOf("RFCOMM listener probe") < output.indexOf("==== System log"))
        } finally {
            saved.delete()
        }
    }

    @Test fun onlySyntheticLinkSessionIsKeptWhileOtherTokensStayMasked() {
        val privacy = ExportLogPrivacy()
        assertEquals("CL I  CarLink-AA2: link start origin=phone-inbound-5288 session=#s12 token=**** session=****",
            privacy.redact("CL I  CarLink-AA2: link start origin=phone-inbound-5288 session=#s12 token=secret session=rawSession"))
        assertEquals("CarLink-AA2: link live origin=usb session=none", privacy.redact("CarLink-AA2: link live origin=usb session=none"))
        assertEquals("Other: session=****", privacy.redact("Other: session=#s12"))
        assertEquals("CarLink-AA2: link live origin=usb session=****",
            privacy.redact("CarLink-AA2: link live origin=usb session=realSessionToken"))
    }

    @Test fun p2pCallSessionIsSyntheticButOtherValuesStayMasked() {
        val privacy = ExportLogPrivacy()
        val prefix = "WifiDirectManager: p2p call=requestGroupInfo reason=native-adopt-or-create session="
        assertEquals(prefix + "#s23 id=1 token=****", privacy.redact(prefix + "#s23 id=1 token=secret"))
        assertEquals(prefix + "**** id=1", privacy.redact(prefix + "privateSession id=1"))
    }

    @Test fun channelTraceSurvivesOrdinaryCarLinkExportBurst() {
        val initial = EventLog.Entry(10L, "CarLink-P2P",
            "p2p channel=open owner=releaseAndroidAutoGroup.read pid=5 proc=aa openChannelsThisProcess=1")
        val regular = (1L..500L).map { EventLog.Entry(it + 100, "CarLink", "line $it") }
        val tail = initial.copy(timeMillis = 520, message = "p2p channel=close owner=releaseAndroidAutoGroup.read")
        val exported = ConnectionLog.exportEvents(listOf(initial) + regular.take(419) + tail + regular.drop(419))
        assertEquals(502, exported.size)
        assertEquals(10L, exported.first().timeMillis)
        assertEquals(600L, exported.last().timeMillis)
        assertEquals(2, exported.count { it.text.startsWith("CarLink-P2P:") })
    }

    // CarLink 10193: a day's box sessions were cut at 400 events (CS75 log 2026-12-24).
    @Test fun exportKeepsMoreThanTheLiveScreensEvents() {
        val regular = (1L..9_000L).map { EventLog.Entry(it, "AutoKit", "line $it") }
        val exported = ConnectionLog.exportEvents(regular)
        assertEquals(ConnectionLog.EXPORT_EVENT_LINES, exported.size)
        assertEquals(9_000L, exported.last().timeMillis)
    }

    @Test fun sessionFactsFollowTheHeaderAfterARealBlankLine() {
        val text = ConnectionLog.withFacts("header", "==== Last session facts ====")
        assertEquals("header\n\n==== Last session facts ====", text)
        assertEquals(listOf("header", "", "==== Last session facts ===="), text.lines())
        assertTrue(!text.contains("\\n"))
        assertEquals("header", ConnectionLog.withFacts("header", ""))
    }

    @Test fun audioStatsWithZeroWriteErrorsAreNotAProblem() {
        val stats = "audio stats audioType=media channel=MEDIA routeType=21 codec=AAC_LC trackState=1 playState=3 " +
            "sampleRate=48000 trackBufferFrames=24000 rx=234 dropped=0 reordered=0 lateDropped=0 underruns=+0 queue=0 " +
            "playing=true maxGapMs=392 sinceRxMs=320 maxWriteMs=249 writtenFrames=239616 totalWrittenFrames=16863232 " +
            "playbackHeadFrames=16846428 playbackAdvanceFrames=241163 estimatedQueuedFrames=16804 writeErrors=0 " +
            "lastWriteError=none zeroWrites=0 partialWrites=0 decoderDroppedTotal=0 outputBuffersTotal=16459 rebuffers=0 " +
            "playbackRate=47909 ended=false"
        assertEquals(null, ConnectionLog.diPlayLevel(stats))
        assertEquals('E', ConnectionLog.diPlayLevel(stats.replace("writeErrors=0", "writeErrors=3")))
        assertEquals('E', ConnectionLog.diPlayLevel(stats.replace("lastWriteError=none", "lastWriteError=dead object")))
    }

    @Test fun zeroFailureAndErrorCountersAreNotProblems() {
        assertEquals(null, ConnectionLog.diPlayLevel("pairing summary authFailures=0"))
        assertEquals(null, ConnectionLog.diPlayLevel("decoder stats decoderErrors=+0"))
        assertEquals('E', ConnectionLog.diPlayLevel("pairing summary authFailures=0 writeErrors=2"))
    }

    @Test fun aPlainFailedWordIsStillAnError() {
        assertEquals('E', ConnectionLog.diPlayLevel("connect failed"))
        assertEquals('E', ConnectionLog.diPlayLevel("writeErrors=0, then the stream failed"))
    }
}

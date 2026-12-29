package com.carlink.legacy.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlin.concurrent.thread

class DiagnosticsPartsTest {
    private fun get(url: String): Pair<Int, String> {
        val c = URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection
        return c.responseCode to (if (c.responseCode == 200) c.inputStream else c.errorStream).readBytes().toString(Charsets.UTF_8)
    }

    @Test
    fun theLogPageOnlyAnswersItsOwnLinkAndWaitsForTheLog() {
        val page = FullLogPage(FullLogPage.page(FullLogPage.Texts("ar", true, "سجل <1>", "h", "c", "d", "f", "g", "l", "x")))
        try {
            assertTrue(page.start()!! > 0)
            val url = page.url("127.0.0.1")
            val (code, html) = get(url)
            assertEquals(200, code)
            assertTrue("سجل &lt;1&gt;" in html && "dir=\"rtl\"" in html)
            assertEquals(404, get(url.substringBefore("/b/") + "/").first)
            assertEquals(404, get(url.substringBefore("/b/") + "/b/nope/report").first)
            thread { Thread.sleep(200); page.complete("the log") }
            assertEquals(200 to "the log", get(url + "report"))
        } finally {
            page.stop()
        }
        assertTrue(runCatching { get(page.url("127.0.0.1")) }.isFailure)
    }

    @Test
    fun onlyAddressesAPhoneCanReachAreOffered() {
        assertEquals(listOf(0, 1, 2, 3, null, null), listOf("ap0", "p2p-wlan0-1", "wlan0", "eth0", "rmnet_data0", "tun0").map(FullLogPage::rank))
    }

    @Test
    fun aBluetoothModuleIsKnownByItsPortsAndSettings() {
        fun signals(files: Set<String>, properties: Map<String, String>, service: Boolean = false) =
            StereoBluetooth.signals({ it in files }, { properties[it] }) { service }
        assertEquals(emptyList<Any>(), signals(emptySet(), mapOf("sys.fyt.bluetooth_type" to "0")))
        assertEquals(listOf(StereoBluetooth.Signal.FYT_SETTING, StereoBluetooth.Signal.FYT_PORT),
            signals(setOf("/dev/auto_serial"), mapOf("sys.fyt.bluetooth_type" to "1")))
        assertEquals(listOf(StereoBluetooth.Signal.SERVICE, StereoBluetooth.Signal.MODULE_SETTING),
            signals(emptySet(), mapOf("rw.zlink.bt.type" to "EXTRA"), service = true))
    }

    @Test
    fun theCallTestMeasuresTheLoudestSample() {
        assertEquals(0, CallAudioTest.peak(ByteArray(8)))
        assertEquals(16384, CallAudioTest.peak(byteArrayOf(0, 1, 0, 0x40, 0, 0)))
        assertTrue(CallAudioTest.peak(byteArrayOf(0, 0x80.toByte())) >= 32767)
    }

    @Test
    fun theSoundsNowPlayingComeFromTheEnginesLines() {
        fun car(t: Long, text: String) = LogLine(t, LogSource.CARPLAY, null, text)
        val log = listOf(
            car(99_000, "audio stats audioType=alert playing=false sampleRate=24000 estimatedQueuedFrames=0"),
            car(98_000, "audio stats audioType=media playing=true sampleRate=48000 estimatedQueuedFrames=9600"))
        assertEquals(AudioFigures(listOf(AudioKind.MEDIA), 48_000, 200), LegacyConnectionLog.audio(log, false, 0, 100_000))
        assertNull(LegacyConnectionLog.audio(emptyList(), false, 0, 100_000))
    }
}

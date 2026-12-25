package com.carlink.app.diagnostics

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullLogOnPhoneTest {
    private val texts = FullLogOnPhone.PageTexts(
        lang = "ar", rtl = true, title = "السجل <الكامل>", hint = "hint", copy = "نسخ", copied = "copied \"ok\"",
        copyFailed = "fail</script><script>alert(1)</script>", download = "dl", loading = "loading", loadFailed = "lf", retry = "retry",
    )
    private val log = "CarLink full log\n2026-11-28 17:00:00.000  CP E  فشل الاتصال\n"
    private var session: FullLogOnPhone.Session? = null

    @After
    fun stop() {
        session?.stop()
    }

    private fun start(addresses: List<String> = listOf("127.0.0.1"), onIdle: () -> Unit = {}, idle: Int = FullLogOnPhone.IDLE_TIMEOUT_MILLIS):
        FullLogOnPhone.Session {
        val started = FullLogOnPhone.start(log, texts, addresses, onIdle = onIdle, idleTimeoutMillis = idle)
        assertTrue("$started", started is FullLogOnPhone.Start.Started)
        return (started as FullLogOnPhone.Start.Started).session.also { session = it }
    }

    private class Answer(val status: Int, val type: String?, val body: String)

    private fun request(url: String, method: String = "GET", body: String? = null): Answer {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        if (body != null) {
            val bytes = body.toByteArray()
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        val text = stream?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
        val type = connection.contentType
        connection.disconnect()
        return Answer(status, type, text)
    }

    @Test
    fun noAddressMeansNoNetwork() {
        assertEquals(FullLogOnPhone.Start.NoNetwork, FullLogOnPhone.start(log, texts, emptyList()))
    }

    @Test
    fun endpointUsesTheBestAddressAndListsTheOthers() {
        val e = start(listOf("127.0.0.1", "10.0.0.9")).endpoint
        assertTrue(e.url, e.url.matches(Regex("http://127\\.0\\.0\\.1:\\d+/b/[0-9a-f]{16}/")))
        assertEquals(1, e.otherUrls.size)
        assertTrue(e.otherUrls[0].startsWith("http://10.0.0.9:"))
    }

    @Test
    fun servesTheLogAsUtf8PlainText() {
        val e = start().endpoint
        val page = request(e.url)
        assertEquals(200, page.status)
        assertTrue(page.body.contains("السجل &lt;الكامل&gt;"))
        assertTrue(page.body.contains("dir=\"rtl\""))
        val report = request(e.url + "report")
        assertEquals(200, report.status)
        assertEquals("text/plain; charset=utf-8", report.type)
        assertEquals(log, report.body)
    }

    @Test
    fun qrReportEndpointStillServesTheWholeLogWithSystemPayloadsMasked() {
        val raw = log + "==== System log (CarLink processes) ====\n" +
            "12-09 00:30:12.317  4284 12121 I xcertplay-usb:   [0] NMEA: \\" + "\$" +
            "GPGGA,123456.00,2440.0000,N,04642.0000,E\\n\n" +
            "12-09 00:30:12.317  4284 12121 I xcertplay-usb:   raw-body=24 47 50 47\n" +
            "CarLink connected on SAME_WIFI in 4870 ms\n"
        val filtered = raw.lineSequence().joinToString("\n", transform = ExportLogPrivacy()::redact)
        val started = FullLogOnPhone.start(filtered, texts, listOf("127.0.0.1")) as FullLogOnPhone.Start.Started
        session = started.session
        assertEquals(200, request(started.session.endpoint.url).status)
        val response = request(started.session.endpoint.url + "report")
        assertEquals(200, response.status)
        assertEquals(filtered, response.body)
        assertTrue(response.body.contains("NMEA: ****") && response.body.contains("raw-body=****"))
        assertTrue(response.body.contains("connected on SAME_WIFI"))
        assertFalse(response.body.contains("2440.0000") || response.body.contains("24 47 50 47"))
    }

    @Test
    fun aWrongTokenGetsNothing() {
        val e = start().endpoint
        val wrong = e.url.replace(Regex("/b/[0-9a-f]{16}/"), "/b/0000000000000000/") + "report"
        assertEquals(404, request(wrong).status)
        // The settings routes of DiPlay's server give nothing away.
        assertEquals("{}", request(e.url + "export").body)
    }

    /** No six-digit code: the token in the link is the only way in, and the link alone opens the log. */
    @Test
    fun theLinkAloneOpensTheLogAndThereIsNoCodeEntry() {
        val e = start().endpoint
        val root = e.url.substringBefore("/b/") + "/"
        assertEquals(404, request(root).status)
        assertEquals(404, request(root + "code", "POST", "123456").status)
        assertEquals(log, request(e.url + "report").body)
        val page = String(FullLogOnPhone.pageHtml(texts), Charsets.UTF_8)
        assertFalse(page.contains("<input"))
    }

    @Test
    fun stopEndsThePage() {
        val s = start()
        assertEquals(200, request(s.endpoint.url + "report").status)
        s.stop()
        val after = runCatching { request(s.endpoint.url + "report").status }.getOrNull()
        assertTrue("still answered: $after", after == null || after == 404)
        s.stop() // twice is fine
    }

    @Test
    fun stopsByItselfWhenIdle() {
        val idle = CountDownLatch(1)
        start(onIdle = { idle.countDown() }, idle = 300)
        assertTrue(idle.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun pageTextsCannotBreakOutOfTheScript() {
        val page = String(FullLogOnPhone.pageHtml(texts), Charsets.UTF_8)
        assertFalse(page.contains("<script>alert(1)"))
        assertTrue(page.contains("\\u003c/script\\u003e"))
        assertEquals("\"a\\\"b\\\\c\\n\\u003c\"", FullLogOnPhone.js("a\"b\\c\n<"))
        assertEquals("&lt;b&gt; &amp; &quot;x&quot; &#39;", FullLogOnPhone.html("<b> & \"x\" '"))
    }

    /** What both Copy full log and the phone page get: saved passwords and addresses hidden. */
    @Test
    fun theServedLogIsCleaned() {
        val raw = "Same Wi-Fi joined, key Sup3rSecret!, peer aa:bb:cc:dd:ee:ff, password=hunter22 Ayush's S25 Ultra"
        val clean = GitHubIssueReport.clean(raw, listOf("Sup3rSecret!", ""))
        assertFalse(clean, clean.contains("Sup3rSecret!"))
        assertFalse(clean, clean.contains("hunter22"))
        assertFalse(clean, clean.contains("aa:bb:cc:dd:ee:ff"))
        assertFalse(clean, clean.contains("Ayush"))
        assertTrue(clean, clean.contains("S25 Ultra"))
    }

    @Test
    fun thePageStartedBeforeTheLogServesTheLinkAtOnceAndTheLogOnceItIsReady() {
        val pending = FullLogOnPhone.PendingLog()
        val started = FullLogOnPhone.startPending(pending, texts, listOf("127.0.0.1"))
        assertTrue("$started", started is FullLogOnPhone.Start.Started)
        val s = (started as FullLogOnPhone.Start.Started).session.also { session = it }
        assertEquals(200, request(s.endpoint.url).status)
        val answer = java.util.concurrent.atomic.AtomicReference<Answer>()
        val reader = Thread { answer.set(request(s.endpoint.url + "report")) }.apply { start() }
        Thread.sleep(300)
        assertTrue("the report waited for the log", reader.isAlive)
        pending.complete(log)
        reader.join(5_000)
        assertEquals(log, answer.get()?.body)
    }

    @Test
    fun stoppingThePageReleasesAReportWaitingForTheLog() {
        val pending = FullLogOnPhone.PendingLog()
        pending.cancel()
        assertTrue(runCatching { pending.await() }.isFailure)
        pending.complete("late")
        assertTrue(runCatching { pending.await() }.isFailure)
    }

    @Test
    fun aLargeLogIsServedWithoutTruncatingItsContents() {
        val full = ("CarLink: synthetic diagnostic event with masked values ****\n".repeat(31_000))
        val pending = FullLogOnPhone.PendingLog()
        pending.complete(full)
        val started = FullLogOnPhone.startPending(pending, texts, listOf("127.0.0.1")) as FullLogOnPhone.Start.Started
        session = started.session
        assertEquals(full, request(started.session.endpoint.url + "report").body)
    }

    @Test
    fun anUnreadyLogReturnsAnErrorAndTheSameLinkCanBeRetried() {
        val pending = FullLogOnPhone.PendingLog(waitMillis = 80)
        val started = FullLogOnPhone.startPending(pending, texts, listOf("127.0.0.1")) as FullLogOnPhone.Start.Started
        session = started.session
        val url = started.session.endpoint.url
        val page = request(url).body
        assertTrue(page.contains("request.timeout = ${FullLogOnPhone.BROWSER_TIMEOUT_MILLIS}"))
        assertTrue(page.contains("id=\"progress\"") && page.contains("id=\"retry\""))
        assertTrue(request(url + "report").status >= 400)
        pending.complete(log)
        pending.complete("a second export must not replace the snapshot")
        assertEquals(log, request(url + "report").body)
    }
}

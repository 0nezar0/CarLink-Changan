package com.carlink.legacy.diagnostics

import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Diagnostics › QR for the full log, as in modern CarLink (`FullLogOnPhone`): one QR code is far too
 * small for the log, so it carries a link to a page this screen serves itself. The random part of the
 * link is the only key; everything else answers 404. Only reads are answered, and it stops by itself
 * after [idleMillis] without a request.
 */
class FullLogPage(private val page: ByteArray, private val idleMillis: Long = 10 * 60_000L, private val onIdle: () -> Unit = {}) {
    private val token = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { ((it.toInt() and 0xff) + 0x100).toString(16).substring(1) }
    private val ready = CountDownLatch(1)
    @Volatile private var log: ByteArray? = null
    @Volatile private var closed = false
    @Volatile private var lastUsed = System.nanoTime()
    private var server: ServerSocket? = null
    private val workers = ThreadPoolExecutor(0, 8, 20, TimeUnit.SECONDS, SynchronousQueue()) { task ->
        Thread(task, "carlink-log-page").apply { isDaemon = true }
    }

    /** The port, or null when none could be opened. */
    fun start(): Int? {
        val socket = runCatching { ServerSocket(0) }.getOrNull() ?: return null
        server = socket
        socket.soTimeout = 500
        Thread({
            while (!closed) {
                try {
                    val client = socket.accept()
                    runCatching { workers.execute { runCatching { client.use(::answer) } } }.onFailure { runCatching { client.close() } }
                } catch (_: SocketTimeoutException) {
                    if (System.nanoTime() - lastUsed > idleMillis * 1_000_000) { stop(); onIdle() }
                } catch (_: Exception) {
                    if (!closed) { stop(); onIdle() }
                }
            }
        }, "carlink-log-page-accept").apply { isDaemon = true }.start()
        return socket.localPort
    }

    fun url(address: String): String = "http://$address:${server?.localPort}/b/$token/"

    /** The log is read after the QR code is already on the screen; a phone that was faster waits for it. */
    fun complete(text: String) {
        log = text.toByteArray(Charsets.UTF_8)
        ready.countDown()
    }

    fun stop() {
        closed = true
        ready.countDown()
        runCatching { server?.close() }
        workers.shutdown()
    }

    private fun answer(client: Socket) {
        client.soTimeout = 10_000
        val request = requestLine(client) ?: return
        val parts = request.split(' ')
        val path = parts.getOrNull(1).orEmpty().substringBefore('?')
        val key = path.removePrefix("/b/").substringBefore('/')
        val known = path.startsWith("/b/") && MessageDigest.isEqual(key.toByteArray(), token.toByteArray())
        val body = when {
            parts[0] != "GET" || !known -> null
            path.endsWith("/$token/") -> page
            path.endsWith("/$token/report") -> { ready.await(60, TimeUnit.SECONDS); log }
            else -> null
        }
        if (known) lastUsed = System.nanoTime()
        val type = if (body === page) "text/html" else "text/plain"
        val content = body ?: "Not found".toByteArray()
        BufferedOutputStream(client.getOutputStream()).run {
            write(("HTTP/1.1 ${if (body == null) "404 Not Found" else "200 OK"}\r\nContent-Type: $type; charset=utf-8\r\n" +
                "Content-Length: ${content.size}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n" +
                "Connection: close\r\n\r\n").toByteArray())
            write(content)
            flush()
        }
        client.shutdownOutput()
    }

    /** Reads the whole head, so that closing does not reset the phone's connection; null when it is too long. */
    private fun requestLine(client: Socket): String? {
        val input = client.getInputStream().buffered()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0 || head.length > 16_384) return null
            head.append(b.toChar())
        }
        return head.lineSequence().firstOrNull()
    }

    class Texts(val language: String, val rtl: Boolean, val title: String, val hint: String, val copy: String, val copied: String,
                val copyFailed: String, val download: String, val loading: String, val loadFailed: String)

    companion object {
        /** This screen's addresses a phone can reach, its own hotspot first. */
        fun addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }
                .flatMap { network -> network.inetAddresses.toList().filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    .map { rank(network.name) to it.hostAddress.orEmpty() } }
                .filter { it.first != null }.sortedBy { it.first }.map { it.second }.distinct()
        }.getOrDefault(emptyList())

        /** Mobile data and VPN addresses are left out: a phone beside the screen cannot reach them. */
        internal fun rank(name: String): Int? = when {
            name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 0
            name.startsWith("p2p") -> 1
            name.startsWith("wlan") -> 2
            name.startsWith("eth") || name.startsWith("bt-pan") || name.startsWith("rndis") -> 3
            else -> null
        }

        internal fun html(text: String): String = buildString {
            for (ch in text) when (ch) {
                '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;")
                else -> append(ch)
            }
        }

        internal fun js(text: String): String = buildString {
            append('"')
            for (ch in text) if (ch.isLetterOrDigit() || ch in " .,:-") append(ch)
                else append("\\u").append((ch.code + 0x10000).toString(16).substring(1))
            append('"')
        }

        fun page(t: Texts): ByteArray = """<!DOCTYPE html>
<html lang="${html(t.language)}" dir="${if (t.rtl) "rtl" else "ltr"}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><meta name="robots" content="noindex">
<title>${html(t.title)}</title>
<style>
:root{color-scheme:dark}
body{margin:0;padding:20px 16px 40px;background:#0b1410;color:#e8f0ea;font:16px/1.5 -apple-system,"Segoe UI",Roboto,"Noto Sans","Noto Sans Arabic",sans-serif}
main{max-width:900px;margin:0 auto}h1{font-size:22px;margin:0 0 6px}p{color:#9fb0a5;font-size:14px;margin:0 0 14px}
.row{display:flex;gap:10px;flex-wrap:wrap;margin-bottom:12px}
button{flex:1 1 140px;padding:13px 16px;border-radius:999px;border:0;font-size:16px;font-weight:600;background:#6fe09a;color:#062012}
button.alt{background:#22332a;color:#e8f0ea}button:disabled{opacity:.5}
textarea{width:100%;box-sizing:border-box;height:60vh;padding:12px;border-radius:12px;border:1px solid #22332a;background:#070d0a;color:#e8f0ea;font:12px/1.4 ui-monospace,Menlo,Consolas,monospace;direction:ltr;text-align:left}
#status{min-height:20px;font-size:14px;color:#6fe09a;margin-bottom:10px}#status.bad{color:#ff8a80}
</style></head><body><main>
<h1>${html(t.title)}</h1><p>${html(t.hint)}</p>
<div class="row"><button id="copy" disabled>${html(t.copy)}</button><button id="download" class="alt" disabled>${html(t.download)}</button></div>
<div id="status">${html(t.loading)}</div><textarea id="log" readonly spellcheck="false"></textarea></main>
<script>
var T={copied:${js(t.copied)},copyFailed:${js(t.copyFailed)},loadFailed:${js(t.loadFailed)}},text="";
function el(id){return document.getElementById(id)}
function say(m,bad){el("status").textContent=m;el("status").className=bad?"bad":""}
el("copy").addEventListener("click",function(){
  var box=el("log"),ok=false;box.focus();box.select();box.setSelectionRange(0,box.value.length);
  try{ok=document.execCommand("copy")}catch(e){}
  say(ok?T.copied:T.copyFailed,!ok)});
el("download").addEventListener("click",function(){
  var a=document.createElement("a");a.href=URL.createObjectURL(new Blob([text],{type:"text/plain;charset=utf-8"}));
  a.download="carlink-full-log-"+new Date().toISOString().slice(0,19).replace(/[-:T]/g,"")+".txt";
  document.body.appendChild(a);a.click();setTimeout(function(){URL.revokeObjectURL(a.href);a.remove()},1000)});
fetch("report",{cache:"no-store"}).then(function(r){if(!r.ok)throw new Error(r.status);return r.text()}).then(function(b){
  text=b;el("log").value=b;say("",false);el("copy").disabled=false;el("download").disabled=false}).catch(function(){say(T.loadFailed,true)});
</script></body></html>
""".toByteArray(Charsets.UTF_8)
    }
}

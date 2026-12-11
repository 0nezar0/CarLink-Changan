package com.carlink.core.connection

import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import android.util.Xml
import android.view.KeyEvent
import com.carlink.core.connection.aa.AaCommandReceiver
import com.carlink.core.connection.aa.AaProtocol
import com.carlink.core.core.Engine
import com.carlink.core.diagnostics.EventLog
import com.carlink.core.diagnostics.FceKeys
import com.carlink.core.settings.UnifiedSettingsStore
import com.shilapi.xcertplay.CarPlayHostIntegration
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors

/**
 * The wheel's media keys on head units with FCE firmware (Changan CS75 Plus 2023), when the sound goes
 * through CarLink (Settings › Sound, not the car's Bluetooth).
 *
 * The car never hands the wheel keys to Android: its source manager gives them to the active car
 * source, and that is its Bluetooth music (`btaudio`), which sends Next and Previous to the phone over
 * Bluetooth and takes the sound away from CarLink. CarLink hears the same keys through
 * [FceKeys] (2.0.22: Next, Previous, play/pause all arrive there). While a projection is connected:
 *
 * 1. CarLink asks the car's source manager (`fce_misc_service_source_ctrl`) to make a projection
 *    source active, so the car stops giving the keys and the sound to its Bluetooth music. The source
 *    name is read from the car's own source list; a name that is not clearly a projection or app
 *    source is never requested, and without one nothing is requested.
 * 2. At each press it reads the car's active source (`fce_misc_service_source_msg`). The car's own
 *    Bluetooth (music or a call) keeps the key, so one press never skips twice; otherwise CarLink
 *    presses the key in CarPlay or Android Auto.
 * 3. When the projection ends, the source it asked for is released.
 *
 * With the sound through the car's Bluetooth nothing here sends a key or asks for a source.
 */
internal object FceWheelKeys {
    const val TAG = "Keys"
    const val SOURCE_CTRL = "fce_misc_service_source_ctrl"
    const val SOURCE_MSG = "fce_misc_service_source_msg"
    const val CTRL = "com.fce.misc.proxy.source.ISourceCtrl"
    const val MSG = "com.fce.misc.proxy.source.ISourceMsg"
    const val REQUEST_SOURCE = IBinder.FIRST_CALL_TRANSACTION // requestSource(String, boolean)
    const val RELEASE_SOURCE = IBinder.FIRST_CALL_TRANSACTION + 1 // releaseSource(String, boolean)
    const val GET_CURRENT_SOURCE = IBinder.FIRST_CALL_TRANSACTION // getCurrentSource(): String

    /** The car's own sources that keep the wheel keys: its Bluetooth music and Bluetooth calls. */
    val CAR_KEEPS = setOf("btaudio", "btphone")

    /** The car's own player sources (from its music app's SourceID); never asked for. */
    private val CAR_PLAYERS = setOf("btaudio", "btphone", "usb", "hdd", "rear", "avoff")

    /** Source names CarLink may ask for, best first; a name matching none is never requested. */
    private val PROJECTION_NAMES = listOf(
        Regex("(?i)carplay"), Regex("(?i)android.?auto|\\baa\\b"), Regex("(?i)carlife"),
        Regex("(?i)mirror|projection|phonelink|link"), Regex("(?i)third|3rd"), Regex("(?i)^app$|_app\\b|\\bapp_|application"),
    )

    /** The standard key CarLink presses for a car key, or null for a key the car keeps (volume, its Bluetooth key, seek). */
    fun mediaKey(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        KeyEvent.KEYCODE_MEDIA_PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
        KeyEvent.KEYCODE_MEDIA_PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
        else -> null
    }

    /** Whether CarLink presses the key: sound through CarLink, the car's active source known and not its own Bluetooth. */
    fun sendsKey(soundThroughCarLink: Boolean, activeSource: String?): Boolean =
        soundThroughCarLink && !activeSource.isNullOrBlank() && activeSource.trim().lowercase() !in CAR_KEEPS

    /** The source CarLink asks for from the car's source list (each entry's attributes), or null. */
    fun pickSource(entries: List<Map<String, String>>): String? {
        val names = entries.mapNotNull { it["name"]?.trim() }.filter { it.isNotEmpty() && it.lowercase() !in CAR_PLAYERS }
        for (pattern in PROJECTION_NAMES) names.firstOrNull { pattern.containsMatchIn(it) }?.let { return it }
        return null
    }

    /** The `source_id` entries of a car source list (SourceConfigParse's XML), each as its attributes. */
    fun parseSources(input: InputStream): List<Map<String, String>> {
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        val found = mutableListOf<Map<String, String>>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "source_id") continue
            found += (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }
        }
        return found
    }

    /** "name(type,channel,ui=…)" for the log. */
    fun describeSource(entry: Map<String, String>): String {
        val extras = listOfNotNull(entry["type"], entry["channel"], entry["has_ui"]?.let { "ui=$it" }, entry["priority"]?.let { "p=$it" })
        return "${entry["name"] ?: "?"}(${extras.joinToString(",")})"
    }

    private val executor = Executors.newSingleThreadExecutor { Thread(it, "carlink-fce-keys").apply { isDaemon = true } }
    @Volatile private var session: Session? = null

    private class Session(val app: Context, val engine: Engine, val soundThroughCarLink: Boolean) {
        var requested: String? = null
    }

    /** A projection connected. Does nothing where the car has no FCE key service. */
    fun start(context: Context, engine: Engine) {
        val app = context.applicationContext
        val throughCarLink = runCatching { !UnifiedSettingsStore(app).load().soundThroughCarBluetooth }.getOrDefault(false)
        val s = Session(app, engine, throughCarLink)
        session = s
        FceKeys.onKey = { event -> executor.execute { runCatching { onKey(s, event) } } }
        FceKeys.start("$engine")
        executor.execute { runCatching { begin(s) } }
    }

    /** The projection left Connected: stop listening and give the source back. */
    fun stop() {
        val s = session
        session = null
        FceKeys.onKey = null
        FceKeys.stop()
        if (s != null) executor.execute { runCatching { end(s) } }
    }

    private fun begin(s: Session) {
        if (service(SOURCE_MSG) == null) return
        if (!s.soundThroughCarLink) {
            EventLog.add(TAG, "${s.engine}: sound through the car's Bluetooth; the car keeps the wheel keys (source ${currentSource()})")
            return
        }
        val entries = sourceList(s.app)
        val name = pickSource(entries)
        val before = currentSource()
        if (name == null) {
            EventLog.add(TAG, "${s.engine}: no projection source in the car's list; nothing requested (source $before)")
            return
        }
        val result = sourceCall(REQUEST_SOURCE, name)
        if (result == "ok") s.requested = name
        EventLog.add(TAG, "${s.engine}: asked the car for source $name: $result (source $before -> ${currentSource()})")
    }

    private fun end(s: Session) {
        val name = s.requested ?: return
        s.requested = null
        EventLog.add(TAG, "${s.engine}: released source $name: ${sourceCall(RELEASE_SOURCE, name)}")
    }

    private fun onKey(s: Session, event: KeyEvent) {
        if (session !== s || !s.soundThroughCarLink) return
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return
        val key = mediaKey(event.keyCode) ?: return
        val source = currentSource()
        val name = FceKeys.describe(key, event.action, 0, 0).removePrefix("fce key ").substringBefore(' ')
        if (!sendsKey(true, source)) {
            EventLog.add(TAG, "$name left to the car (source $source)")
            return
        }
        val sent = when (s.engine) {
            Engine.CARPLAY -> CarPlayHostIntegration.pressMediaKey(key)
            Engine.ANDROID_AUTO -> {
                s.app.sendBroadcast(Intent(AaProtocol.ACTION_COMMAND).setClass(s.app, AaCommandReceiver::class.java)
                    .putExtra(AaProtocol.EXTRA_COMMAND, AaProtocol.COMMAND_KEY)
                    .putExtra(AaProtocol.EXTRA_KEY_CODE, key))
                true
            }
        }
        EventLog.add(TAG, "$name sent to ${s.engine}: ${if (sent) "ok" else "no session"} (source $source)")
    }

    // ------------------------------------------------------------------ the car's source manager

    private fun service(name: String): IBinder? = runCatching {
        Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, name) as? IBinder
    }.getOrNull()

    /** The car's active source name, or null when it cannot be read. */
    private fun currentSource(): String? {
        val binder = service(SOURCE_MSG) ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MSG)
            binder.transact(GET_CURRENT_SOURCE, data, reply, 0)
            reply.readException()
            reply.readString()
        } catch (_: Exception) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** requestSource / releaseSource with the flag false; "ok" or what the car answered. */
    private fun sourceCall(code: Int, name: String): String {
        val binder = service(SOURCE_CTRL) ?: return "no service"
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(CTRL)
            data.writeString(name)
            data.writeInt(0)
            binder.transact(code, data, reply, 0)
            reply.readException()
            "ok"
        } catch (e: Exception) {
            "refused ${e.javaClass.simpleName}"
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** The car's source list: the first source XML found in its system folders or its source service's app. */
    private fun sourceList(app: Context): List<Map<String, String>> {
        for ((where, open) in sourceFiles(app)) {
            val entries = runCatching { open().use { parseSources(it) } }.getOrDefault(emptyList())
            if (entries.isEmpty()) continue
            EventLog.add(TAG, "car source list $where: " + entries.take(MAX_LOGGED).joinToString(" ") { describeSource(it) } +
                if (entries.size > MAX_LOGGED) " +${entries.size - MAX_LOGGED} more" else "")
            return entries
        }
        EventLog.add(TAG, "car source list not found")
        return emptyList()
    }

    private const val MAX_LOGGED = 40
    private const val SOURCE_SERVICE_PACKAGE = "com.fce.misc.service"
    private val CONFIG_DIRS = listOf("/system/etc", "/vendor/etc", "/product/etc", "/odm/etc", "/oem/etc")

    private fun isSourceXml(name: String) = name.endsWith(".xml", ignoreCase = true) && name.contains("source", ignoreCase = true)

    private fun sourceFiles(app: Context): List<Pair<String, () -> InputStream>> {
        val found = mutableListOf<Pair<String, () -> InputStream>>()
        for (dir in CONFIG_DIRS) {
            val root = File(dir)
            val files = runCatching { root.walkTopDown().maxDepth(2).filter { it.isFile && isSourceXml(it.name) }.toList() }.getOrDefault(emptyList())
            files.forEach { f -> found += f.path to { f.inputStream() } }
        }
        runCatching {
            val assets = app.createPackageContext(SOURCE_SERVICE_PACKAGE, 0).assets
            val top = assets.list("").orEmpty().toList()
            val paths = top.filter { isSourceXml(it) } +
                top.filter { !it.contains('.') }.flatMap { d -> runCatching { assets.list(d).orEmpty().filter { isSourceXml(it) }.map { "$d/$it" } }.getOrDefault(emptyList()) }
            paths.forEach { p -> found += "$SOURCE_SERVICE_PACKAGE:$p" to { assets.open(p) } }
        }
        return found
    }
}

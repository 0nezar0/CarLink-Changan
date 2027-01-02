package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Process
import android.util.AtomicFile
import com.carlink.core.connection.SharedOwner
import com.carlink.core.core.PhoneKind
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale

/**
 * The driver's confirmation is the only proof of an Android-mode AI Box. Google's USB IDs
 * are shared with real phones; a support switch, a guessed Home label and a USB ID never prove it.
 * A decision belongs to the readable descriptor fingerprint, not to a later attachment.
 */
object AiBoxIdentityConfirmation {
    private const val PREFS = "carlink_aibox_aa"
    private const val BOXES = "remembered_box_hashes"
    private const val PHONES = "remembered_phone_hashes"
    private val _pending = MutableStateFlow<PendingPrompt?>(null)
    val pendingPrompt: StateFlow<PendingPrompt?> = _pending.asStateFlow()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    internal data class DeviceKey(val descriptor: String, val attachment: String)
    // No raw device name or serial in a UI model, diagnostics, or persisted choices.
    class PendingPrompt internal constructor(internal val key: DeviceKey)
    private var dismissed: DeviceKey? = null

    internal fun fingerprint(serial: String?, manufacturer: String?, product: String?): String? {
        val s = serial?.trim().orEmpty()
        if (s.isEmpty()) return null
        // Exact 10222 / 10229 legacy fingerprint payload; do not change on migration.
        return digest("$s|${manufacturer?.trim().orEmpty()}|${product?.trim().orEmpty()}")
    }

    private fun digest(raw: String): String = MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(Locale.US, it) }

    internal fun candidate(vid: Int, pid: Int): Boolean =
        vid == 0x18d1 && (pid == 0x4ee1 || pid == 0x2d00 || pid == 0x2d01)

    private fun store(context: Context): IdentityChoiceStore {
        val app = context.applicationContext
        return IdentityChoiceStore(File(app.filesDir, "aibox_identity_choices")) {
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            IdentityChoices(p.getStringSet(BOXES, emptySet()).orEmpty().toSet(),
                p.getStringSet(PHONES, emptySet()).orEmpty().toSet())
        }
    }

    private fun manager(context: Context): UsbManager? = context.getSystemService(UsbManager::class.java)

    private fun androidCandidate(context: Context, d: UsbDevice): Boolean =
        candidate(d.vendorId, d.productId) && AiBoxUsbTrace.classify(context, d) != PhoneKind.IPHONE

    private fun couldBeAndroid(context: Context, d: UsbDevice): Boolean =
        androidCandidate(context, d) || AiBoxUsbTrace.classify(context, d) == PhoneKind.ANDROID

    private fun key(manager: UsbManager, d: UsbDevice): DeviceKey? = runCatching {
        if (!manager.hasPermission(d)) return@runCatching null
        // Missing manufacturer/product alone was allowed by the legacy hash; require a nonblank
        // serial and at least one descriptive field for new decisions to avoid generic identities.
        val manufacturer = d.manufacturerName
        val product = d.productName
        if (manufacturer.isNullOrBlank() && product.isNullOrBlank()) return@runCatching null
        val hash = fingerprint(d.serialNumber, manufacturer, product) ?: return@runCatching null
        DeviceKey(hash, digest("${d.deviceName}|${d.deviceId}|${d.vendorId}|${d.productId}"))
    }.getOrNull()

    /** The selected attachment, if still current, or the one actual Android USB candidate.
     * An explicit stale attachment never falls back to another plugged-in phone. */
    private fun selectedKey(context: Context, attached: UsbDevice?): DeviceKey? = runCatching {
        if (!AiBoxVideoProfile.aiBoxEnabled(context)) return@runCatching null
        val usb = manager(context) ?: return@runCatching null
        val current = usb.deviceList.values.toList()
        val selected = if (attached != null) {
            // Compare both the bus handle and the descriptor. A replacement must not inherit proof.
            val live = current.singleOrNull { it.deviceName == attached.deviceName && it.deviceId == attached.deviceId &&
                it.vendorId == attached.vendorId && it.productId == attached.productId } ?: return@runCatching null
            val actual = key(usb, live) ?: return@runCatching null
            if (actual != key(usb, attached)) return@runCatching null
            live
        } else current.filter { couldBeAndroid(context, it) }.singleOrNull() ?: return@runCatching null
        if (!androidCandidate(context, selected)) return@runCatching null
        val selectedKey = key(usb, selected) ?: return@runCatching null
        // Fail closed on a second device with the same purported identity, or an unreadable
        // second candidate: we cannot establish that the fingerprint is unique.
        val others = current.filter { it.deviceName != selected.deviceName && androidCandidate(context, it) }
        if (others.any { key(usb, it)?.descriptor?.let { hash -> hash == selectedKey.descriptor } != false }) return@runCatching null
        selectedKey
    }.getOrNull()

    /** Checks a real selected device (also after the USB link opens); no USB permission requests. */
    fun confirmed(context: Context, device: UsbDevice): Boolean =
        confirmedAttached(context, device)

    /** Used at session setup: actual selected attachment, or one unambiguous Android USB candidate. */
    fun confirmedAttached(context: Context, attached: UsbDevice?): Boolean = runCatching {
        val k = selectedKey(context, attached) ?: return@runCatching false
        store(context).read().confirmed(k.descriptor)
    }.getOrDefault(false)

    /** Read-only inventory. An unreadable device stays direct; never wakes or reconnects anything. */
    fun refreshPrompt(context: Context) = refreshPromptFor(context, selectedKey(context, null))

    @Synchronized
    internal fun refreshPromptFor(context: Context, key: DeviceKey?) {
        // A dismissal is only valid until this attachment disappears/changes.
        if (key == null || dismissed != key) dismissed = null
        val remembered = runCatching { store(context).read() }.getOrNull()
        if (key == null || remembered == null || remembered.known(key.descriptor) || dismissed == key) {
            _pending.value = null
        } else if (_pending.value?.key != key) {
            _pending.value = PendingPrompt(key)
        }
    }

    /** Re-check the actual, unique attachment when the answer is tapped. Never remember a stale prompt. */
    fun answerPrompt(context: Context, prompt: PendingPrompt, isBox: Boolean): Boolean =
        answerPromptFor(context, prompt, selectedKey(context, null), isBox)

    @Synchronized
    internal fun answerPromptFor(context: Context, prompt: PendingPrompt, now: DeviceKey?, isBox: Boolean): Boolean {
        if (_pending.value !== prompt) return false
        _pending.value = null
        if (now == null || now != prompt.key) return false
        val stored = runCatching { store(context).remember(now.descriptor, isBox) }.isSuccess
        dismissed = now
        if (stored) _revision.value += 1
        return stored
    }

    /** Back leaves the current device direct and does not ask again until it is detached. */
    @Synchronized fun dismissPrompt(prompt: PendingPrompt) {
        if (_pending.value !== prompt) return
        dismissed = prompt.key
        _pending.value = null
    }

    fun rememberedCount(context: Context): Int = runCatching { store(context).read().count }.getOrDefault(0)

    /** Forget both choices, including legacy storage, so they cannot be resurrected on upgrade. */
    @Synchronized fun forgetRemembered(context: Context) {
        runCatching { store(context).forget() }.onSuccess {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(BOXES).remove(PHONES).commit()
            // Same legacy forget scope as 10229; this baseline has no iPhone identity classifier.
            context.applicationContext.getSharedPreferences("carlink_aibox_iphone", Context.MODE_PRIVATE)
                .edit().remove("box_hashes").commit()
            dismissed = selectedKey(context, null)
            _pending.value = null
            _revision.value += 1
        }
    }

    private fun activeFile(context: Context) = IdentityAtomicFile(File(context.filesDir, "aibox_identity_active"))
    private fun ownerKey(token: String) = digest(token)

    /** :aa process only: records the actual confirmed USB accessory once its transport is live.
     * A marker is bound to the current SharedOwner session and engine process. No raw USB identifiers.
     */
    fun publishActive(context: Context, device: UsbDevice?, diagnosticSession: Int?) {
        runCatching {
            val file = activeFile(context)
            val k = device?.let { selectedKey(context, it) }
            val owner = SharedOwner.get(context).read()
            if (k == null || !store(context).read().confirmed(k.descriptor) ||
                owner.engine != "ANDROID_AUTO" || owner.transport != "USB" || owner.token.isEmpty() ||
                owner.session <= 0 || owner.session != diagnosticSession || !owner.phase.running) {
                file.write("")
            } else {
                file.write(listOf(owner.session.toString(), ownerKey(owner.token), Process.myPid().toString(),
                    k.descriptor, k.attachment).joinToString("\n"))
            }
            // Only on engine state transitions, wake the main overlay after the record is written.
            context.contentResolver.notifyChange(SharedOwner.uri(context), null, false)
        }
    }

    /** The real currently active confirmed USB AA link; false for stale owners, direct/other
     * transports, a replaced USB device, Forget, or a failed identity read. */
    fun active(context: Context): Boolean = runCatching {
        val marker = activeFile(context).read()?.lines() ?: return@runCatching false
        if (marker.size != 5) return@runCatching false
        val owners = SharedOwner.get(context)
        val r = owners.read()
        if (r.session.toString() != marker[0] || r.token.isEmpty() || ownerKey(r.token) != marker[1] ||
            r.enginePid.toString() != marker[2] || r.engine != "ANDROID_AUTO" || r.transport != "USB" ||
            !r.phase.running || !owners.linkLive(r)) return@runCatching false
        val usb = manager(context) ?: return@runCatching false
        val actual = usb.deviceList.values.filter { androidCandidate(context, it) }.singleOrNull { d -> key(usb, d)?.let {
            k -> k.descriptor == marker[3] && k.attachment == marker[4]
        } == true } ?: return@runCatching false
        confirmed(context, actual)
    }.getOrDefault(false)
}

internal data class IdentityChoices(val boxes: Set<String> = emptySet(), val phones: Set<String> = emptySet()) {
    val count: Int get() = (boxes + phones).size
    fun confirmed(hash: String) = hash in boxes && hash !in phones
    fun known(hash: String) = hash in boxes || hash in phones
    fun withChoice(hash: String, asBox: Boolean) =
        if (asBox) IdentityChoices(boxes + hash, phones - hash) else IdentityChoices(boxes - hash, phones + hash)
}

/** One atomic file with an independent kernel lock. Fresh reads from both app processes;
 * readers cannot recover an AtomicFile backup while another process is writing it.
 */
internal class IdentityAtomicFile(private val path: File) {
    companion object { private val LOCK = Any() }
    private val file = AtomicFile(path)
    private inline fun <T> locked(block: () -> T): T = synchronized(LOCK) {
        path.parentFile?.mkdirs()
        RandomAccessFile(File(path.path + ".lock"), "rw").use { raf ->
            val lock = raf.channel.lock()
            try { block() } finally { lock.release() }
        }
    }

    private fun readLocked(): String? {
        if (!path.exists() && !File(path.path + ".bak").exists() && !File(path.path + ".new").exists()) return null
        return file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun writeLocked(text: String) {
        val stream = file.startWrite()
        try {
            stream.write(text.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun read(): String? = locked { readLocked() }
    fun write(text: String) = locked { writeLocked(text) }
    fun update(change: (String?) -> String): String = locked {
        val old = readLocked()
        val next = change(old)
        if (old != next) writeLocked(next)
        next
    }
}

/** The empty authoritative file is deliberately kept on Forget; never re-import old preferences. */
internal class IdentityChoiceStore(path: File, private val legacy: () -> IdentityChoices) {
    private val file = IdentityAtomicFile(path)
    private val valid = Regex("[0-9a-f]{64}")
    private fun sanitize(value: IdentityChoices) =
        IdentityChoices(value.boxes.filter { valid.matches(it) }.toSet(), value.phones.filter { valid.matches(it) }.toSet())

    private fun decode(text: String): IdentityChoices {
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        require(lines.firstOrNull() == "1") { "Invalid AI Box identity store" }
        val boxes = mutableSetOf<String>(); val phones = mutableSetOf<String>()
        for (line in lines.drop(1)) {
            val hash = line.drop(2)
            require(valid.matches(hash))
            when {
                line.startsWith("B ") -> boxes += hash
                line.startsWith("P ") -> phones += hash
                else -> error("Invalid AI Box identity store")
            }
        }
        return IdentityChoices(boxes, phones)
    }

    private fun encode(value: IdentityChoices): String =
        (listOf("1") + value.boxes.sorted().map { "B $it" } + value.phones.sorted().map { "P $it" }).joinToString("\n", postfix = "\n")

    private fun migration(old: String?) = old?.let(::decode) ?: sanitize(legacy())
    fun read(): IdentityChoices = decode(file.update { old -> encode(migration(old)) })
    fun remember(hash: String, asBox: Boolean) {
        require(valid.matches(hash))
        file.update { old -> encode(migration(old).withChoice(hash, asBox)) }
    }
    fun forget() { file.write(encode(IdentityChoices())) }
}

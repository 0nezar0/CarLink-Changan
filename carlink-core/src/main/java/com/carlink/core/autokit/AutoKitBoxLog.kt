package com.carlink.core.autokit

import android.content.Context
import com.carlink.core.diagnostics.LogMasking
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * CarLink 10183 (owner's request, diagnostic): the AutoKit box's own log. The iPhone drops at
 * phase 13 with no reason in CarLink's log; the maker's app turns the box's log on with message
 * 136 value 1 and asks for it with 136 value 2, and the box sends it as a file (message 153).
 * Kept in this app's private files, the newest [MAX_BYTES], addresses masked as it is saved; the
 * connection log export masks it again (passwords, saved network names) like every section.
 */
object AutoKitBoxLog {
    const val TYPE_DEBUG = 0x88
    const val DEBUG_ON = 1
    const val DEBUG_SEND = 2
    const val MAX_BYTES = 512 * 1024
    private const val FILE = "autokit-box-log.txt"

    class BoxFile(val name: String, val content: ByteArray)

    /** A file the box sends: name length (with its NUL), name, content length, content; null if malformed. */
    fun parseFile(payload: ByteArray): BoxFile? = runCatching {
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val nameLen = b.getInt(0)
        if (nameLen <= 0 || 4 + nameLen + 4 > payload.size) return null
        val name = String(payload, 4, nameLen, Charsets.ISO_8859_1).trimEnd('\u0000')
        val contentLen = b.getInt(4 + nameLen)
        val start = 8 + nameLen
        if (contentLen < 0 || start + contentLen > payload.size) return null
        BoxFile(name, payload.copyOfRange(start, start + contentLen))
    }.getOrNull()

    /** Only the file's base name, for CarLink's log. */
    fun baseName(name: String): String = name.substringAfterLast('/').filter { it.isLetterOrDigit() || it in "._-" }.take(40)

    fun isLog(name: String): Boolean = baseName(name).lowercase().contains("log")

    /** The text kept: each line masked ([LogMasking]: Bluetooth and Wi-Fi addresses), the newest [maxBytes]. */
    fun masked(content: ByteArray, maxBytes: Int = MAX_BYTES): String {
        val text = String(content, Charsets.UTF_8).replace('\u0000', ' ')
        val lines = text.lineSequence().map { LogMasking.mask(it) }.toList()
        val out = ArrayDeque<String>()
        var size = 0
        for (line in lines.asReversed()) {
            if (size + line.length + 1 > maxBytes) break
            out.addFirst(line); size += line.length + 1
        }
        return out.joinToString("\n")
    }

    fun file(context: Context): File = File(context.filesDir, FILE)

    /** Saves the box's log file with a header line; replaces the one before. */
    fun save(context: Context, name: String, content: ByteArray, savedAt: String) {
        runCatching {
            file(context).writeText("box file ${baseName(name)} ${content.size} bytes, received $savedAt\n" + masked(content) + "\n")
        }
    }

    fun read(context: Context): String? = runCatching { file(context).takeIf { it.isFile }?.readText() }.getOrNull()
}

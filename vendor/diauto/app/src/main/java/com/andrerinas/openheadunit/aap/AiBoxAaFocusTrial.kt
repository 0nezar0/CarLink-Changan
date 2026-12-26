package com.andrerinas.openheadunit.aap

import android.content.Context
import java.io.File

/** CarLink: explicit, expiring, single-use opt-in. Never infer a box from Google's USB IDs. */
object AiBoxAaFocusTrial {
    private const val WINDOW_MS = 120_000L
    private fun marker(context: Context) = File(context.cacheDir, "aibox-aa-focus-trial")
    private fun valid(file: File): Boolean =
        file.isFile && System.currentTimeMillis() - file.lastModified() in 0..WINDOW_MS

    /** true = armed, false = cancelled, null = failed. */
    @Synchronized
    fun toggle(context: Context): Boolean? = runCatching {
        val file = marker(context)
        if (valid(file)) {
            if (file.delete()) false else null
        } else {
            if (file.exists() && !file.delete()) null
            else if (file.createNewFile()) true else null
        }
    }.getOrNull()

    /** Only called by the wired AA transport owner. Successful deletion is the claim. */
    @Synchronized
    internal fun consume(context: Context): Boolean = runCatching {
        val file = marker(context)
        val armed = valid(file)
        val removed = file.delete()
        armed && removed
    }.getOrDefault(false)
}

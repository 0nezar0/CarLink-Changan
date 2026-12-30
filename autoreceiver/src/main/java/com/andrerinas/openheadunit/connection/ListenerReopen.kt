package com.andrerinas.openheadunit.connection

import kotlinx.coroutines.delay

/** CarLink: serves a listener and opens it again when it dies by itself, a few times in a row at most. */
internal object ListenerReopen {
    const val MAX_ATTEMPTS = 4
    private const val DELAY_MILLIS = 2_000L
    /** A listener that stayed up this long worked; its loss later is a new one. */
    private const val WORKED_MILLIS = 30_000L

    suspend fun serve(
        wanted: () -> Boolean,
        onReopen: (Int) -> Unit,
        now: () -> Long = { System.nanoTime() / 1_000_000 },
        pause: suspend (Long) -> Unit = { delay(it) },
        listen: suspend () -> Unit,
    ) {
        var attempts = 0
        while (true) {
            val openedAt = now()
            listen()
            if (now() - openedAt >= WORKED_MILLIS) attempts = 0
            if (!wanted() || attempts >= MAX_ATTEMPTS) return
            pause(DELAY_MILLIS)
            if (!wanted()) return
            onReopen(++attempts)
        }
    }
}

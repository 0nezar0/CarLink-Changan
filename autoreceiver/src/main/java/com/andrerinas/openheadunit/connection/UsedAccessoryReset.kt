package com.andrerinas.openheadunit.connection

import android.hardware.usb.UsbDevice
import kotlinx.coroutines.delay

/**
 * CarLink: a phone or AI Box left in accessory mode by an ended session goes on with that session's stream,
 * so the next handshake reads old bytes and fails until it is unplugged (car log 2026-12-31). A port reset is
 * that unplugging. The waits are the official app's (AaCommandHandler.reswitchStaleAccessory).
 */
internal class UsedAccessoryReset(
    private val attached: () -> List<UsbDevice>,
    private val isAccessory: (UsbDevice) -> Boolean,
    private val reset: suspend (UsbDevice) -> Boolean,
) {
    /** Resets [used] and returns the phone as it came back, in either mode; null when it stayed away. */
    suspend fun free(used: UsbDevice): UsbDevice? {
        val others = attached().map { it.deviceName }.toSet() - used.deviceName
        fun phones() = attached().filter { it.deviceName !in others }
        fun plain() = phones().firstOrNull { !isAccessory(it) }
        for (attempt in 1..TRIES) { // the ended session can still hold the port
            if (reset(phones().firstOrNull() ?: break)) break
            delay(RETRY_MILLIS)
        }
        // Even a reset that reported a failure can have sent the phone off the bus.
        waitUntil(RETURN_MILLIS) { plain() != null }
        if (phones().isEmpty()) waitUntil(REATTACH_MILLIS) { phones().isNotEmpty() }
        return plain() ?: phones().firstOrNull()
    }

    /** The accessory a switched phone comes back as; null when it stayed away. */
    suspend fun awaitAccessory(): UsbDevice? {
        waitUntil(REATTACH_MILLIS) { attached().any(isAccessory) }
        return attached().firstOrNull(isAccessory)
    }

    private suspend fun waitUntil(millis: Long, condition: () -> Boolean) {
        var waited = 0L
        while (!condition() && waited < millis) {
            delay(POLL_MILLIS)
            waited += POLL_MILLIS
        }
    }

    private companion object {
        const val TRIES = 4
        const val RETRY_MILLIS = 250L
        const val POLL_MILLIS = 100L
        const val RETURN_MILLIS = 2_000L
        const val REATTACH_MILLIS = 10_000L
    }
}

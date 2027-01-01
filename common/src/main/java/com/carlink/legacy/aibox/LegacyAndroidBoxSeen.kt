package com.carlink.legacy.aibox

import android.content.Context
import android.hardware.usb.UsbManager
import android.os.SystemClock

/**
 * Tells an AI Box in Android (Android Auto) mode from an ordinary Android phone, without a serial number,
 * so it works on Android 4.4 (API 19). Ported from modern CarLink's `AndroidBoxSeen`.
 *
 * An AI Box first enumerates with Google's `0x18d1:0x4ee1` identity, then re-enumerates in accessory mode
 * (`0x2d00`/`0x2d01`) within seconds. A phone goes straight to accessory mode with no `4ee1` before it. So
 * an accessory-mode device counts as the box only when the box's `4ee1` was on the bus just before it.
 * [update] is fed the Google product ids on USB on each scan; it must therefore be called often enough to
 * see the `4ee1` stage, which [scan] does from the connection loop.
 */
object LegacyAndroidBoxSeen {
    private const val BOX = LegacyAiBoxMode.BOX_PRODUCT_ID
    private val ACCESSORY = LegacyAiBoxMode.ACCESSORY_PRODUCT_IDS

    /** The box re-enumerates in accessory mode within this long of its 4ee1 identity. */
    const val FOLLOW_MS = 30_000L

    private var boxSeenAt: Long? = null
    private var accessoryPresent = false
    private var accessoryIsBox = false

    /** [products]: the Google (0x18d1) product ids on USB now. True when an AI Box is among them. */
    @Synchronized fun update(products: Set<Int>, now: Long): Boolean {
        if (BOX in products) boxSeenAt = now
        val accessory = products.any { it in ACCESSORY }
        if (accessory && !accessoryPresent) accessoryIsBox = boxSeenAt?.let { now - it in 0..FOLLOW_MS } == true
        if (!accessory) accessoryIsBox = false
        accessoryPresent = accessory
        return BOX in products || (accessory && accessoryIsBox)
    }

    /**
     * Home's view of the AI Box, as modern CarLink's `androidBoxPlugged`: an AI Box on USB, also after the
     * engine switched it to accessory mode, while AI Box support is on. Display only: the device list is
     * read, nothing is opened or claimed, and the connection path is unchanged. A Pixel phone has the same
     * 4ee1 identity and is shown as the box too while the switch is on (no reliable way to tell them apart
     * before access), as in modern CarLink.
     */
    fun pluggedForHome(context: Context): Boolean = LegacyAiBoxMode.isEnabled(context) && scan(context)

    /** Reads USB now and updates the state. True when an AI Box is plugged in. */
    fun scan(context: Context): Boolean = runCatching {
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val products = usb.deviceList.values.filter { it.vendorId == LegacyAiBoxMode.GOOGLE_VENDOR_ID }
            .map { it.productId }.toSet()
        update(products, SystemClock.elapsedRealtime())
    }.getOrDefault(false)

    @Synchronized internal fun resetForTest() {
        boxSeenAt = null
        accessoryPresent = false
        accessoryIsBox = false
    }
}

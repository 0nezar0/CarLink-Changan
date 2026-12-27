package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.shilapi.xcertplay.airplay.AiBoxVideoProfile

/**
 * Whether the Android Auto USB session now starting is an AI Box in Android mode, so it gets the
 * box's own settings ([com.carlink.core.settings.AiBoxAndroidAutoSettings]).
 *
 * The box first appears as 18d1:4ee1, then switches to accessory mode 18d1:2d00/2d01, which every
 * wired Android Auto phone also uses. So, as Home does (AndroidBoxSeen), an accessory counts as the
 * box when the box's 4ee1 was on USB within [FOLLOW_MS] before it appeared, and stays the box while
 * that accessory stays on USB (a reconnect after a size change included). Only while the driver's
 * AI Box switch is on. A Pixel phone has the same 4ee1 id and counts as the box too.
 * The state is kept in preferences, so it survives the app process restarting mid-session.
 */
object AiBoxAndroidMode {
    const val BOX = 0x4ee1
    val ACCESSORY = setOf(0x2d00, 0x2d01)
    const val FOLLOW_MS = 30_000L
    private const val PREFS = "carlink_aibox_aa"
    private const val KEY_BOX_SEEN = "usb_box_seen_at"
    private const val KEY_ACCESSORY_PRESENT = "usb_accessory_present"
    private const val KEY_ACCESSORY_IS_BOX = "usb_accessory_is_box"
    private const val KEY_EXPLICIT = "usb_explicit_box"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Records the Google (18d1) product ids on USB now. */
    @Synchronized fun update(context: Context, products: Set<Int>, now: Long) {
        val p = prefs(context)
        val accessory = products.any { it in ACCESSORY }
        val wasPresent = p.getBoolean(KEY_ACCESSORY_PRESENT, false)
        val e = p.edit()
        if (BOX in products) e.putLong(KEY_BOX_SEEN, now)
        if (accessory && !wasPresent) {
            val seen = if (p.contains(KEY_BOX_SEEN)) p.getLong(KEY_BOX_SEEN, 0L) else null
            e.putBoolean(KEY_ACCESSORY_IS_BOX, seen != null && now - seen in 0..FOLLOW_MS)
        }
        if (!accessory) {
            e.putBoolean(KEY_ACCESSORY_IS_BOX, false)
            if (!products.contains(BOX)) e.putBoolean(KEY_EXPLICIT, false)
        }
        e.putBoolean(KEY_ACCESSORY_PRESENT, accessory).commit()
    }

    /** Home's box button started the Android-mode box: it is the box whatever USB showed before. */
    fun markExplicit(context: Context) { prefs(context).edit().putBoolean(KEY_EXPLICIT, true).commit() }

    private fun scan(context: Context) {
        val products = runCatching {
            context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
                .filter { it.vendorId == 0x18d1 }.map { it.productId }.toSet()
        }.getOrDefault(emptySet())
        update(context, products, SystemClock.elapsedRealtime())
    }

    /** True when the USB Android Auto device is the AI Box in Android mode. */
    fun isBoxSession(context: Context): Boolean {
        if (!AiBoxVideoProfile.aiBoxEnabled(context)) return false
        scan(context)
        val p = prefs(context)
        val products = runCatching {
            context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
                .filter { it.vendorId == 0x18d1 }.map { it.productId }.toSet()
        }.getOrDefault(emptySet())
        return BOX in products || p.getBoolean(KEY_ACCESSORY_IS_BOX, false) ||
            (p.getBoolean(KEY_EXPLICIT, false) && products.any { it in ACCESSORY })
    }
}

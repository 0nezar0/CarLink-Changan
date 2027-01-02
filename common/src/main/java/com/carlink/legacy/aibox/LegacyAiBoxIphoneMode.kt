package com.carlink.legacy.aibox

import android.content.Context
import android.hardware.usb.UsbManager
import java.util.Locale

/**
 * Classifies a wired CarPlay mode refusal when an AI Box in iPhone mode (05ac) is likely plugged in,
 * so the waiting screen advises switching the box to Android Auto mode instead of blaming an iPhone.
 * Read-only: does not alter the wired CarPlay connection path.
 */
object LegacyAiBoxIphoneMode {
    private val REFUSAL_TOKENS = listOf(
        "carplay usb configuration",
        "re-enumeration timed out",
        "0x51",
        "vendor",
        "role switch",
        "carplay mode",
        "stall",
        "control transfer",
        "refused",
    )

    fun isRefusalMessage(message: String?): Boolean {
        val m = message?.lowercase(Locale.US) ?: return false
        return REFUSAL_TOKENS.any { it in m }
    }

    fun isLikelyBoxRefusal(context: Context, wireless: Boolean, failureMessage: String?): Boolean {
        if (wireless || !LegacyAiBoxMode.isEnabled(context) || !isRefusalMessage(failureMessage)) return false
        if (LegacyAiBoxMode.rememberedCount(context) <= 0) return false
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val apple = runCatching { usb.deviceList.values.filter { it.vendorId == LegacyAiBoxIphoneProbe.APPLE_VID } }.getOrDefault(emptyList())
        return apple.size == 1
    }
}

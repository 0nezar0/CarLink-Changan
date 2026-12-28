package com.shilapi.xcertplay.transport

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IphoneUsbAiBoxIdentityTest {
    @Test fun anIphoneInCarPlayModeIsNotTheAiBox() {
        // A direct iPhone after the CarPlay mode switch exposes USBMUX + NCM + Apple Ethernet too.
        assertFalse(IphoneUsbMatcher.isAiBoxIdentity(IphoneUsbMatcher.APPLE_VENDOR_ID, carPlaySignature = true))
    }

    @Test fun nonAppleHardwareNeedsTheFullCarPlaySignature() {
        assertTrue(IphoneUsbMatcher.isAiBoxIdentity(0x18d1, carPlaySignature = true))
        assertFalse(IphoneUsbMatcher.isAiBoxIdentity(0x18d1, carPlaySignature = false))
    }
}

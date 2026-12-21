package com.carlink.core.autokit

import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10176: a frame is dropped only after waiting longer than one frame for the decoder.
class AutoKitVideoInputWaitTest {
    @Test fun theWaitIsLongerThanOneFrameAt30Fps() {
        val waitUs = AutoKitVideo.INPUT_WAIT_TRIES * AutoKitVideo.INPUT_WAIT_US
        assertTrue(waitUs > 1_000_000L / 30)
        assertTrue(waitUs <= 100_000L) // and short enough not to back the USB reader up
    }
}

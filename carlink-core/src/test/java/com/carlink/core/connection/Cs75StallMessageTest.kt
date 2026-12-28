package com.carlink.core.connection

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import org.junit.Assert.assertEquals
import org.junit.Test

/** The give-up log line for wireless Android Auto on the CS75 names the phone's head unit server. */
class Cs75StallMessageTest {
    @Test fun cs75WirelessAndroidAutoLogLineNamesTheHeadUnitServer() {
        val (reason, detail) = StallPlaybook.failure(Engine.ANDROID_AUTO, Transport.WIRELESS,
            ProgressStage.WAITING_FOR_PHONE, 30_000, cs75AaBluetoothRefused = true)
        assertEquals(FailureReason.PHONE_DID_NOT_ANSWER, reason)
        assertEquals("the phone did not answer in 30 s: this unit connects Android Auto only through the phone's head unit server", detail)
    }

    @Test fun otherScreensCarPlayAndUsbKeepTheBluetoothOrUsbLine() {
        assertEquals("the phone did not answer in 30 s: unlock it and check that its Bluetooth is on",
            StallPlaybook.failure(Engine.ANDROID_AUTO, Transport.WIRELESS, ProgressStage.WAITING_FOR_PHONE, 30_000,
                cs75AaBluetoothRefused = false).second)
        assertEquals("the iPhone did not answer in 30 s: unlock it and check that its Bluetooth is on",
            StallPlaybook.failure(Engine.CARPLAY, Transport.WIRELESS, ProgressStage.WAITING_FOR_PHONE, 30_000,
                cs75AaBluetoothRefused = true).second)
        assertEquals(FailureReason.USB, StallPlaybook.failure(Engine.ANDROID_AUTO, Transport.USB,
            ProgressStage.WAITING_FOR_PHONE, 30_000, cs75AaBluetoothRefused = true).first)
    }
}

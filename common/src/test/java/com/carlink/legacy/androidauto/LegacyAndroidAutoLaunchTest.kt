package com.carlink.legacy.androidauto

import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyAndroidAutoLaunchTest {
    @Test fun usbConnectWithAnAndroidDeviceUsesTheWiredFlow() {
        assertEquals(
            LegacyAndroidAutoLaunch.Route.USB_DEVICE,
            LegacyAndroidAutoLaunch.route(wireless = false, usbAndroidDevice = true),
        )
    }

    @Test fun usbConnectWithoutAnAndroidDeviceArmsWireless() {
        assertEquals(
            LegacyAndroidAutoLaunch.Route.WIRELESS,
            LegacyAndroidAutoLaunch.route(wireless = false, usbAndroidDevice = false),
        )
    }

    @Test fun wirelessConnectAlwaysArmsWireless() {
        assertEquals(
            LegacyAndroidAutoLaunch.Route.WIRELESS,
            LegacyAndroidAutoLaunch.route(wireless = true, usbAndroidDevice = true),
        )
        assertEquals(
            LegacyAndroidAutoLaunch.Route.WIRELESS,
            LegacyAndroidAutoLaunch.route(wireless = true, usbAndroidDevice = false),
        )
    }
}

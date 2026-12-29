package com.carlink.legacy.androidauto

/**
 * Where a manual Android Auto start from the CarLink home goes.
 *
 * The merged DiAuto receiver is the Android Auto engine (the same one the modern CarLink app
 * starts). The self-written [com.shilapi.xcertplay.AndroidAutoActivity] desktop only listens on
 * TCP 5277 for an AARE sender reached through `adb forward`, so it is not a manual start target.
 */
object LegacyAndroidAutoLaunch {
    enum class Route {
        /** A USB Android phone (or Android-mode AI Box) is attached: run the wired AOA flow. */
        USB_DEVICE,
        /** Nothing usable on USB: arm the wireless receiver (Bluetooth + Wi-Fi Direct). */
        WIRELESS,
    }

    /**
     * @param wireless the driver pressed the wireless Connect button.
     * @param usbAndroidDevice true when an attached USB device is an Android phone or AI Box.
     */
    fun route(wireless: Boolean, usbAndroidDevice: Boolean): Route =
        if (!wireless && usbAndroidDevice) Route.USB_DEVICE else Route.WIRELESS
}

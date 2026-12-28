package com.carlink.core.connection

import android.os.Build

object HeadUnitQuirks {
    /**
     * CS75 Plus 2023 field logs from boots 337 and 341: the Android Auto UUID's
     * listeners closed immediately while random-ID listeners stayed open. Working
     * (Build.HARDWARE and Build.BOARD are nullable here: plain JVM unit tests see them as null.)
     * Android Auto sessions used the phone's head unit server, including on the car hotspot.
     */
    fun aaNativeBluetoothRefused(
        sdk: Int = Build.VERSION.SDK_INT,
        hardware: String? = Build.HARDWARE,
        board: String? = Build.BOARD,
    ): Boolean = sdk == 28 && hardware == "sun8iw17p1" && board == "exdroid"
}

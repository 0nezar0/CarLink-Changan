package com.carlink.app.diagnostics

import com.carlink.core.core.Engine
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath

/** Which Connection status tiles have a source, so tiles with none are hidden instead of shown empty. */
object ConnectionStatusTiles {
    data class Visibility(val decodeLatency: Boolean, val audio: Boolean, val wifi: Boolean)

    fun visibility(engine: Engine?, transport: Transport?, wirelessPath: WirelessPath?): Visibility {
        // Android Auto publishes no audio figures and no decode time.
        val androidAuto = engine == Engine.ANDROID_AUTO
        return Visibility(
            decodeLatency = !androidAuto,
            audio = !androidAuto,
            // On the car hotspot this screen is the access point, not a Wi-Fi client.
            wifi = transport == Transport.WIRELESS && wirelessPath != WirelessPath.CAR_HOTSPOT,
        )
    }

    /** A snapshot older than 3 s means the picture is in the background: rates show "stopped", not old numbers. */
    fun ratesStopped(staleReadingAgeMs: Long?): Boolean = staleReadingAgeMs != null
}

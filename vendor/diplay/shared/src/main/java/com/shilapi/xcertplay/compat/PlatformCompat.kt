package com.shilapi.xcertplay.compat

import android.location.LocationManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build

/** Releases the channel on API 27+. Earlier releases have no close call and free it when collected. */
fun WifiP2pManager.Channel.closeCompat(owner: String? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        if (owner == null) close() else {
            try { close() } catch (e: Throwable) {
                P2pChannelTrace.sink?.invoke("close", owner, this, false)
                throw e
            }
            P2pChannelTrace.sink?.invoke("close", owner, this, true)
        }
    }
}

// CarLink: no observer in standalone DiPlay. The host shares its count across modules.
object P2pChannelTrace {
    @Volatile var sink: ((String, String, Any?, Boolean) -> Unit)? = null

    fun <T> open(owner: String, block: () -> T): T {
        val channel = try { block() } catch (e: Throwable) {
            sink?.invoke("open", owner, null, false)
            throw e
        }
        sink?.invoke("open", owner, channel, channel != null)
        return channel
    }
}

/** [LocationManager.isLocationEnabled] needs API 28; before that a location provider must be on. */
fun LocationManager.isLocationEnabledCompat(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        isLocationEnabled
    } else {
        isProviderEnabled(LocationManager.GPS_PROVIDER) || isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

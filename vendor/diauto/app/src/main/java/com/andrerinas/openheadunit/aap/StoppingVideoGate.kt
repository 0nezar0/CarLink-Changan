package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.aap.protocol.Channel

/**
 * CarLink: once a session starts stopping, its video is refused.
 *
 * The phone keeps streaming until the byebye lands. A frame read in that window reached AapVideo
 * after the stop had already stopped the decoder, and a new one was built for it (H.265 on the
 * Allwinner unit, ~200 ms of codec setup) only to be stopped again by doDisconnect (car log
 * 2026-12-15 22:21:00: "AapTransport stopping and sending byebye" at .403, "Decoder stopped:
 * AapService.onDisconnect" at .502, "Building a H265 decoder" at .504, quit at .556).
 *
 * Only the main and dashboard video channels: control (the byebye answer), audio and the rest still
 * pass, so the stop itself runs as before. A refused message is consumed, not passed to control.
 */
internal object StoppingVideoGate {
    fun refuses(stopping: Boolean, channel: Int): Boolean =
        stopping && (channel == Channel.ID_VID || channel == Channel.ID_CLUSTER_VID)
}

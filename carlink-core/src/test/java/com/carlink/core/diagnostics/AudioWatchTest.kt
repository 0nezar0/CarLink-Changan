package com.carlink.core.diagnostics

import android.media.AudioAttributes
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioWatchTest {
    private fun player(usage: Int) = AudioWatch.Player(usage, AudioAttributes.CONTENT_TYPE_MUSIC)

    @Test fun nothingPlayingSaysSo() {
        assertEquals("playing: nothing", AudioWatch.describe(emptyList()))
    }

    // CarLink's CarPlay audio and the car's own Bluetooth music both playing media: the moment a Next would show.
    @Test fun playersAreCountedByWhatTheyPlayInAFixedOrder() {
        assertEquals("playing: media x2, navigation x1",
            AudioWatch.describe(listOf(player(AudioAttributes.USAGE_MEDIA), player(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE),
                player(AudioAttributes.USAGE_MEDIA))))
        assertEquals(AudioWatch.describe(listOf(player(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE), player(AudioAttributes.USAGE_MEDIA))),
            AudioWatch.describe(listOf(player(AudioAttributes.USAGE_MEDIA), player(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE))))
    }

    @Test fun anUnknownUsageKeepsItsNumber() {
        assertEquals("usage999", AudioWatch.usageName(999))
    }

    @Test fun aBluetoothBroadcastNamesProfileEventAndStates() {
        assertEquals("bluetooth a2dp-sink playing-state-changed state=10 from=11",
            AudioWatch.describeBluetooth("android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED", 10, 11))
        assertEquals("bluetooth avrcp track-event",
            AudioWatch.describeBluetooth("android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT", null, null))
    }
}

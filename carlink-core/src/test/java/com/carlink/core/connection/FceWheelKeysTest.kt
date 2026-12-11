package com.carlink.core.connection

import android.app.Application
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class FceWheelKeysTest {
    @Test fun onlyMediaKeysAreSentOn() {
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_HEADSETHOOK))
        // Volume, seek and the car's own Bluetooth key (1043 on the CS75 Plus) stay with the car.
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
        assertNull(FceWheelKeys.mediaKey(1043))
    }

    @Test fun theCarsBluetoothKeepsTheKeySoAPressNeverSkipsTwice() {
        assertFalse(FceWheelKeys.sendsKey(true, "btaudio"))
        assertFalse(FceWheelKeys.sendsKey(true, " BTAUDIO "))
        assertFalse(FceWheelKeys.sendsKey(true, "btphone"))
    }

    @Test fun anUnknownSourceOrSoundThroughBluetoothSendsNothing() {
        assertFalse(FceWheelKeys.sendsKey(true, null))
        assertFalse(FceWheelKeys.sendsKey(true, ""))
        assertFalse(FceWheelKeys.sendsKey(false, "avoff"))
        assertFalse(FceWheelKeys.sendsKey(false, "carplay"))
    }

    @Test fun anotherSourceWithSoundThroughCarLinkSendsTheKey() {
        assertTrue(FceWheelKeys.sendsKey(true, "avoff"))
        assertTrue(FceWheelKeys.sendsKey(true, "carplay"))
    }

    @Test fun aProjectionSourceIsPickedAndTheCarsPlayersNever() {
        val list = listOf("btaudio", "usb", "radio", "carlife", "carplay", "avoff").map { mapOf("name" to it) }
        assertEquals("carplay", FceWheelKeys.pickSource(list))
        assertEquals("carlife", FceWheelKeys.pickSource(list.filter { it["name"] != "carplay" }))
        assertNull(FceWheelKeys.pickSource(listOf("btaudio", "btphone", "usb", "hdd", "rear", "avoff", "radio", "navi").map { mapOf("name" to it) }))
        assertNull(FceWheelKeys.pickSource(emptyList()))
    }

    @Test fun theSourceListIsReadFromTheCarsXml() {
        val xml = """
            <source>
              <channel name="media"/>
              <source_id name="radio" type="normal" channel="media" has_ui="true" priority="3"/>
              <source_id name="carplay" type="normal" channel="media" has_ui="false"/>
            </source>
        """.trimIndent()
        val entries = FceWheelKeys.parseSources(xml.byteInputStream())
        assertEquals(listOf("radio", "carplay"), entries.map { it["name"] })
        assertEquals("radio(normal,media,ui=true,p=3)", FceWheelKeys.describeSource(entries[0]))
        assertEquals("carplay", FceWheelKeys.pickSource(entries))
    }
}

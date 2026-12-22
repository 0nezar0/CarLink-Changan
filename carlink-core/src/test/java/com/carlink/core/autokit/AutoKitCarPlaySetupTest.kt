package com.carlink.core.autokit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

// CarLink 10182: the box's CarPlay setup as the maker's app sends it.
class AutoKitCarPlaySetupTest {
    private fun frame(bytes: ByteArray) =
        (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame

    private fun file(bytes: ByteArray): Pair<String, String> {
        val f = frame(bytes)
        assertEquals(CarPlayBoxMessages.TYPE_SEND_FILE, f.type)
        val b = ByteBuffer.wrap(f.payload).order(ByteOrder.LITTLE_ENDIAN)
        val name = ByteArray(b.int).also { b.get(it) }
        val content = ByteArray(b.int).also { b.get(it) }
        return String(name, Charsets.UTF_8).trimEnd('\u0000') to String(content, Charsets.UTF_8)
    }

    @Test fun airplayConfKeepsTheBoxName() {
        assertEquals("/etc/airplay.conf" to
            "oemIconVisible = 1\nname = Box 1234\nmodel = Magic-Car-Link-1.00\noemIconPath = /etc/oem_icon.png\n",
            file(CarPlayBoxMessages.airplayConf("Box 1234")))
    }

    @Test fun airplayConfBeforeTheBoxNameUsesTheMakersDefault() {
        assertEquals("name = Auto Box", file(CarPlayBoxMessages.airplayConf(null)).second.lines()[1])
        assertEquals("name = Auto Box", file(CarPlayBoxMessages.airplayConf("a\nb")).second.lines()[1])
    }

    @Test fun logoAndMakerInfo() {
        val logo = frame(CarPlayBoxMessages.carPlayLogo(1))
        assertEquals(0x09, logo.type)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), logo.payload)
        val maker = frame(CarPlayBoxMessages.manufacturerInfo(0, 0))
        assertEquals(0x14, maker.type)
        assertArrayEquals(ByteArray(8), maker.payload)
    }

    @Test fun makersDefaults() {
        assertEquals("/tmp/night_mode", file(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO)).first)
        val n = frame(CarPlayBoxMessages.sendFileInt("/tmp/night_mode", CarPlayBoxMessages.NIGHT_MODE_AUTO)).payload
        assertArrayEquals(byteArrayOf(2, 0, 0, 0), n.copyOfRange(n.size - 4, n.size))
        assertArrayEquals(byteArrayOf(25, 0, 0, 0), frame(CarPlayBoxMessages.command(CarPlayBoxMessages.CMD_WIFI_5G)).payload)
    }
}

package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

// CarLink 10185: the CarPlay view and safe area files, the whole open size.
class AutoKitViewAreaTest {
    private fun file(bytes: ByteArray): Pair<String, List<Int>> {
        val f = (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame
        assertEquals(CarPlayBoxMessages.TYPE_SEND_FILE, f.type)
        val b = ByteBuffer.wrap(f.payload).order(ByteOrder.LITTLE_ENDIAN)
        val name = ByteArray(b.int).also { b.get(it) }
        val n = b.int / 4
        return String(name, Charsets.UTF_8).trimEnd('\u0000') to List(n) { b.int }
    }

    @Test fun viewAreaIsTheWholeScreen() {
        assertEquals("/etc/RiddleBoxData/HU_VIEWAREA_INFO" to listOf(1920, 720, 1920, 720, 0, 0),
            file(CarPlayBoxMessages.viewArea(1920, 720)))
    }

    @Test fun safeAreaIsTheWholeViewAndDrawsNothingOutside() {
        assertEquals("/etc/RiddleBoxData/HU_SAFEAREA_INFO" to listOf(1920, 720, 0, 0, 0),
            file(CarPlayBoxMessages.safeArea(1920, 720)))
    }
}

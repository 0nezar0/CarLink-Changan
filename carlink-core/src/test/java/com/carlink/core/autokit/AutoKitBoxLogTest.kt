package com.carlink.core.autokit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// CarLink 10183: the box's own log (message 136 on/send, message 153 file), diagnostic only.
class AutoKitBoxLogTest {
    private fun payload(bytes: ByteArray) =
        (CarPlayBoxFrameCodec.Decoder().feed(bytes, 0, bytes.size).single() as CarPlayBoxFrameCodec.Decoded.Message).frame

    @Test fun readsAFileTheBoxSends() {
        val sent = payload(CarPlayBoxMessages.sendFile("/tmp/userspace.log", "line one\nline two".toByteArray()))
        val file = AutoKitBoxLog.parseFile(sent.payload)!!
        assertEquals("/tmp/userspace.log", file.name)
        assertEquals("line one\nline two", String(file.content))
        assertEquals("userspace.log", AutoKitBoxLog.baseName(file.name))
        assertTrue(AutoKitBoxLog.isLog(file.name))
        assertFalse(AutoKitBoxLog.isLog("/etc/box.apk"))
    }

    @Test fun malformedFilesAreRefused() {
        assertNull(AutoKitBoxLog.parseFile(ByteArray(3)))
        assertNull(AutoKitBoxLog.parseFile(byteArrayOf(100, 0, 0, 0, 1, 2)))
    }

    @Test fun addressesAreMaskedAndTheNewestKept() {
        val text = "old line\nphone 12:34:56:78:9A:BC connected\nnew line"
        val kept = AutoKitBoxLog.masked(text.toByteArray())
        assertFalse(kept.contains("12:34:56:78:9A:BC"))
        assertTrue(kept.endsWith("new line"))
        assertEquals("new line", AutoKitBoxLog.masked(text.toByteArray(), maxBytes = 10))
    }

    @Test fun debugMessageAsTheMakersApp() {
        val f = payload(CarPlayBoxMessages.boxDebug(AutoKitBoxLog.DEBUG_SEND))
        assertEquals(136, f.type)
        assertArrayEquals(byteArrayOf(2, 0, 0, 0), f.payload)
    }
}

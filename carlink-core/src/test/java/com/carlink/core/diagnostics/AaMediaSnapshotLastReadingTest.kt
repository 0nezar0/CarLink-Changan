package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Diagnostics keeps the last Android Auto snapshot of the current connection, with its age. */
class AaMediaSnapshotLastReadingTest {
    private val counters = MediaLinkCounters(width = 1920, height = 1080, configuredFps = 60, codec = "H264",
        decoderName = "OMX.allwinner.video.decoder.avc", received = 120, dropped = 2, late = 1, atNanos = 5_000_000_000L)

    private fun written(atWallMs: Long): File {
        val file = File(Files.createTempDirectory("snap").toFile(), "snap.properties")
        AaMediaSnapshotStore.write(file, counters)
        file.setLastModified(atWallMs)
        return file
    }

    @Test fun freshReadingIsReturnedWithoutTheStaleMark() {
        val last = AaMediaSnapshotStore.readLast(written(1_000_000L), connectedSinceMs = 100_000L,
            nowNanos = 6_000_000_000L, nowElapsedMs = 200_000L, nowWallMs = 1_000_500L)!!
        assertEquals(counters, last.counters)
        assertEquals(1000L, last.ageMs)
        assertFalse(last.stale)
    }

    @Test fun readingTwentySecondsOldFromThisConnectionIsReturnedWithItsAge() {
        val last = AaMediaSnapshotStore.readLast(written(1_000_000L), connectedSinceMs = 100_000L,
            nowNanos = 25_000_000_000L, nowElapsedMs = 200_000L, nowWallMs = 1_020_000L)!!
        assertEquals(1920, last.counters.width)
        assertEquals(20_000L, last.ageMs)
        assertTrue(last.stale)
    }

    @Test fun fileFromBeforeTheCurrentConnectionIsIgnored() {
        // Connected at elapsed 150 s, now elapsed 200 s: the connection began 50 s ago on the wall clock.
        val last = AaMediaSnapshotStore.readLast(written(1_000_000L - 60_000L), connectedSinceMs = 150_000L,
            nowNanos = 25_000_000_000L, nowElapsedMs = 200_000L, nowWallMs = 1_000_000L)
        assertNull(last)
    }

    @Test fun withoutAConnectionStartOnlyAFreshReadingIsReturned() {
        val file = written(1_000_000L)
        assertNull(AaMediaSnapshotStore.readLast(file, null, nowNanos = 25_000_000_000L, nowElapsedMs = 0L, nowWallMs = 0L))
        assertEquals(counters, AaMediaSnapshotStore.readLast(file, null, nowNanos = 6_000_000_000L, nowElapsedMs = 0L, nowWallMs = 0L)!!.counters)
    }

    @Test fun missingOrBrokenFileReadsAsNothing() {
        val dir = Files.createTempDirectory("snap").toFile()
        assertNull(AaMediaSnapshotStore.readLast(File(dir, "none.properties"), 1L, 1L, 1L, 1L))
        val broken = File(dir, "broken.properties").apply { writeText("garbage") }
        assertNull(AaMediaSnapshotStore.readLast(broken, 1L, 1L, 1L, 1L))
    }
}

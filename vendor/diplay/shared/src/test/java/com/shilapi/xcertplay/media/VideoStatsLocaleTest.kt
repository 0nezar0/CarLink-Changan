package com.shilapi.xcertplay.media

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The "video stats" log line uses Western digits even when the device language is Arabic. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class VideoStatsLocaleTest {
    private val original = Locale.getDefault()

    @Before fun arabic() = Locale.setDefault(Locale("ar"))

    @After fun restore() = Locale.setDefault(original)

    @Test fun videoStatsUseWesternDigitsInArabic() {
        var now = 0L
        val stats = VideoStats(nanoTime = { now })
        repeat(144) { stats.onReceived(10_000) }
        repeat(144) { stats.onRendered() }
        stats.onDecodeLatency(130_000_000)
        now = 5_000_000_000L
        val line = stats.logIfDue()!!
        assertTrue(line, line.startsWith("video stats rx=28.8fps shown=28.8fps "))
        assertTrue(line, "decode p50=130ms" in line)
        assertEquals(line, line.none { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }, true)
    }
}

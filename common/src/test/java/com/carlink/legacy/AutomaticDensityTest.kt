package com.carlink.legacy

import com.andrerinas.openheadunit.utils.AutomaticDensity
import com.carlink.legacy.ui.LegacySettingsPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticDensityTest {
    private fun dp(px: Int, dpi: Int) = px * 160 / dpi

    @Test fun `every landscape screen keeps room for the map and the media card`() {
        for ((w, h) in listOf(800 to 480, 1280 to 720, 1280 to 750, 1920 to 1080, 1920 to 864, 2560 to 1440)) {
            for (dpi in listOf(120, 160, 213, 240, 320, 420, 480, 640)) {
                val out = AutomaticDensity.of(dpi, w, h)
                assertTrue("$w x $h at $dpi gives $out", dp(w, out) >= 748 && dp(h, out) >= 450)
                assertTrue(out <= Math.round(dpi * 1.35f))
            }
        }
    }

    @Test fun `a head unit uses the main apps percentages of its density`() {
        assertEquals(listOf(160, 216, 264, 320),
            LegacySettingsPrefs.SIZES.map { AutomaticDensity.of(160, 1920, 1080, LegacySettingsPrefs.androidAutoSizeFactor(it)) })
        assertEquals(listOf(160, 216, 256, 256),
            LegacySettingsPrefs.SIZES.map { AutomaticDensity.of(160, 1920, 720, LegacySettingsPrefs.androidAutoSizeFactor(it)) })
        assertEquals(listOf(195, 263, 322, 384),
            LegacySettingsPrefs.SIZES.map { AutomaticDensity.of(450, 1920, 1080, LegacySettingsPrefs.androidAutoSizeFactor(it)) })
    }

    @Test fun `every interface size keeps the split layout and only different sizes are offered`() {
        for ((w, h) in listOf(800 to 480, 1280 to 720, 1920 to 1080, 2560 to 1440)) for (dpi in listOf(120, 160, 240, 420)) {
            var last = 0
            for (size in LegacySettingsPrefs.SIZES) {
                val out = AutomaticDensity.of(dpi, w, h, LegacySettingsPrefs.androidAutoSizeFactor(size))
                assertTrue(out >= last && dp(w, out) >= 748 && dp(h, out) >= 450)
                last = out
            }
        }
        assertEquals(LegacySettingsPrefs.SIZES, LegacySettingsPrefs.differentSizes { AutomaticDensity.of(120, 1920, 1080, it) })
        assertEquals(listOf(LegacySettingsPrefs.SIZE_SMALL, LegacySettingsPrefs.SIZE_MEDIUM),
            LegacySettingsPrefs.differentSizes { AutomaticDensity.of(160, 800, 480, it) })
    }

    @Test fun `a phone held upright is not laid out as a tiny screen`() {
        assertTrue(dp(1080, AutomaticDensity.of(450, 1080, 1920)) >= 640)
    }
}

package com.shilapi.xcertplay

import android.graphics.Color
import com.shilapi.xcertplay.settings.SettingsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CarLinkLegacyPaletteTest {
    @Test
    fun darkPaletteMatchesCarLinkGraphiteAndIon() {
        assertEquals(Color.rgb(12, 16, 22), SettingsTheme.CARD.background)
        assertEquals(Color.rgb(91, 214, 240), SettingsTheme.CARD.accent)
        assertEquals(Color.rgb(12, 16, 22), WaitingScreenColors.of(true).background)
        assertEquals(SettingsTheme.CARD.background, SettingsTheme.OVERLAY.background)
        assertEquals(SettingsTheme.CARD.accent, SettingsTheme.OVERLAY.accent)
    }

    @Test
    fun lightPaletteUsesDistinctDaySurfaceAndAccent() {
        assertTrue(SettingsTheme.CARD_LIGHT.background != SettingsTheme.CARD.background)
        assertEquals(Color.rgb(0, 106, 126), SettingsTheme.CARD_LIGHT.accent)
    }
}

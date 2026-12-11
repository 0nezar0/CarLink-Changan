package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FceProbeTest {
    @Test fun theCarsSourceAndKeyServicesAreOfInterest() {
        assertTrue(FceProbe.SERVICE_INTEREST.containsMatchIn("fce_misc_service_source_ctrl"))
        assertTrue(FceProbe.SERVICE_INTEREST.containsMatchIn("fce-bt-media-ctrl"))
        assertTrue(FceProbe.SERVICE_INTEREST.containsMatchIn("input"))
        assertFalse(FceProbe.SERVICE_INTEREST.containsMatchIn("wifi"))
    }

    @Test fun carAppsAreOfInterestButOrdinaryAppsAreNot() {
        assertTrue(FceProbe.PACKAGE_INTEREST.containsMatchIn("com.fce.music"))
        assertTrue(FceProbe.PACKAGE_INTEREST.containsMatchIn("com.example.radio"))
        assertFalse(FceProbe.PACKAGE_INTEREST.containsMatchIn("com.android.calculator2"))
    }

    @Test fun componentNamesAreShortSortedAndCapped() {
        assertEquals("services: MusicService, other.pkg.Remote, ui.Player",
            FceProbe.components("services", "com.fce.music",
                listOf("com.fce.music.ui.Player", "com.fce.music.MusicService", "other.pkg.Remote")))
        assertNull(FceProbe.components("receivers", "a", emptyList()))
        val many = (1..35).map { "a.C%02d".format(it) }
        assertTrue(FceProbe.components("receivers", "a", many)!!.endsWith("C30 +5 more"))
    }

    @Test fun aSettingNamedAfterASourceIsOfInterest() {
        assertTrue(FceProbe.SETTING_INTEREST.containsMatchIn("current_audio_source"))
        assertFalse(FceProbe.SETTING_INTEREST.containsMatchIn("screen_brightness"))
    }
}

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

    @Test fun aPrivateSettingNeverShowsItsValue() {
        // Synthetic VIN, not a real car.
        assertEquals("****", FceProbe.settingValue("fce_vin_info", "TESTA2DKR4KA00001"))
        assertEquals("****", FceProbe.settingValue("device_sn", "ABC123"))
        assertEquals("****", FceProbe.settingValue("bt_name", "My Car"))
        assertEquals("btaudio", FceProbe.settingValue("car_front_source_stack", "btaudio"))
        assertEquals("1", FceProbe.settingValue("fce_misc_uri_source_activatesource", "1"))
        // "android" or "video" contain "id" but are not an ID field.
        assertEquals("1", FceProbe.settingValue("media_update_hdd_videolist", "1"))
    }

    @Test fun aCommandReadsLikeItsAidl() {
        assertEquals("activateSource(int, String): boolean",
            FceInterfaces.signature("activateSource", listOf(Int::class.javaPrimitiveType!!, String::class.java), Boolean::class.javaPrimitiveType!!))
    }

    @Test fun transactionCodesAreListedInWireOrder() {
        assertEquals(listOf("requestSource=1", "releaseSource=2"),
            FceInterfaces.transactions(mapOf("TRANSACTION_releaseSource" to 2, "TRANSACTION_requestSource" to 1, "DESCRIPTOR_LENGTH" to 9)))
    }

    @Test fun anEnumConstantShowsItsPlainFields() {
        assertEquals("MEDIA(value=1, name=media)", FceInterfaces.enumConstant("MEDIA", listOf("value" to 1, "name" to "media")))
        assertEquals("NAVI", FceInterfaces.enumConstant("NAVI", emptyList()))
    }

    @Test fun constantClassesAreTheSourceKeyAndContextOnes() {
        assertTrue(FceInterfaces.CONSTANT_CLASS.containsMatchIn("com.fce.misc.proxy.audio.MiscAudioConstants\$ContextNumber"))
        assertTrue(FceInterfaces.CONSTANT_CLASS.containsMatchIn("com.fce.misc.proxy.source.SourceManager"))
        assertFalse(FceInterfaces.CONSTANT_CLASS.containsMatchIn("com.fce.misc.proxy.update.IUpdateInterface"))
        assertFalse(FceInterfaces.CONSTANT_CLASS.containsMatchIn("com.example.SourceKey"))
    }

    @Test fun onlySourceSettingsArePrinted() {
        assertTrue(FceProbe.SETTING_SOURCE.containsMatchIn("car_front_source_stack"))
        assertFalse(FceProbe.SETTING_SOURCE.containsMatchIn("media_scan_state"))
    }
}

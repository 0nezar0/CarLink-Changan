package com.carlink.app.diagnostics

import com.carlink.core.core.PhoneKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone-hotspot check: on the CS75 an Android phone's hotspot is how Android Auto connects. */
class PhoneHotspotCheckTest {
    private val android = listOf("Pixel" to PhoneKind.ANDROID)
    private val iphone = listOf("Ayush's iPhone" to PhoneKind.IPHONE)

    @Test fun cs75OnAKnownAndroidHotspotIsInfoWithoutAFix() {
        val r = Checks.phoneHotspot("\"Pixel\"", android, phoneServerOnly = true)
        assertEquals(CheckStatus.INFO, r.status)
        assertNull(r.fix)
        assertEquals(PhoneHotspotNotice.ANDROID_PHONE_SERVER, r.hotspotNotice)
        assertEquals(listOf("Pixel"), r.apps)
    }

    @Test fun cs75OnAnIphoneHotspotWarnsWithTheIphoneWording() {
        val r = Checks.phoneHotspot("Ayush's iPhone", iphone, phoneServerOnly = true)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(CheckFix.OpenWifiSettings, r.fix)
        assertEquals(PhoneHotspotNotice.IPHONE, r.hotspotNotice)
    }

    @Test fun anotherScreenOnAnIphoneHotspotWarnsWithTheIphoneWording() {
        val r = Checks.phoneHotspot("Ayush's iPhone", iphone, phoneServerOnly = false)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(CheckFix.OpenWifiSettings, r.fix)
        assertEquals(PhoneHotspotNotice.IPHONE, r.hotspotNotice)
    }

    @Test fun anotherScreenOnAnAndroidHotspotKeepsTheOldWarning() {
        val r = Checks.phoneHotspot("Pixel", android, phoneServerOnly = false)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(CheckFix.OpenWifiSettings, r.fix)
        assertEquals(PhoneHotspotNotice.DEFAULT, r.hotspotNotice)
    }

    @Test fun aNameThatMatchesNoPhonePasses() {
        assertEquals(CheckStatus.PASS, Checks.phoneHotspot("HomeWifi", android + iphone, phoneServerOnly = true).status)
        assertEquals(CheckStatus.PASS, Checks.phoneHotspot("<unknown ssid>", listOf("<unknown ssid>" to PhoneKind.ANDROID), true).status)
        assertEquals(CheckStatus.PASS, Checks.phoneHotspot(null, android, true).status)
    }

    @Test fun aNameSharedByPhonesOfDifferentKindsKeepsTheOldWarning() {
        val both = listOf("Hotspot" to PhoneKind.ANDROID, "Hotspot" to PhoneKind.IPHONE)
        val r = Checks.phoneHotspot("Hotspot", both, phoneServerOnly = true)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(PhoneHotspotNotice.DEFAULT, r.hotspotNotice)
    }

    @Test fun anUnknownKindKeepsTheOldWarning() {
        for (kind in listOf(PhoneKind.UNKNOWN, null)) {
            val r = Checks.phoneHotspot("Pixel", listOf("Pixel" to kind), phoneServerOnly = true)
            assertEquals(CheckStatus.WARN, r.status)
            assertEquals(CheckFix.OpenWifiSettings, r.fix)
            assertEquals(PhoneHotspotNotice.DEFAULT, r.hotspotNotice)
        }
    }

    @Test fun namesOnlyKeepTheOldWarning() {
        assertEquals(CheckStatus.WARN, Checks.phoneHotspot("Pixel", listOf("Pixel")).status)
    }

    // Task 8: a live Android Auto session through the phone's head unit server.

    @Test fun cs75WithAndroidAutoOnThePhoneServerShowsTheNoteEvenWhenTheNameMatchesAnIphone() {
        val r = Checks.phoneHotspot("car", listOf("car" to PhoneKind.IPHONE), phoneServerOnly = true, androidAutoOnPhoneServer = true)
        assertEquals(CheckStatus.INFO, r.status)
        assertNull(r.fix)
        assertEquals(PhoneHotspotNotice.ANDROID_PHONE_SERVER, r.hotspotNotice)
    }

    @Test fun cs75WithoutThatSessionKeepsTheIphoneWarning() {
        val r = Checks.phoneHotspot("car", listOf("car" to PhoneKind.IPHONE), phoneServerOnly = true, androidAutoOnPhoneServer = false)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(CheckFix.OpenWifiSettings, r.fix)
        assertEquals(PhoneHotspotNotice.IPHONE, r.hotspotNotice)
    }

    @Test fun anotherScreenKeepsTheIphoneWarningEvenWithThatSession() {
        val r = Checks.phoneHotspot("car", listOf("car" to PhoneKind.IPHONE), phoneServerOnly = false, androidAutoOnPhoneServer = true)
        assertEquals(CheckStatus.WARN, r.status)
        assertEquals(PhoneHotspotNotice.IPHONE, r.hotspotNotice)
    }

    @Test fun cs75WithThatSessionStillPassesWhenTheNameMatchesNoPhone() {
        assertEquals(CheckStatus.PASS, Checks.phoneHotspot("HomeWifi", listOf("car" to PhoneKind.IPHONE),
            phoneServerOnly = true, androidAutoOnPhoneServer = true).status)
    }

    @Test fun cs75WithThatSessionShowsTheNoteForANameSharedByTwoKinds() {
        val both = listOf("car" to PhoneKind.ANDROID, "car" to PhoneKind.IPHONE)
        val r = Checks.phoneHotspot("car", both, phoneServerOnly = true, androidAutoOnPhoneServer = true)
        assertEquals(CheckStatus.INFO, r.status)
        assertNull(r.fix)
        assertEquals(PhoneHotspotNotice.ANDROID_PHONE_SERVER, r.hotspotNotice)
    }
}

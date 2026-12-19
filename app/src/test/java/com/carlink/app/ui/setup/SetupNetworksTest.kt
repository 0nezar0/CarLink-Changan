package com.carlink.app.ui.setup

import com.carlink.core.settings.WifiDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupNetworksTest {
    private val car = WifiDetails("CS75-Hotspot", "carpass12")
    private val same = WifiDetails("Phone Hotspot", "phonepass1")

    private class Recorder {
        val settings = mutableListOf<WifiDetails>()
        val sameWifi = mutableListOf<Pair<String, String>>()
        fun apply(save: SetupNetworksSave) = applySetupNetworks(save, { settings += it }, { s, p -> sameWifi += s to p })
    }

    @Test fun networksComeRightAfterPermissionsAndBeforeTheCar() {
        val steps = setupSteps(wirelessUnavailable = false)
        assertEquals(listOf(SetupStep.PERMISSIONS, SetupStep.NETWORK, SetupStep.CAR),
            steps.subList(steps.indexOf(SetupStep.PERMISSIONS), steps.indexOf(SetupStep.CAR) + 1))
        assertEquals(SetupStep.NETWORK, nextSetupStep(SetupStep.PERMISSIONS, wirelessUnavailable = false))
        assertEquals(SetupStep.CAR, nextSetupStep(SetupStep.NETWORK, wirelessUnavailable = false))
        assertEquals(SetupStep.NETWORK, previousSetupStep(SetupStep.CAR, wirelessUnavailable = false))
    }

    @Test fun networksAreSkippedWhereWirelessCannotStart() {
        val steps = setupSteps(wirelessUnavailable = true)
        assertFalse(SetupStep.NETWORK in steps)
        assertEquals(listOf(SetupStep.PERMISSIONS, SetupStep.CAR),
            steps.subList(steps.indexOf(SetupStep.PERMISSIONS), steps.indexOf(SetupStep.CAR) + 1))
        assertEquals(SetupStep.CAR, nextSetupStep(SetupStep.PERMISSIONS, wirelessUnavailable = true))
        assertEquals(SetupStep.PERMISSIONS, previousSetupStep(SetupStep.CAR, wirelessUnavailable = true))
    }

    @Test fun otherStepsKeepTheirOrder() {
        assertEquals(SetupStep.PERMISSIONS, nextSetupStep(SetupStep.WELCOME, false))
        assertEquals(SetupStep.SIZE, nextSetupStep(SetupStep.CAR, false))
        assertEquals(SetupStep.PAIR, nextSetupStep(SetupStep.SIZE, true))
        assertEquals(SetupStep.DONE, nextSetupStep(SetupStep.DONE, false))
        assertNull(previousSetupStep(SetupStep.WELCOME, false))
    }

    @Test fun continueWithBothSectionsValidSavesBothOnlyThroughSettings() {
        val save = setupNetworksContinue(car, same)
        assertFalse(save.blocked)
        val r = Recorder()
        r.apply(save)
        assertEquals(listOf(car), r.settings)
        assertEquals(listOf(same.ssid to same.password), r.sameWifi)
    }

    @Test fun skipSavesNothing() {
        // Skip goes on to the car step without applying anything.
        val r = Recorder()
        assertTrue(r.settings.isEmpty() && r.sameWifi.isEmpty())
        assertEquals(SetupStep.CAR, nextSetupStep(SetupStep.NETWORK, false))
    }

    @Test fun emptySectionsDoNotBlockAndSaveNothing() {
        val save = setupNetworksContinue(WifiDetails(), WifiDetails())
        assertFalse(save.blocked)
        assertNull(save.carHotspot)
        assertNull(save.sameWifi)
        val one = setupNetworksContinue(car, WifiDetails())
        assertEquals(car, one.carHotspot)
        assertNull(one.sameWifi)
    }

    @Test fun fiveCharacterPasswordIsNotSavedAndIsReported() {
        val save = setupNetworksContinue(car, WifiDetails("Phone Hotspot", "12345"))
        assertTrue(save.blocked)
        assertTrue(save.sameInvalid)
        assertFalse(save.carInvalid)
        val r = Recorder()
        r.apply(save)
        assertTrue(r.settings.isEmpty())
        assertTrue(r.sameWifi.isEmpty())
    }

    @Test fun passwordWithoutNameIsInvalid() {
        assertEquals(NetworkSection.INVALID, networkSection(WifiDetails("", "password1")))
        assertEquals(NetworkSection.VALID, networkSection(WifiDetails("Open", "")))
    }

    @Test fun prefillsUseSavedThenCarOrJoined() {
        assertEquals(car, prefillCarHotspot(car, WifiDetails("Other", "otherpass")))
        assertEquals(WifiDetails("Other", "otherpass"), prefillCarHotspot(WifiDetails(), WifiDetails("Other", "otherpass")))
        assertEquals(WifiDetails(), prefillCarHotspot(WifiDetails(), null))
        assertEquals(same, prefillSameWifi(same, "Joined"))
        assertEquals(WifiDetails("Joined", ""), prefillSameWifi(WifiDetails(), "Joined"))
        assertEquals(WifiDetails(), prefillSameWifi(WifiDetails(), null))
    }
}

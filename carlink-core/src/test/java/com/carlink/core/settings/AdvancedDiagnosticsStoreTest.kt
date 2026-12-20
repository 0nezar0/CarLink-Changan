package com.carlink.core.settings

import android.app.Application
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class AdvancedDiagnosticsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun defaultOffRejectsUnarmedAttempt() {
        val store = AdvancedDiagnosticsStore(folder.root)
        val off = store.load()
        assertFalse(off.enabled)
        assertEquals("advancedDiagnostics=off since=none", off.header())
        assertFalse(store.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, off.activation))
        assertFalse(store.claim(AdvancedDiagnosticsStore.Probe.FCE, off.activation))
    }

    @Test fun onByDefaultOnlyWhenNeverSetAndADriversOffStays() {
        val store = AdvancedDiagnosticsStore(folder.root)
        assertTrue(checkNotNull(store.enableIfNeverSet()).enabled)
        assertTrue(store.load().enabled)
        assertNull(store.enableIfNeverSet())
        store.setEnabled(false)
        assertNull(store.enableIfNeverSet())
        assertFalse(store.load().enabled)
    }

    @Test fun enableDuringAttemptCannotArmThatAttempt() {
        val store = AdvancedDiagnosticsStore(folder.root)
        val ongoing = store.load().activation
        val next = checkNotNull(store.setEnabled(true))
        assertTrue(next.enabled)
        assertEquals("advancedDiagnostics=on since=${next.sinceMillis}", next.header())
        assertFalse(store.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, ongoing))
        assertFalse(store.claim(AdvancedDiagnosticsStore.Probe.FCE, ongoing))
        assertTrue(store.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, next.activation))
    }

    @Test fun claimsSurviveReconstructionAndReenableArmsBothProbes() {
        val first = AdvancedDiagnosticsStore(folder.root)
        val activation = checkNotNull(first.setEnabled(true)).activation
        assertTrue(first.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, activation))
        val restarted = AdvancedDiagnosticsStore(folder.root)
        assertEquals(activation, restarted.load().activation)
        assertEquals(activation, restarted.setEnabled(true)?.activation)
        assertFalse(restarted.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, activation))
        assertTrue(restarted.claim(AdvancedDiagnosticsStore.Probe.FCE, activation))
        assertFalse(restarted.claim(AdvancedDiagnosticsStore.Probe.FCE, activation))
        assertFalse(checkNotNull(restarted.setEnabled(false)).enabled)
        val next = checkNotNull(restarted.setEnabled(true))
        assertNotEquals(activation, next.activation)
        assertFalse(restarted.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, activation))
        assertTrue(restarted.claim(AdvancedDiagnosticsStore.Probe.RFCOMM, next.activation))
        assertTrue(restarted.claim(AdvancedDiagnosticsStore.Probe.FCE, next.activation))
    }
}

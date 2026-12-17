package com.carlink.core.connection.aa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RfcommProbeSnapshotTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun noResultExplainsThatDiagnosticsAreOff() {
        assertEquals("RFCOMM listener probe:\n(advanced diagnostics off: not run)", RfcommProbeSnapshot.missingResult(false))
        assertEquals("RFCOMM listener probe: no saved result", RfcommProbeSnapshot.missingResult(true))
    }

    @Test fun latestCompleteSnapshotSurvivesWithoutAnEngineLog() {
        val dir = temporary.root
        assertNull(RfcommProbeSnapshot.read(dir))
        val first = "captured=test boot=7\nrandomSecure=OPEN_AT_DEADLINE"
        val latest = "captured=test boot=8\nrandomSecure=OPEN_AT_DEADLINE channel=6\naaSecure=ACCEPT_FAILED acceptMs=4 channel=-1\nuuid holder after-drop aaListed=no count=0 uuids=[]"
        assertTrue(RfcommProbeSnapshot.save(dir, first))
        assertTrue(RfcommProbeSnapshot.save(dir, latest))
        assertEquals(latest, RfcommProbeSnapshot.read(dir))
        assertFalse(RfcommProbeSnapshot.save(dir, "x".repeat(32 * 1024 + 1)))
        assertEquals(latest, RfcommProbeSnapshot.read(dir))
    }
}

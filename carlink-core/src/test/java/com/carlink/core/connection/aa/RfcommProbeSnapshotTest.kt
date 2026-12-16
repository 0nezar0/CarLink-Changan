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

    @Test fun latestCompleteSnapshotSurvivesWithoutAnEngineLog() {
        val dir = temporary.root
        assertNull(RfcommProbeSnapshot.read(dir))
        val first = "captured=test boot=7\nrandomSecure=OPEN_AT_DEADLINE"
        val latest = "captured=test boot=8\nrandomSecure=ACCEPT_FAILED acceptMs=4"
        assertTrue(RfcommProbeSnapshot.save(dir, first))
        assertTrue(RfcommProbeSnapshot.save(dir, latest))
        assertEquals(latest, RfcommProbeSnapshot.read(dir))
        assertFalse(RfcommProbeSnapshot.save(dir, "x".repeat(4097)))
        assertEquals(latest, RfcommProbeSnapshot.read(dir))
    }
}

package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class CarPlayVideoStageTest {
    private val setUp = "airplay screen stream type=110 dataPort=7100"
    private val accepted = "Video: screen port accepted a connection type=110"
    private val config = "Video: codec config arrived codec=H264 type=110"
    private val frame = "Video: first encoded frame arrived type=110"

    @Test fun eachStageNamesTheLastStepThatHappened() {
        assertEquals("no screen stream set up in this session", CarPlayVideoStage.describe(emptyList()))
        assertEquals("a: no connection accepted on the screen port", CarPlayVideoStage.describe(listOf(setUp)))
        assertEquals("b: the screen port accepted a connection but no codec config arrived",
            CarPlayVideoStage.describe(listOf(setUp, accepted)))
        assertEquals("c: codec config arrived but no encoded frame", CarPlayVideoStage.describe(listOf(setUp, accepted, config)))
        assertEquals("d: an encoded frame arrived but no picture was shown",
            CarPlayVideoStage.describe(listOf(setUp, accepted, config, frame)))
        assertEquals("picture shown",
            CarPlayVideoStage.describe(listOf(setUp, accepted, config, frame, "Video: first frame rendered")))
        assertEquals("picture shown", CarPlayVideoStage.describe(listOf(setUp, "WIRELESS_TIMING first-frame +4200ms")))
    }

    @Test fun decoderFailuresAreCountedOnTheirOwnAndNeverReadAsNoFrame() {
        assertEquals("d: an encoded frame arrived but no picture was shown; decoder failures: 2",
            CarPlayVideoStage.describe(listOf(setUp, accepted, config, frame,
                "Video: decoder configuration failed mime=video/avc size=1920x720",
                "Video: decoder failed api=28 queue IllegalStateException")))
        assertEquals("c: codec config arrived but no encoded frame; decoder failures: 1",
            CarPlayVideoStage.describe(listOf(setUp, accepted, config, "Video: decoder failed api=28 configure")))
    }

    @Test fun otherStreamsAndARejectedPortDoNotCount() {
        assertEquals("no screen stream set up in this session",
            CarPlayVideoStage.describe(listOf("airplay screen stream type=110 dataPort=rejected",
                "Video: screen port accepted a connection type=111")))
    }
}

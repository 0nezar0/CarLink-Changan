package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.aap.protocol.Channel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [StoppingVideoGate]: late video after a stop begins builds no decoder; the stop's own traffic still passes. */
class StoppingVideoGateTest {
    @Test fun aStoppingSessionRefusesVideoOnlyAndARunningOneRefusesNothing() {
        assertTrue(StoppingVideoGate.refuses(stopping = true, channel = Channel.ID_VID))
        assertTrue(StoppingVideoGate.refuses(stopping = true, channel = Channel.ID_CLUSTER_VID))
        assertFalse("the byebye answer still arrives", StoppingVideoGate.refuses(stopping = true, channel = Channel.ID_CTR))
        for (channel in listOf(Channel.ID_VID, Channel.ID_CLUSTER_VID, Channel.ID_CTR)) {
            assertFalse(StoppingVideoGate.refuses(stopping = false, channel = channel))
        }
    }
}

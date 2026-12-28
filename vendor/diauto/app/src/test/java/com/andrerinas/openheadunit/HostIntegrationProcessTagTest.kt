package com.andrerinas.openheadunit

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** CarLink: the service's create and destroy lines carry the host's process tag. */
class HostIntegrationProcessTagTest {
    @After fun reset() { HostIntegration.processTag = "" }

    @Test fun standaloneLineIsUnchanged() =
        assertEquals("AapService creating...", HostIntegration.withProcessTag("AapService creating..."))

    @Test fun hostTagFollowsTheLine() {
        HostIntegration.processTag = "pid=3954 proc=aa"
        assertEquals("AapService creating... pid=3954 proc=aa", HostIntegration.withProcessTag("AapService creating..."))
    }
}

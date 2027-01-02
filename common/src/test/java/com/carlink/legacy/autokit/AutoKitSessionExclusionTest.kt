package com.carlink.legacy.autokit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoKitSessionExclusionTest {
    @Test
    fun blocksAutoKitWhenCarPlayOrAndroidAutoIsRunning() {
        assertFalse(AutoKitLink.blockedByOtherSession(carPlayRunning = false, androidAutoRunning = false))
        assertTrue(AutoKitLink.blockedByOtherSession(carPlayRunning = true, androidAutoRunning = false))
        assertTrue(AutoKitLink.blockedByOtherSession(carPlayRunning = false, androidAutoRunning = true))
        assertTrue(AutoKitLink.blockedByOtherSession(carPlayRunning = true, androidAutoRunning = true))
    }
}

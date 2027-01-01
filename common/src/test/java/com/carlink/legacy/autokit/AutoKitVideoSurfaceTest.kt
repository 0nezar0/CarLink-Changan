package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoKitVideoSurfaceTest {
    @Test
    fun attachNullSurfaceDetachesWithoutRequestingKeyframe() {
        val requests = mutableListOf<String>()
        val video = AutoKitVideo(surface = null, onPicture = {})
        video.hookKeyframeRequests { requests.add(it) }
        assertFalse(video.attachSurface(null))
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun inputWaitMatchesModernOneFrameBudget() {
        val waitUs = AutoKitVideo.INPUT_WAIT_TRIES * AutoKitVideo.INPUT_WAIT_US
        assertTrue(waitUs > 1_000_000L / 30)
        assertTrue(waitUs <= 100_000L)
    }
}

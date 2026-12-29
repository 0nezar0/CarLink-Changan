package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Test

// CarLink 10181: the box's own call and microphone levels, apart from direct CarPlay and Android Auto.
class AutoKitBoxAudioTest {
    @Test fun aChoiceIsKept() {
        assertEquals(6, AutoKitBoxAudio.valid(6, AutoKitBoxAudio.CALL_CHOICES))
        assertEquals(9, AutoKitBoxAudio.valid(9, AutoKitBoxAudio.MIC_CHOICES))
    }

    @Test fun anythingElseIsZero() {
        assertEquals(0, AutoKitBoxAudio.valid(5, AutoKitBoxAudio.CALL_CHOICES))
        assertEquals(0, AutoKitBoxAudio.valid(99, AutoKitBoxAudio.MIC_CHOICES))
    }
}

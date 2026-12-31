package com.carlink.legacy.car

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CoagentKeysTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val sent = mutableListOf<Int>()

    @After fun end() = CoagentKeys.stop()

    private fun key(code: String, state: String) {
        app.sendBroadcast(Intent(CoagentKeys.KEY_ACTION).putExtra("Key_code", code).putExtra("Key_state", state))
        shadowOf(Looper.getMainLooper()).idle()
        Thread.getAllStackTraces().keys.filterIsInstance<android.os.HandlerThread>()
            .firstOrNull { it.name == "carlink-coagent-keys" && it.isAlive }?.let { shadowOf(it.looper).idle() }
    }

    @Test fun theFirmwaresNextAndPreviousArePressedOnceEach() {
        CoagentKeys.start(app) { sent += it; true }
        key("NEXT", "DOWN"); key("NEXT", "UP"); key("PRE", "DOWN"); key("PRE", "UP")
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS), sent)
    }

    @Test fun nothingIsPressedAfterTheProjectionEnded() {
        CoagentKeys.start(app) { sent += it; true }
        CoagentKeys.stop()
        key("NEXT", "DOWN")
        assertEquals(emptyList<Int>(), sent)
    }

    @Test fun aHeldKeyCountsOnceAndANewPressAgain() {
        var now = 0L
        val presses = CoagentKeys.Presses { now }
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, presses.take("NEXT", "DOWN"))
        repeat(20) { now += 50; assertNull(presses.take("NEXT", "DOWN")) }
        assertNull(presses.take("NEXT", "UP"))
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, presses.take("NEXT", "DOWN"))
    }

    @Test fun theVoiceKeyIsPressedOnlyFromAWheelThatSendsIt() {
        assertEquals(KeyEvent.KEYCODE_VOICE_ASSIST, CoagentKeys.mediaKey("VR"))
        CoagentKeys.start(app) { sent += it; true }
        key("VR", "DOWN"); key("VR", "UP")
        assertEquals(listOf(KeyEvent.KEYCODE_VOICE_ASSIST), sent)
    }

    @Test fun theOkMuteVolumeAndUnknownKeysStayWithTheCar() {
        // PLAY_PAUSE is the OK/centre key; it stays with the car so it chooses on the car's own screen.
        listOf("PLAY_PAUSE", "PLAYPAUSE", "MUTE", "VOLUP", "VOLDOWN", "", null).forEach { assertNull(CoagentKeys.mediaKey(it)) }
    }

    @Test fun freeTextNeverReachesTheLog() {
        assertEquals("key a code=NEXT name=<text>", CoagentKeys.describe("a", mapOf("name" to "Some One", "code" to "NEXT")))
    }
}

package com.carlink.legacy.car

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapTransport
import com.andrerinas.openheadunit.aap.MediaKeyRoutingPolicy
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.main.BackgroundNotification
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.time.Duration

/**
 * One wheel press of Next or Previous reaches Android Auto twice in Lite: from the car's key service
 * (FceWheelKeys, source carlink-car-keys) and from the projection screen's key event (src=projection),
 * 5 to 15 ms apart in the car log of 2027-01-01. Through sendKey, the phone gets one copy.
 */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = App::class)
class WheelKeySingleSendTest {
    private val app: App get() = RuntimeEnvironment.getApplication() as App
    private val comm: CommManager get() = App.provide(app).commManager
    private val queued = mutableListOf<String>()

    private fun set(owner: Any, name: String, value: Any?) =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(owner, value)

    @Suppress("UNCHECKED_CAST")
    private fun state() = CommManager::class.java.getDeclaredField("_connectionState").apply { isAccessible = true }
        .get(comm) as MutableStateFlow<CommManager.ConnectionState>

    @Before fun aRunningSession() {
        val parts = App.provide(app)
        parts.settings.mediaKeyRouting = MediaKeyRoutingPolicy.Mode.ALWAYS
        val transport = AapTransport(parts.audioDecoder, parts.videoDecoder,
            app.getSystemService(Context.AUDIO_SERVICE) as AudioManager, parts.settings, BackgroundNotification(app), app)
        set(transport, "sendHandler", object : Handler(Looper.getMainLooper()) {
            override fun dispatchMessage(msg: Message) {
                val bytes = msg.obj as ByteArray
                // Read by reflection: the protobuf classes are not on the common module's test classpath.
                val report = Class.forName("com.andrerinas.openheadunit.aap.protocol.proto.Input${"$"}InputReport")
                    .getMethod("parseFrom", ByteArray::class.java).invoke(null, bytes.copyOfRange(6, msg.arg2))
                val keys = report.javaClass.getMethod("getKeyEvent").invoke(report)
                    .let { it.javaClass.getMethod("getKeysList").invoke(it) } as List<*>
                for (k in keys.filterNotNull()) {
                    val code = k.javaClass.getMethod("getKeycode").invoke(k)
                    val down = k.javaClass.getMethod("getDown").invoke(k) as Boolean
                    queued += "$code ${if (down) "down" else "up"}"
                }
            }
        })
        set(comm, "_transport", transport)
        state().value = CommManager.ConnectionState.TransportStarted
        CommManager::class.java.getDeclaredField("keyStates").apply { isAccessible = true }.get(comm)
            .let { (it as MutableMap<*, *>).clear() }
    }

    @After fun endSession() {
        set(comm, "_transport", null)
        state().value = CommManager.ConnectionState.Disconnected()
    }

    private fun sent(): List<String> {
        shadowOf(Looper.getMainLooper()).idle()
        return queued.toList()
    }

    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** As FceWheelKeys.press sends it: down and up together, on the key's down. */
    private fun carKey(key: Int) {
        comm.sendKey(key, true, null, CommManager.CAR_KEYS_SOURCE)
        comm.sendKey(key, false, null, CommManager.CAR_KEYS_SOURCE)
    }

    /** As AapProjectionActivity.dispatchKeyEvent sends it: down, then up when the wheel is released. */
    private fun projection(key: Int, down: Boolean, downTime: Long) = comm.sendKey(key, down, downTime, "projection")

    @Test fun theCarKeyServiceCopyThenTheScreenCopyReachThePhoneOnce() {
        for (key in listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
            queued.clear()
            val downTime = SystemClock.uptimeMillis()
            carKey(key)
            later(10)
            projection(key, true, downTime)
            later(150)
            projection(key, false, downTime)
            later(1000)
            assertEquals("key $key", listOf("$key down", "$key up"), sent())
        }
    }

    @Test fun theScreenCopyThenTheCarKeyServiceCopyReachThePhoneOnce() {
        val key = KeyEvent.KEYCODE_MEDIA_NEXT
        val downTime = SystemClock.uptimeMillis()
        projection(key, true, downTime)
        later(5)
        carKey(key)
        later(150)
        projection(key, false, downTime)
        later(1000)
        assertEquals(listOf("$key down", "$key up"), sent())
    }

    @Test fun aSecondPressOfTheSameKeyAfterTheWindowReachesThePhone() {
        val key = KeyEvent.KEYCODE_MEDIA_NEXT
        repeat(2) {
            val downTime = SystemClock.uptimeMillis()
            carKey(key)
            later(10)
            projection(key, true, downTime)
            later(120)
            projection(key, false, downTime)
            later(1500)
        }
        assertEquals(listOf("$key down", "$key up", "$key down", "$key up"), sent())
    }

    @Test fun nextThenPreviousReachThePhoneBoth() {
        val next = KeyEvent.KEYCODE_MEDIA_NEXT
        val prev = KeyEvent.KEYCODE_MEDIA_PREVIOUS
        var downTime = SystemClock.uptimeMillis()
        carKey(next)
        later(10)
        projection(next, true, downTime)
        later(120)
        projection(next, false, downTime)
        later(300)
        downTime = SystemClock.uptimeMillis()
        carKey(prev)
        later(10)
        projection(prev, true, downTime)
        later(120)
        projection(prev, false, downTime)
        later(1000)
        assertEquals(listOf("$next down", "$next up", "$prev down", "$prev up"), sent())
    }

    @Test fun aScreenKeyWithNoCarKeyServiceCopyStillReachesThePhone() {
        // Head units without the car's key service: only the projection screen sends the key.
        val key = KeyEvent.KEYCODE_MEDIA_NEXT
        repeat(2) {
            val downTime = SystemClock.uptimeMillis()
            projection(key, true, downTime)
            later(100)
            projection(key, false, downTime)
            later(100)
        }
        assertEquals(listOf("$key down", "$key up", "$key down", "$key up"), sent())
    }
}

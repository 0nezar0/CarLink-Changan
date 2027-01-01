package com.carlink.legacy.car

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Message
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

/** The keys queued for the phone, as "keycode down" or "keycode up". */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = App::class)
class CarKeyRoutingTest {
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
        parts.settings.mediaKeyRouting = MediaKeyRoutingPolicy.Mode.NEVER
        val transport = AapTransport(parts.audioDecoder, parts.videoDecoder,
            app.getSystemService(Context.AUDIO_SERVICE) as AudioManager, parts.settings, BackgroundNotification(app), app)
        // The transport's queue to the phone, recorded instead of written.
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
    }

    @After fun endSession() {
        set(comm, "_transport", null)
        state().value = CommManager.ConnectionState.Disconnected()
    }

    @Test fun aWheelKeyReachesThePhoneWithRoutingSetToNever() {
        for (key in listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
            queued.clear()
            comm.sendKey(key, true, null, CommManager.CAR_KEYS_SOURCE)
            comm.sendKey(key, false, null, CommManager.CAR_KEYS_SOURCE)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("key $key: pressed and released once", listOf("$key down", "$key up"), queued.toList())
        }
    }

    /** What the setting does to a key that comes in the ordinary way. */
    @Test fun theProjectionWayIsStillDroppedWithNever() {
        comm.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, true, 1000L, "projection")
        comm.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, false, 1000L, "projection")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), queued.toList())
    }

    /** Another named source stays dropped with Never: only the car's key service is let through. */
    @Test fun anotherSourceIsStillDroppedWithNever() {
        comm.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, true, null, "remote-command")
        comm.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, false, null, "remote-command")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), queued.toList())
    }
}

package com.andrerinas.openheadunit.connection

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.KeyEvent
import com.andrerinas.openheadunit.aap.AapTransport
import com.andrerinas.openheadunit.aap.MediaKeyRoutingPolicy
import com.andrerinas.openheadunit.decoder.AudioDecoder
import com.andrerinas.openheadunit.decoder.VideoDecoder
import com.andrerinas.openheadunit.main.BackgroundNotification
import com.andrerinas.openheadunit.utils.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.util.concurrent.CopyOnWriteArrayList

// CarLink: the actual CommManager/AAP queue, with an exact-connection identity marker.
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE)
class BoxTrackSkipTransportTest {
    private lateinit var manager: CommManager
    private val queued = CopyOnWriteArrayList<Int>()

    private fun set(owner: Any, name: String, value: Any?) =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(owner, value)

    @Suppress("UNCHECKED_CAST")
    private fun state() = CommManager::class.java.getDeclaredField("_connectionState").apply { isAccessible = true }
        .get(manager) as MutableStateFlow<CommManager.ConnectionState>

    private fun connection() = object : AccessoryConnection {
        override val isSingleMessage = false
        override val isConnected = true
        override fun sendBlocking(buf: ByteArray, length: Int, timeout: Int) = length
        override fun recvBlocking(buf: ByteArray, length: Int, timeout: Int, readFully: Boolean) = 0
        override suspend fun connect() = true
        override fun disconnect() = Unit
    }

    @Before fun start() {
        val app = RuntimeEnvironment.getApplication()
        val settings = Settings(app)
        settings.mediaKeyRouting = MediaKeyRoutingPolicy.Mode.ALWAYS
        val audio = AudioDecoder()
        val video = VideoDecoder(settings)
        manager = CommManager(app, settings, audio, video)
        val transport = AapTransport(audio, video, app.getSystemService(Context.AUDIO_SERVICE) as AudioManager,
            settings, BackgroundNotification(app), app)
        set(transport, "sendHandler", object : Handler(Looper.getMainLooper()) {
            override fun dispatchMessage(msg: Message) { queued += msg.what }
        })
        set(manager, "_transport", transport)
        state().value = CommManager.ConnectionState.TransportStarted
        set(manager, "_connection", connection())
    }

    private fun markConfirmedBox() {
        val link = CommManager::class.java.getDeclaredField("_connection").apply { isAccessible = true }.get(manager)
        set(manager, "boxTrackSkipConnection", link)
        assertTrue(manager.boxTrackSkipClicks)
    }

    private fun count(expected: Int) {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(expected, queued.size)
    }

    @Test fun confirmedBoxNextAndPreviousUseCompleteClicksWithoutDuplicateEdges() {
        markConfirmedBox()
        for (key in listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
            queued.clear()
            manager.sendKey(key, true, 1000L, "projection")
            count(2)
            manager.sendKey(key, true, 1001L, "carlink-car-keys")
            manager.sendKey(key, false, 1001L, "carlink-car-keys")
            manager.sendKey(key, false, 1000L, "projection")
            count(2)
            manager.sendKey(key, true, 1100L, "projection")
            count(4)
        }
    }

    @Test fun directTrackSkipAndOtherKeysKeepTheirOriginalEdges() {
        assertFalse(manager.boxTrackSkipClicks)
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, true, 1000L, "projection")
        count(1)
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_NEXT, false, 1000L, "projection")
        count(2)
        markConfirmedBox()
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, true, 1000L, "projection")
        count(3)
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false, 1000L, "projection")
        count(4)
    }

    @Test fun proofDoesNotTransferToAnotherConnection() {
        markConfirmedBox()
        set(manager, "_connection", connection())
        assertFalse(manager.boxTrackSkipClicks)
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, true, 1000L, "projection")
        count(1)
        manager.sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, false, 1000L, "projection")
        count(2)
    }
}

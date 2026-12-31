package com.carlink.core.connection

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import com.carlink.core.core.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class FceWheelKeysTest {
    @Test fun onlyMediaKeysAreSentOn() {
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, FceWheelKeys.mediaKey(KeyEvent.KEYCODE_HEADSETHOOK))
        // Volume, seek and the car's own Bluetooth key (1043 on the CS75 Plus) stay with the car.
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertNull(FceWheelKeys.mediaKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
        assertNull(FceWheelKeys.mediaKey(1043))
    }

    @Test fun theCarKeepsPlayPauseOnlyWhenTheSettingIsOnAndOnlyForThatKey() {
        assertFalse(FceWheelKeys.carKeepsPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false))
        assertTrue(FceWheelKeys.carKeepsPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, true))
        assertFalse(FceWheelKeys.carKeepsPlayPause(KeyEvent.KEYCODE_MEDIA_NEXT, true))
        assertFalse(FceWheelKeys.carKeepsPlayPause(KeyEvent.KEYCODE_MEDIA_PREVIOUS, true))
    }

    @Test fun theCarsBluetoothKeepsTheKeySoAPressNeverSkipsTwice() {
        assertFalse(FceWheelKeys.sendsKey(true, "btaudio"))
        assertFalse(FceWheelKeys.sendsKey(true, " BTAUDIO "))
        assertFalse(FceWheelKeys.sendsKey(true, "btphone"))
    }

    @Test fun anUnknownSourceOrSoundThroughBluetoothSendsNothing() {
        assertFalse(FceWheelKeys.sendsKey(true, null))
        assertFalse(FceWheelKeys.sendsKey(true, ""))
        assertFalse(FceWheelKeys.sendsKey(false, "avoff"))
        assertFalse(FceWheelKeys.sendsKey(false, "carplay"))
    }

    @Test fun anotherSourceWithSoundThroughCarLinkSendsTheKey() {
        assertTrue(FceWheelKeys.sendsKey(true, "avoff"))
        assertTrue(FceWheelKeys.sendsKey(true, "carplay"))
    }

    @Test fun aProjectionSourceIsPickedAndTheCarsPlayersNever() {
        val list = listOf("btaudio", "usb", "radio", "carplay", "avoff").map { mapOf("name" to it) }
        assertEquals("carplay", FceWheelKeys.pickSource(list))
        assertNull(FceWheelKeys.pickSource(listOf("btaudio", "btphone", "usb", "hdd", "rear", "avoff", "radio", "navi").map { mapOf("name" to it) }))
        assertNull(FceWheelKeys.pickSource(emptyList()))
    }

    @Test fun theSourceListIsReadFromTheCarsXml() {
        val xml = """
            <source>
              <channel name="media"/>
              <source_id name="radio" type="normal" channel="media" has_ui="true" priority="3"/>
              <source_id name="carplay" type="normal" channel="music" has_ui="false"/>
            </source>
        """.trimIndent()
        val entries = FceWheelKeys.parseSources(xml.byteInputStream())
        assertEquals(listOf("radio", "carplay"), entries.map { it["name"] })
        assertEquals("radio(normal,media,ui=true,p=3)", FceWheelKeys.describeSource(entries[0]))
        assertEquals("carplay", FceWheelKeys.pickSource(entries))
    }

    @Test fun androidAutoAsksForTheCarsBluetoothWithoutAnAppSource() {
        assertEquals("btaudio", FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "null", null))
        // Unreadable: it could be the camera, so nothing is asked for.
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, null, null))
        // Already active, or a call running: nothing asked.
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "btaudio", null))
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "btphone", null))
    }

    @Test fun carPlayAsksOnlyForAProjectionSourceNeverTheCarsBluetooth() {
        assertNull(FceWheelKeys.sourceToRequest(Engine.CARPLAY, true, "null", null))
        assertEquals("carplay", FceWheelKeys.sourceToRequest(Engine.CARPLAY, true, "null", "carplay"))
        assertNull(FceWheelKeys.sourceToRequest(Engine.CARPLAY, true, "carplay", "carplay"))
    }

    @Test fun soundThroughTheCarsBluetoothAsksForNothing() {
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, false, "null", null))
        assertNull(FceWheelKeys.sourceToRequest(Engine.CARPLAY, false, "null", "carplay"))
    }

    // The CS75 Plus 2023's own list (res/raw/source_config.xml of its source app), in part.
    private val cs75 = listOf(
        mapOf("name" to "tuner", "type" to "normal", "channel" to "fm_tuner", "has_ui" to "true"),
        mapOf("name" to "usb", "type" to "normal", "channel" to "music", "has_ui" to "true"),
        mapOf("name" to "carlife", "type" to "normal", "channel" to "music", "has_ui" to "true"),
        mapOf("name" to "app", "type" to "normal", "channel" to "music"),
        mapOf("name" to "mirror_link", "type" to "normal", "channel" to "music"),
        mapOf("name" to "mirror_btaudio", "type" to "normal", "channel" to "bt_music"),
        mapOf("name" to "btaudio", "type" to "normal", "channel" to "bt_music", "has_ui" to "true"),
        mapOf("name" to "navi", "type" to "mix", "channel" to "navigation"),
    )

    @Test fun theCs75PlusAppSourceIsPickedNeverOneWithAScreen() {
        assertEquals("app", FceWheelKeys.pickSource(cs75))
        assertEquals("mirror_link", FceWheelKeys.pickSource(cs75.filter { it["name"] != "app" }))
        // carlife opens the car's own screen; mirror_btaudio is on the Bluetooth channel; navi is a mix source.
        assertNull(FceWheelKeys.pickSource(cs75.filter { it["name"] != "app" && it["name"] != "mirror_link" }))
    }

    @Test fun bothEnginesAskForTheAppSourceEvenOverTheCarsBluetooth() {
        assertEquals("app", FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "btaudio", "app"))
        assertEquals("app", FceWheelKeys.sourceToRequest(Engine.CARPLAY, true, "null", "app"))
        assertNull(FceWheelKeys.sourceToRequest(Engine.CARPLAY, true, "app", "app"))
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "btphone", "app"))
        // With the app source active CarLink sends the keys itself.
        assertTrue(FceWheelKeys.sendsKey(true, "app"))
    }

    @Test fun theCarsOwnPlayersKeepTheKeySoAPressNeverActsTwice() {
        val own = FceWheelKeys.carOwnSources(cs75)
        // Sources with a screen of their own: the car's player already gets the key.
        assertFalse(FceWheelKeys.sendsKey(true, "usb", own))
        assertFalse(FceWheelKeys.sendsKey(true, "TUNER", own))
        assertFalse(FceWheelKeys.sendsKey(true, "carlife", own))
        assertFalse(FceWheelKeys.sendsKey(true, "btaudio", own))
        assertFalse(FceWheelKeys.sendsKey(true, "btphone", own))
        // CarLink's own source and the car's "null" source still send the key (2.0.23 to 2.0.26).
        assertTrue(FceWheelKeys.sendsKey(true, "app", own))
        assertTrue(FceWheelKeys.sendsKey(true, "null", own))
        assertTrue(FceWheelKeys.sendsKey(true, "mirror_link", own))
        // Before the list is read: the car's Bluetooth and players.
        val known = FceWheelKeys.CAR_KEEPS + FceWheelKeys.CAR_PLAYERS
        assertFalse(FceWheelKeys.sendsKey(true, "usb", known))
        assertTrue(FceWheelKeys.sendsKey(true, "app", known))
    }

    /** The car's source manager: takes only the sources in [takes], and records every call. */
    // CarLink 10173: an AutoKit box session takes the car's app source like CarPlay, never its Bluetooth.
    private fun boxSession(car: FakeCar, sent: MutableList<Int> = mutableListOf()): FceWheelKeys.Session {
        FceWheelKeys.forgetSourceList()
        FceWheelKeys.carSources = car
        return FceWheelKeys.Session(RuntimeEnvironment.getApplication(), Engine.ANDROID_AUTO, true,
            boxKey = { sent += it; true }).also { FceWheelKeys.setSession(it) }
    }

    @Test fun aBoxAsksForTheAppSourceAndGivesItBack() {
        val car = FakeCar("btaudio", takes = setOf("app"), list = cs75)
        val s = boxSession(car)
        FceWheelKeys.begin(s)
        assertEquals(listOf("request app"), car.calls)
        FceWheelKeys.end(s)
        assertEquals(listOf("request app", "release app"), car.calls)
    }

    // Owner's report: the box was heard after the wheel's Bluetooth key, Android Auto's fallback here.
    @Test fun anAndroidAutoBoxFallsBackToTheCarsBluetoothLikeAndroidAuto() {
        val noAppSource = FakeCar("null", takes = setOf("btaudio"), list = emptyList())
        FceWheelKeys.begin(boxSession(noAppSource))
        assertEquals(listOf("request btaudio"), noAppSource.calls)
    }

    @Test fun aBoxSendsTheWheelKeyToTheBox() {
        val sent = mutableListOf<Int>()
        val s = boxSession(FakeCar("app", takes = setOf("app"), list = cs75), sent)
        assertEquals(true, s.boxKey?.invoke(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT), sent)
    }

    @Test fun onlyABoxSessionIsStoppedByTheBox() {
        val car = FakeCar("app", takes = setOf("app"), list = cs75)
        val engine = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.stopBox()
        assertTrue(FceWheelKeys.current === engine) // CarPlay or Android Auto keeps its session
        boxSession(car)
        FceWheelKeys.stopBox()
        assertNull(FceWheelKeys.current)
    }

    @Test fun anEngineSessionAsksAsBefore() {
        // Android Auto without an app source still falls back to the car's Bluetooth (unchanged).
        val car = FakeCar("null", takes = setOf("btaudio"), list = emptyList())
        FceWheelKeys.begin(session(car, Engine.ANDROID_AUTO))
        assertEquals(listOf("request btaudio"), car.calls)
    }

    private class FakeCar(
        var now: String?,
        private val takes: Set<String>,
        private val list: List<Map<String, String>>,
        private val answer: String = "ok",
        private val onRequest: (String) -> Unit = {},
    ) : FceWheelKeys.CarSources {
        val calls = mutableListOf<String>()
        override fun present() = true
        override fun current() = now
        override fun request(name: String): String {
            calls += "request $name"
            onRequest(name)
            if (answer == "ok" && name in takes) now = name
            return answer
        }
        override fun release(name: String): String {
            calls += "release $name"
            return "ok"
        }
        override fun list(app: Context) = list
    }

    private val real = FceWheelKeys.carSources

    @After fun restore() {
        FceWheelKeys.carSources = real
        FceWheelKeys.setSession(null)
        FceWheelKeys.forgetSourceList()
        FceWheelKeys.phoneMusic.reset()
    }

    private fun session(car: FakeCar, engine: Engine): FceWheelKeys.Session {
        FceWheelKeys.forgetSourceList()
        FceWheelKeys.carSources = car
        return FceWheelKeys.Session(RuntimeEnvironment.getApplication(), engine, true).also { FceWheelKeys.setSession(it) }
    }

    private fun adopted(car: FakeCar, engine: Engine = Engine.ANDROID_AUTO): FceWheelKeys.Session {
        FceWheelKeys.forgetSourceList()
        FceWheelKeys.carSources = car
        return FceWheelKeys.Session(RuntimeEnvironment.getApplication(), engine, true, "token", adopted = true)
            .also { FceWheelKeys.setSession(it) }
    }

    @Test fun anAdoptedSessionWithTheCarOnTheAppSourceDoesNotAskAgainAndGivesItBackOnce() {
        val car = FakeCar("app", takes = setOf("app"), list = cs75)
        val s = adopted(car)
        FceWheelKeys.adoptSource(s, "app")
        assertEquals("app", s.requested)
        FceWheelKeys.end(s)
        FceWheelKeys.end(s)
        assertEquals(listOf("release app"), car.calls)
    }

    @Test fun anAdoptedSessionAfterTheDriverChoseTheRadioDoesNotTakeItBack() {
        val car = FakeCar("radio", takes = setOf("app"), list = cs75)
        val s = adopted(car)
        FceWheelKeys.adoptSource(s, "app")
        FceWheelKeys.end(s)
        assertEquals(emptyList<String>(), car.calls)
        assertEquals("radio", car.now)
    }

    @Test fun anAdoptedSessionsCleanupGivesNothingBackWhenTheSourceIsNoLongerApp() {
        val car = FakeCar("app", takes = setOf("app"), list = cs75)
        val s = adopted(car)
        FceWheelKeys.adoptSource(s, "app")
        assertEquals("app", s.requested)
        car.now = "radio" // the driver chose the radio during the adopted session
        FceWheelKeys.end(s)
        assertEquals(emptyList<String>(), car.calls)
    }

    @Test fun anUnreadableSourceAtAdoptionOrCleanupAsksForAndGivesBackNothing() {
        val car = FakeCar(null, takes = setOf("app"), list = cs75)
        val s = adopted(car)
        FceWheelKeys.adoptSource(s, "app")
        assertNull(s.requested)
        FceWheelKeys.end(s)
        val again = adopted(FakeCar("app", takes = setOf("app"), list = cs75).also { car2 -> FceWheelKeys.carSources = car2 })
        FceWheelKeys.adoptSource(again, "app")
        (FceWheelKeys.carSources as FakeCar).now = null
        FceWheelKeys.end(again)
        assertEquals(emptyList<String>(), car.calls)
        assertEquals(emptyList<String>(), (FceWheelKeys.carSources as FakeCar).calls)
    }

    @Test fun aNewConnectionAsksForNothingWhenTheReadIsNull() {
        // An unreadable source could be the reversing camera, so the connection leaves the sound alone.
        val car = FakeCar(null, takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        assertEquals(emptyList<String>(), car.calls)
        FceWheelKeys.end(s)
        assertEquals(emptyList<String>(), car.calls)
    }

    @Test fun aSessionThatLostOwnershipNeverGivesTheSourceBack() {
        val car = FakeCar("avoff", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        FceWheelKeys.detach()
        FceWheelKeys.stop()
        Thread.sleep(200) // stop() would release on the source thread
        assertEquals(listOf("request app"), car.calls)
    }

    @Test fun aSessionThatEndedDuringTheWaitAsksForNoBluetoothFallback() {
        // The phone is unplugged while the car is asked for "app", which it does not take.
        val car = FakeCar("avoff", takes = setOf("btaudio"), list = cs75, onRequest = { FceWheelKeys.setSession(null) })
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        FceWheelKeys.end(s)
        // No Bluetooth request; the recorded "app" is still given back.
        assertEquals(listOf("request app", "release app"), car.calls)
        assertEquals("avoff", car.now)
    }

    @Test fun androidAutosFallbackStillGivesTheAppSourceBackOnTheCarsBluetooth() {
        // The car does not take "app" in time; Android Auto falls back to its Bluetooth and ends there.
        val car = FakeCar("avoff", takes = setOf("btaudio"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        assertEquals("app", s.requested)
        assertEquals("btaudio", car.now)
        FceWheelKeys.end(s)
        assertEquals(listOf("request app", "request btaudio", "release app"), car.calls)
        assertNull(s.requested)
    }

    @Test fun carPlayGivesTheAppSourceBackAfterTheDriverChoseTheCarsBluetooth() {
        val car = FakeCar("avoff", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        car.now = "btaudio" // the wheel's Bluetooth key during the session
        FceWheelKeys.end(s)
        assertEquals(listOf("request app", "release app"), car.calls)
    }

    @Test fun androidAutoWithoutTheFallbackGivesTheAppSourceBackOnTheCarsBluetooth() {
        val car = FakeCar("avoff", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        car.now = "btaudio"
        FceWheelKeys.end(s)
        assertEquals(listOf("request app", "release app"), car.calls)
    }

    @Test fun theCarsBluetoothIsNeverGivenBack() {
        // No list: Android Auto asks for the car's Bluetooth, which stays after the session.
        val car = FakeCar("avoff", takes = setOf("btaudio"), list = emptyList())
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        assertNull(s.requested)
        FceWheelKeys.end(s)
        assertEquals(listOf("request btaudio"), car.calls)
    }

    @Test fun theCameraAndTheRadioAreNeverAskedOver() {
        val own = FceWheelKeys.carOwnSources(cs75)
        for (engine in Engine.entries) {
            assertNull(FceWheelKeys.sourceToRequest(engine, true, "rear", "app", own))
            assertNull("not even when the driver starts music", FceWheelKeys.sourceToRequest(engine, true, " REAR ", "app", own, driverStarted = true))
            for (player in listOf("tuner", "radio", "usb", "carlife")) {
                assertNull(player, FceWheelKeys.sourceToRequest(engine, true, player, "app", own))
                assertEquals(player, "app", FceWheelKeys.sourceToRequest(engine, true, player, "app", own, driverStarted = true))
            }
            assertNull("a call", FceWheelKeys.sourceToRequest(engine, true, "btphone", "app", own, driverStarted = true))
            assertNull("unreadable: it could be the camera", FceWheelKeys.sourceToRequest(engine, true, null, "app", own, driverStarted = true))
        }
        // Android Auto's Bluetooth fallback keeps the same rules.
        assertNull(FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "tuner", null))
        assertEquals("btaudio", FceWheelKeys.sourceToRequest(Engine.ANDROID_AUTO, true, "tuner", null, driverStarted = true))
    }

    @Test fun connectingWhileReversingAsksOnlyAfterTheCamera() {
        for (engine in Engine.entries) {
            val car = FakeCar("rear", takes = setOf("app"), list = cs75)
            val s = session(car, engine)
            FceWheelKeys.begin(s)
            FceWheelKeys.askWaiting(s)
            assertEquals(emptyList<String>(), car.calls)
            car.now = "null"
            FceWheelKeys.askWaiting(s)
            assertEquals(listOf("request app"), car.calls)
            assertNull(s.waitingFor)
        }
    }

    @Test fun theRadioUnderTheCameraPlaysOn() {
        val car = FakeCar("rear", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        car.now = "tuner"
        FceWheelKeys.askWaiting(s)
        assertEquals(emptyList<String>(), car.calls)
        assertEquals("tuner", s.waitingFor)
    }

    @Test fun theRadioPlaysOnUntilTheDriverStartsMusicOnThePhone() {
        for (engine in Engine.entries) {
            val car = FakeCar("tuner", takes = setOf("app"), list = cs75)
            val s = session(car, engine)
            FceWheelKeys.begin(s)
            FceWheelKeys.phoneMusic.onPlaying(true) // the phone resumes by itself as it connects
            FceWheelKeys.askWaiting(s)
            assertEquals(emptyList<String>(), car.calls)
            assertEquals("tuner", car.now)

            FceWheelKeys.phoneMusic.onPlaying(false)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
            assertTrue(FceWheelKeys.phoneMusic.onPlaying(true)) // the driver
            FceWheelKeys.askWaiting(s)
            assertEquals(listOf("request app"), car.calls)
            FceWheelKeys.end(s)
            assertEquals(listOf("request app", "release app"), car.calls)
            FceWheelKeys.phoneMusic.reset()
        }
    }

    @Test fun theRadioChosenDuringASessionGivesTheSoundBackWhenThePhonePlaysAgain() {
        for (engine in Engine.entries) {
            val car = FakeCar("null", takes = setOf("app"), list = cs75)
            val s = session(car, engine)
            FceWheelKeys.phoneMusic.onPlaying(true)
            FceWheelKeys.begin(s)
            assertEquals("app", car.now)

            // As in the car's log of 2026-12-27: the radio, the phone pauses, the car's music app, the phone plays.
            car.now = "tuner"
            FceWheelKeys.onCarPlayer(s, "tuner")
            FceWheelKeys.askWaiting(s)
            assertEquals("the phone still plays: the radio stays", listOf("request app"), car.calls)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
            FceWheelKeys.phoneMusic.onPlaying(false)
            car.now = "hdd"
            FceWheelKeys.askWaiting(s)
            assertEquals(listOf("request app"), car.calls)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(27))
            assertTrue(FceWheelKeys.phoneMusic.onPlaying(true))
            FceWheelKeys.askWaiting(s)
            assertEquals(listOf("request app", "request app"), car.calls)
            assertEquals("app", car.now)
            assertNull(s.waitingFor)
            FceWheelKeys.phoneMusic.reset()
        }
    }

    @Test fun aLateReportOfAKeyPressedBeforeTheRadioDoesNotTakeItsSound() {
        val car = FakeCar("app", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        car.now = "tuner"
        FceWheelKeys.onCarPlayer(s, "tuner")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
        assertFalse(FceWheelKeys.phoneMusic.onPlaying(true))
        FceWheelKeys.askWaiting(s)
        assertEquals("tuner", car.now)
    }

    @Test fun theCarsSoundSwitchedOffAfterTheRadioStaysOff() {
        val car = FakeCar("app", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        car.now = "tuner"
        FceWheelKeys.onCarPlayer(s, "tuner")
        car.now = "avoff"
        FceWheelKeys.askWaiting(s)
        assertEquals("avoff", car.now)
    }

    @Test fun aRadioSwitchedOffLeavesTheSoundToCarLink() {
        val car = FakeCar("tuner", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.ANDROID_AUTO)
        FceWheelKeys.begin(s)
        car.now = "null"
        FceWheelKeys.askWaiting(s)
        assertEquals("app", car.now)
    }

    @Test fun theCarsBluetoothChosenAfterTheRadioIsLeftAlone() {
        val car = FakeCar("tuner", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        car.now = "btaudio"
        FceWheelKeys.askWaiting(s)
        assertEquals(emptyList<String>(), car.calls)
        assertNull(s.waitingFor)
    }

    @Test fun anUnreadableSourceIsAskedOverOnceItCanBeRead() {
        val car = FakeCar(null, takes = setOf("app"), list = cs75)
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        assertEquals(emptyList<String>(), car.calls)
        car.now = "null"
        FceWheelKeys.askWaiting(s)
        assertEquals(listOf("request app"), car.calls)
    }

    @Test fun aSessionThatEndedWhileWaitingAsksForNothing() {
        val car = FakeCar("rear", takes = setOf("app"), list = cs75)
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        FceWheelKeys.setSession(null)
        car.now = "null"
        FceWheelKeys.askWaiting(s)
        assertEquals(emptyList<String>(), car.calls)
    }

    @Test fun aRefusedRequestIsNotGivenBack() {
        val car = FakeCar("avoff", takes = setOf("app"), list = cs75, answer = "refused RemoteException")
        val s = session(car, Engine.CARPLAY)
        FceWheelKeys.begin(s)
        FceWheelKeys.end(s)
        assertEquals(listOf("request app"), car.calls)
    }

    @Test fun nothingIsAskedForWhenTheSoundGoesThroughTheCarsBluetooth() {
        val car = FakeCar("avoff", takes = setOf("app", "btaudio"), list = cs75)
        FceWheelKeys.carSources = car
        val s = FceWheelKeys.Session(RuntimeEnvironment.getApplication(), Engine.ANDROID_AUTO, false)
        FceWheelKeys.begin(s)
        FceWheelKeys.end(s)
        assertEquals(emptyList<String>(), car.calls)
    }
}

package com.shilapi.xcertplay

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.KeyEvent
import android.widget.Button
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.orchestration.CarPlayController
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class WheelKeyServiceTest {
    private lateinit var service: WheelKeyService
    private var learned = 0

    @Before fun setUp() {
        service = Robolectric.buildService(WheelKeyService::class.java).create().get()
        service.getSharedPreferences("diplay_wheel_map_zoom", Context.MODE_PRIVATE).edit().clear().commit()
        WheelZoomSettings.setSiriKey(service, true)
        WheelZoomSettings.assign(service, WheelZoomSettings.Role.SIRI, WheelKey(KeyEvent.KEYCODE_F1, 0, "?"))
        service.session = { phone }
        service.requestSiri = { siriRequests++; true }
        connect()
        service.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
    }

    @After fun tearDown() {
        service.onDestroy()
        CarPlayBackgroundSession.clear()
    }

    private var phone: Any? = "phone-one"

    private val removedKeys = listOf(
        Triple("MODE", 305, 300), Triple("ZOOM_IN", 291, 115), Triple("ZOOM_OUT", 292, 114),
        Triple("JOYSTICK", 289, 89), Triple("PREVIOUS", 88, 268), Triple("NEXT", 87, 270),
        Triple("SELECT", 353, 505),
    )

    private fun saveRemovedWheelSettings(custom: Boolean = false) {
        val edit = service.getSharedPreferences("diplay_wheel_map_zoom", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", true).putString("behaviour", "TIMED")
            .putBoolean("joystick", true).putBoolean("joystick_auto_off", false)
        if (custom) {
            val generic = listOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
                KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)
            removedKeys.forEachIndexed { i, (role, _, _) ->
                edit.putString("key_" + role, WheelKey(generic[i], 0, "?").encode())
            }
        }
        edit.commit()
    }

    private fun press(code: Int): Pair<Boolean, Boolean> = key(code, true) to key(code, false)

    private fun connect() {
        service.javaClass.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
    }

    private fun key(code: Int, down: Boolean, repeat: Int = 0, time: Long = 0): Boolean = service.javaClass
        .getDeclaredMethod("onKeyEvent", KeyEvent::class.java).apply { isAccessible = true }.invoke(service,
            KeyEvent(time, time, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, repeat, 0, -1, 0),
        ) as Boolean

    private fun learn(cancelled: () -> Unit = {}): Boolean =
        WheelKeyService.learn(WheelZoomSettings.Role.SIRI, cancelled) { _, _ -> learned++ }

    @Test fun disabledSwitchCancelsLearningAndRestoresItsVisiblePrompt() {
        val assign = Button(service).apply { text = "Press a key" }
        assertTrue(learn { assign.text = "Assign" })
        WheelZoomSettings.setSiriKey(service, false)
        assertEquals("Assign", assign.text.toString())
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertEquals(0, learned)
        assertEquals(KeyEvent.KEYCODE_F1, WheelZoomSettings.key(service, WheelZoomSettings.Role.SIRI)?.code)
    }

    @Test fun cancelAndTimeoutDoNotLeaveTheNextKeyCaptured() {
        var cancelled = 0
        assertTrue(learn { cancelled++ })
        WheelKeyService.cancelLearning()
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertTrue(learn { cancelled++ })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(WheelKeyService.LEARNING_TIMEOUT_MILLIS))
        assertEquals(2, cancelled)
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertEquals(0, learned)
    }

    @Test fun completedLearningOwnsRepeatsAndReleaseEvenAfterCancellationAndDisable() {
        assertTrue(learn())
        assertTrue(key(KeyEvent.KEYCODE_F3, true))
        WheelKeyService.cancelLearning()
        WheelZoomSettings.setSiriKey(service, false)
        assertTrue(key(KeyEvent.KEYCODE_F3, true, repeat = 1))
        assertTrue(key(KeyEvent.KEYCODE_F3, false))
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertEquals(1, learned)
    }

    @Test fun unbindingCancelsLearningAndRebindingDoesNotReviveIt() {
        var cancelled = 0
        assertTrue(learn { cancelled++ })
        service.onUnbind(Intent())
        assertFalse(WheelKeyService.connected())
        connect()
        assertEquals(1, cancelled)
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertEquals(0, learned)
    }

    @Test fun pollingCancelsLearningWhenTheSettingWasTurnedOff() {
        var cancelled = 0
        assertTrue(learn { cancelled++ })
        service.getSharedPreferences("diplay_wheel_map_zoom", Context.MODE_PRIVATE).edit().putBoolean("siri_key", false).commit()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertEquals(1, cancelled)
        assertEquals(false to false, press(KeyEvent.KEYCODE_F2))
    }

    @Test fun disablingAndReenablingSiriPreservesAHeldRelease() {
        assertTrue(key(KeyEvent.KEYCODE_F1, true))
        WheelZoomSettings.setSiriKey(service, false)
        assertTrue(key(KeyEvent.KEYCODE_F1, false))
        WheelZoomSettings.setSiriKey(service, true)
        assertTrue(key(KeyEvent.KEYCODE_F1, true, time = 1_000))
        assertTrue(key(KeyEvent.KEYCODE_F1, false, time = 1_000))
        assertEquals(2, siriRequests)
    }

    @Test fun callChangesPreserveCompletePressesAndCancelLearning() {
        val audio = service.getSystemService(AudioManager::class.java)
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        assertFalse(key(KeyEvent.KEYCODE_F1, true))
        audio.mode = AudioManager.MODE_NORMAL
        assertFalse(key(KeyEvent.KEYCODE_F1, false))
        assertTrue(key(KeyEvent.KEYCODE_F1, true))
        audio.mode = AudioManager.MODE_RINGTONE
        assertTrue(key(KeyEvent.KEYCODE_F1, false))
        assertTrue(learn())
        assertFalse(key(KeyEvent.KEYCODE_F3, true))
        assertFalse(key(KeyEvent.KEYCODE_F3, false))
        assertEquals(0, learned)
    }

    @Test fun savedZoomAndJoystickSettingsLeaveDefaultKeysToTheCar() {
        saveRemovedWheelSettings()
        for ((_, code, scan) in removedKeys) {
            for (repeat in 0..1) {
                assertFalse(physical(code, scan, true, repeat))
            }
            assertFalse(physical(code, scan, false, 0))
        }
        assertEquals(0, siriRequests)
        WheelZoomSettings.setSiriKey(service, false)
        assertFalse(WheelZoomSettings.anyEnabled(service))
        assertFalse(learn())
        for ((_, code, scan) in removedKeys) {
            assertFalse(physical(code, scan, true, 0))
            assertFalse(physical(code, scan, false, 0))
        }
    }

    @Test fun savedCustomZoomAndJoystickSettingsLeaveGenericKeysToTheCar() {
        saveRemovedWheelSettings(custom = true)
        for (code in listOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)) {
            assertEquals(false to false, press(code))
        }
        assertEquals(0, siriRequests)
        assertEquals(true to true, press(KeyEvent.KEYCODE_F1))
        assertEquals(1, siriRequests)
        assertEquals(KeyEvent.KEYCODE_F1, WheelZoomSettings.key(service, WheelZoomSettings.Role.SIRI)?.code)
    }

    @Test fun restoringAnOldBackupKeepsTheSavedSiriKeyAndIgnoresRemovedWheelRoles() {
        saveRemovedWheelSettings(custom = true)
        val backup = org.json.JSONObject(com.carlink.legacy.ui.LegacySettingsPrefs.exportBackupJson(service))
            .put("car_brand", "byd")
            .put("joystick", true)
            .put("wheel_map_zoom", true)
            .put("key_JOYSTICK", "JOYSTICK")
            .put("key_ZOOM_IN", "ZOOM_IN")
        assertTrue(com.carlink.legacy.ui.LegacySettingsPrefs.importBackupJson(service, backup.toString()))
        assertEquals(false to false, press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(true to true, press(KeyEvent.KEYCODE_F1))
        assertEquals(1, siriRequests)
        assertEquals(listOf(WheelZoomSettings.Role.SIRI), WheelZoomSettings.Role.values().toList())
    }

    @Test fun malformedSavedRemovedWheelSettingsDoNotAffectSiri() {
        service.getSharedPreferences("diplay_wheel_map_zoom", Context.MODE_PRIVATE).edit()
            .putString("enabled", "invalid").putInt("joystick", 1)
            .putString("key_MODE", "unknown").commit()
        assertEquals(false to false, press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(true to true, press(KeyEvent.KEYCODE_F1))
        assertEquals(1, siriRequests)
    }

    @Test fun learningTakesTheNextKeyBeforeSiri() {
        assertTrue(learn())
        assertEquals(true to true, press(KeyEvent.KEYCODE_F1))
        assertEquals(1, learned)
        assertEquals(KeyEvent.KEYCODE_F1, WheelZoomSettings.key(service, WheelZoomSettings.Role.SIRI)?.code)
        assertEquals(0, siriRequests)
    }

    private fun physical(code: Int, scan: Int, down: Boolean, repeat: Int): Boolean = service.javaClass
        .getDeclaredMethod("onKeyEvent", KeyEvent::class.java).apply { isAccessible = true }.invoke(service,
            KeyEvent(0, 0, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, repeat, 0, -1, scan),
        ) as Boolean

    @Test
    fun theAllowedListKeepsOtherServicesAndRebindsAListedButStoppedService() {
        val ours = "com.shihab.diplay/com.shilapi.xcertplay.WheelKeyService"
        val car = "com.byd.airconditioning/.gesture.AcGestureService:com.android.systemui/.custom.StatusBarAccessibilityService"
        assertEquals(null to "$car:$ours", WheelKeyService.allowedServices("$car\n", ours))
        assertEquals(car to "$car:$ours", WheelKeyService.allowedServices("$ours:$car", ours))
        assertEquals("" to ours, WheelKeyService.allowedServices(ours, ours))
        for (empty in listOf("", "null", " \n")) assertEquals(null to ours, WheelKeyService.allowedServices(empty, ours))
        assertNull(WheelKeyService.allowedServices(null, ours))
    }

    private var siriRequests = 0

    private fun siriSetUp() {
        WheelZoomSettings.setSiriKey(service, false)
        WheelZoomSettings.setSiriKey(service, true)
        WheelZoomSettings.assign(service, WheelZoomSettings.Role.SIRI, WheelKey(KeyEvent.KEYCODE_F6, 0, "?"))
        service.session = { phone }
        service.requestSiri = { siriRequests++; true }
    }

    @Test fun aHeldSiriKeySentAsRepeatedPressesOpensSiriOnce() {
        siriSetUp()
        for (time in 0L..500L step 100) {
            assertTrue(key(KeyEvent.KEYCODE_F6, true, time = time))
            assertTrue(key(KeyEvent.KEYCODE_F6, false, time = time))
        }
        assertEquals(1, siriRequests)
        assertTrue(key(KeyEvent.KEYCODE_F6, true, time = 2_000))
        assertTrue(key(KeyEvent.KEYCODE_F6, false, time = 2_000))
        assertEquals(2, siriRequests)
    }

    @Test fun siriKeyKeepsTheCarsActionWithoutCarPlayInACallOrWhenOff() {
        siriSetUp()
        phone = null
        assertFalse(key(KeyEvent.KEYCODE_F6, true))
        assertFalse(key(KeyEvent.KEYCODE_F6, false))
        phone = "phone-one"
        service.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
        assertFalse(key(KeyEvent.KEYCODE_F6, true))
        assertFalse(key(KeyEvent.KEYCODE_F6, false))
        service.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
        WheelZoomSettings.setSiriKey(service, false)
        assertFalse(key(KeyEvent.KEYCODE_F6, true))
        assertFalse(key(KeyEvent.KEYCODE_F6, false))
        saveRemovedWheelSettings()
        assertFalse(key(KeyEvent.KEYCODE_F6, true))
        assertFalse(key(KeyEvent.KEYCODE_F6, false))
        assertEquals(0, siriRequests)
    }

    @Test fun theSiriKeyCanBeLearnedWithOnlyTheSiriSettingOn() {
        siriSetUp()
        assertTrue(WheelKeyService.learn(WheelZoomSettings.Role.SIRI) { _, _ -> learned++ })
        assertTrue(key(KeyEvent.KEYCODE_F7, true))
        assertTrue(key(KeyEvent.KEYCODE_F7, false))
        assertEquals(1, learned)
        assertEquals(KeyEvent.KEYCODE_F7, WheelZoomSettings.key(service, WheelZoomSettings.Role.SIRI)?.code)
    }

    @Test fun theSiriKeyMatchesOnlyWhileTheSettingIsOn() {
        siriSetUp()
        val assigned = WheelKey(KeyEvent.KEYCODE_F6, 0, "?")
        assertTrue(WheelZoomSettings.isSiriKey(service, assigned))
        assertFalse(WheelZoomSettings.isSiriKey(service, WheelKey(KeyEvent.KEYCODE_F6, 1, "?")))
        WheelZoomSettings.setSiriKey(service, false)
        assertFalse(WheelZoomSettings.isSiriKey(service, assigned))
    }

    @Test fun theSiriKeyCanUseAKeyThatRemovedRolesUsedBefore() {
        saveRemovedWheelSettings(custom = true)
        var taken: WheelZoomSettings.Role? = null
        assertTrue(WheelKeyService.learn(WheelZoomSettings.Role.SIRI, refused = { taken = it }) { _, _ -> learned++ })
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, true))
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, false))
        assertNull(taken)
        assertEquals(1, learned)
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, WheelZoomSettings.key(service, WheelZoomSettings.Role.SIRI)?.code)
    }

    @Test fun theSiriKeyWinsOverSavedRemovedRolesWithTheSameKey() {
        siriSetUp()
        saveRemovedWheelSettings(custom = true)
        WheelZoomSettings.assign(service, WheelZoomSettings.Role.SIRI, WheelKey(KeyEvent.KEYCODE_MEDIA_NEXT, 0, "?"))
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, true, time = 0))
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, false, time = 0))
        assertEquals(1, siriRequests)
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, true, time = 1_000))
        assertTrue(key(KeyEvent.KEYCODE_MEDIA_NEXT, false, time = 1_000))
        assertEquals(2, siriRequests)
    }
}

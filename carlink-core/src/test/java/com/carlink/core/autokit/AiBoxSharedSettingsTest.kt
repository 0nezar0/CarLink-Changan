package com.carlink.core.autokit

import android.app.Application
import com.carlink.core.settings.InterfaceSize
import com.carlink.core.settings.UnifiedSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class AiBoxSharedSettingsTest {
    @Test fun sharedDirectSettingsPersistAndLeaveAutoKitLevelsAlone() {
        val context = RuntimeEnvironment.getApplication()
        AutoKitCarPlaySize.setWidthMm(context, 350)
        AutoKitBoxAudio.setCallLevelDb(context, -3)
        AutoKitBoxAudio.setMicGainDb(context, 9)

        val store = UnifiedSettingsStore(context)
        val chosen = store.load().copy(interfaceSize = InterfaceSize.LARGE, callLevelDb = 6, micGainDb = -6)
        store.save(chosen)

        val reopened = UnifiedSettingsStore(context).load()
        assertEquals(InterfaceSize.LARGE, reopened.interfaceSize)
        assertEquals(6, reopened.callLevelDb)
        assertEquals(-6, reopened.micGainDb)
        assertEquals(350, AutoKitCarPlaySize.widthMm(context))
        assertEquals(-3, AutoKitBoxAudio.callLevelDb(context))
        assertEquals(9, AutoKitBoxAudio.micGainDb(context))
    }
}

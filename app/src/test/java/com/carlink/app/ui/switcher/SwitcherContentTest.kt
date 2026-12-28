package com.carlink.app.ui.switcher

import android.view.KeyEvent
import com.carlink.app.switcher.PanelKey
import com.carlink.app.switcher.panelKey
import com.carlink.core.settings.WheelAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the wheel does in the floating switcher panel, and the dimmer's touch-safe levels. */
class SwitcherContentTest {
    @Test fun theWheelInThePanel() {
        val knob = mapOf(WheelAction.CARLINK to 300, WheelAction.LEFT to 401, WheelAction.RIGHT to 402, WheelAction.SELECT to 403)
        assertEquals(PanelKey.Close, panelKey(knob, 300))
        assertEquals(PanelKey.Back, panelKey(knob, KeyEvent.KEYCODE_BACK))
        // A knob that only turns walks the panel's stops in order; its learned select presses the focused one.
        assertEquals(PanelKey.Step(-1), panelKey(knob, 401))
        assertEquals(PanelKey.Step(1), panelKey(knob, 402))
        assertEquals(PanelKey.As(KeyEvent.KEYCODE_DPAD_CENTER), panelKey(knob, 403))
        assertEquals(PanelKey.Pass, panelKey(knob, KeyEvent.KEYCODE_DPAD_DOWN))
        // A four-way pad keeps its directions.
        val pad = mapOf(WheelAction.UP to 501, WheelAction.DOWN to 502, WheelAction.LEFT to 503, WheelAction.BACK to KeyEvent.KEYCODE_BACK)
        assertEquals(PanelKey.As(KeyEvent.KEYCODE_DPAD_UP), panelKey(pad, 501))
        assertEquals(PanelKey.As(KeyEvent.KEYCODE_DPAD_LEFT), panelKey(pad, 503))
        assertEquals(PanelKey.Pass, panelKey(emptyMap(), 300))
    }

    @Test fun theDimmersLevelsMatchTheRowAndNeverBlockTouches() {
        assertEquals(4, com.carlink.app.switcher.ScreenDimmer.ALPHAS.size)
        assertEquals(0f, com.carlink.app.switcher.ScreenDimmer.ALPHAS.first())
        // Android 12+ blocks touches under an untrusted overlay more opaque than 0.8.
        assertTrue(com.carlink.app.switcher.ScreenDimmer.ALPHAS.all { it <= 0.8f })
    }
}

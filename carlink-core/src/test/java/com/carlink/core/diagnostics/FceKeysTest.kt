package com.carlink.core.diagnostics

import android.app.Application
import android.os.Parcel
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class FceKeysTest {
    @Test fun aKeyReadsAsNameStateRepeatAndArgument() {
        assertEquals("fce key KEYCODE_MEDIA_NEXT down repeat=0 arg=1",
            FceKeys.describe(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN, 0, 1))
        assertEquals("fce key KEYCODE_MEDIA_PREVIOUS up repeat=0 arg=0",
            FceKeys.describe(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_UP, 0, 0))
    }

    // The wire form the car's service sends for onKeyEvent(KeyEvent, int), after the interface token.
    @Test fun onKeyEventArgumentsAreReadFromTheParcel() {
        val data = Parcel.obtain()
        try {
            data.writeInt(1)
            KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT).writeToParcel(data, 0)
            data.writeInt(7)
            data.setDataPosition(0)
            assertEquals("fce key KEYCODE_MEDIA_NEXT down repeat=0 arg=7", FceKeys.readKey(data))
        } finally {
            data.recycle()
        }
    }

    @Test fun aMissingEventSaysSo() {
        val data = Parcel.obtain()
        try {
            data.writeInt(0)
            data.writeInt(3)
            data.setDataPosition(0)
            assertEquals("fce key none arg=3", FceKeys.readKey(data))
        } finally {
            data.recycle()
        }
    }

    @Test fun theCodesAreTheOnesReadFromTheCar() {
        assertEquals(1, FceKeys.REGISTER)
        assertEquals(2, FceKeys.UNREGISTER)
        assertEquals(2, FceKeys.ON_KEY_EVENT)
    }
}

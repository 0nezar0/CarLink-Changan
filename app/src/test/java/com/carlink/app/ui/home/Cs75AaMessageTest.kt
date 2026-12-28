package com.carlink.app.ui.home

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.carlink.app.R
import com.carlink.core.connection.HeadUnitQuirks
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** On the CS75, wireless Android Auto's PHONE_DID_NOT_ANSWER names the phone's head unit server, not Bluetooth. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class Cs75AaMessageTest {
    private val cs75 = HeadUnitQuirks.aaNativeBluetoothRefused(28, "sun8iw17p1", "exdroid")
    private val other = HeadUnitQuirks.aaNativeBluetoothRefused(28, "other", "other")

    @Test fun cs75WirelessAndroidAutoNoAnswerUsesTheServerMessage() {
        assertTrue(cs75AaServerOnly(Engine.ANDROID_AUTO, Transport.WIRELESS, LinkProblem.PHONE_DID_NOT_ANSWER, cs75))
        val (title, body) = failureCopyRes(LinkProblem.PHONE_DID_NOT_ANSWER, cs75AaServerOnly = true)
        // The title stays "did not answer"; only the body changes.
        assertEquals(R.string.carlink_home_error_no_answer_title, title)
        assertEquals(R.string.carlink_cs75_aa_server_only_body, body)
    }

    @Test fun otherScreensCarPlayUsbAndOtherProblemsKeepTheirMessage() {
        assertFalse(cs75AaServerOnly(Engine.ANDROID_AUTO, Transport.WIRELESS, LinkProblem.PHONE_DID_NOT_ANSWER, other))
        assertFalse(cs75AaServerOnly(Engine.CARPLAY, Transport.WIRELESS, LinkProblem.PHONE_DID_NOT_ANSWER, cs75))
        assertFalse(cs75AaServerOnly(Engine.ANDROID_AUTO, Transport.USB, LinkProblem.PHONE_DID_NOT_ANSWER, cs75))
        assertFalse(cs75AaServerOnly(Engine.ANDROID_AUTO, Transport.WIRELESS, LinkProblem.BLUETOOTH, cs75))
        assertEquals(R.string.carlink_home_error_no_answer_body, failureCopyRes(LinkProblem.PHONE_DID_NOT_ANSWER).second)
    }

    @Test fun theArabicServerMessageExists() {
        RuntimeEnvironment.setQualifiers("ar")
        val context = ApplicationProvider.getApplicationContext<Application>()
        val ar = context.getString(R.string.carlink_cs75_aa_server_only_body)
        assertTrue(ar, ar.startsWith("هذه الشاشة توصل Android Auto عبر خادم الهاتف فقط"))
    }
}

package com.carlink.app.ui.home

import com.carlink.app.R
import com.carlink.core.connection.FailureReason
import com.carlink.core.connection.ProgressStage
import com.carlink.core.connection.SessionRequest
import com.carlink.core.connection.SessionState
import com.carlink.core.connection.toLinkState
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkNotice
import com.carlink.core.core.LinkNoticeKind
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.Transport
import com.carlink.core.settings.WirelessPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An Android Auto idle timeout is worded as a quiet phone, never as the weak-signal advice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class IdleTimeoutMessageTest {
    @Test fun theFailureCopyIsTheIdleOneNotTheWeakSignalOne() {
        val (title, body) = failureCopyRes(LinkProblem.IDLE_TIMEOUT)
        assertEquals(R.string.carlink_home_error_idle_title, title)
        assertEquals(R.string.carlink_home_error_idle_body, body)
        assertNotEquals(failureCopyRes(LinkProblem.LINK_TOO_WEAK), failureCopyRes(LinkProblem.IDLE_TIMEOUT))
    }

    @Test fun aReconnectAfterAnIdleTimeoutCarriesItsOwnReasonOnTheSamePath() {
        val request = SessionRequest(Engine.ANDROID_AUTO, Transport.WIRELESS, "AA:BB:CC:00:00:02", "Pixel")
        val retry = SessionState.Phase.Retrying(1, FailureReason.IDLE_TIMEOUT, ProgressStage.WAITING_FOR_PHONE, "no data from the phone for 15 s")
        val state = SessionState.Active(request, WirelessPath.CAR_HOTSPOT, 2, retry, null)
        assertEquals(LinkNotice(LinkNoticeKind.RETRYING, reason = LinkProblem.IDLE_TIMEOUT), state.toLinkState().notice)
    }
}

package com.carlink.app.ui.diagnostics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.app.R
import com.carlink.app.ui.theme.CarLinkTheme
import com.carlink.app.ui.theme.ThemeMode
import com.carlink.app.ui.theme.UiProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1920dp-h720dp-land-mdpi")
class FullLogDialogTest {
    @get:Rule val rule = createComposeRule()

    private val log = "2027-01-01 08:30:00.000  AA I  Connected to the phone"
    private var copies = 0
    private var closes = 0
    private var retries = 0
    private var reports = 0

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(ui: FullLogQrUi = previewFullLogReady(), profile: UiProfile = UiProfile.CAR,
                     preview: FullLogPreview = FullLogPreview.Shown(log)) {
        rule.setContent {
            CarLinkTheme(profile = profile, themeMode = ThemeMode.DARK) {
                FullLogQrSheet(ui,
                    onRetry = { retries++ },
                    onReport = { reports++ },
                    onCopyLog = { copies++ },
                    onDone = { closes++ },
                    log = preview)
            }
        }
    }

    // The dialog surface swallows taps, so look inside its merged accessibility node.
    private inner class Nodes {
        fun onNodeWithTag(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
        fun onNodeWithText(value: String) = rule.onNodeWithText(value, useUnmergedTree = true)
        fun onNode(matcher: androidx.compose.ui.test.SemanticsMatcher) = rule.onNode(matcher, useUnmergedTree = true)
    }
    private val nodes = Nodes()

    @Test fun wideScreenShowsTheLogBesideTheQrCodeAndKeepsBothActions() {
        show()
        val qr = nodes.onNodeWithTag("carlink_full_log_qr").assertIsDisplayed().getBoundsInRoot()
        val panel = nodes.onNodeWithTag("carlink_full_log_preview").assertIsDisplayed().getBoundsInRoot()
        val dialog = nodes.onNodeWithTag("carlink_full_log_dialog").getBoundsInRoot()
        assertTrue("QR $qr, log $panel", qr.right <= panel.left)
        assertTrue("log $panel, dialog $dialog", panel.bottom <= dialog.bottom)
        nodes.onNodeWithText(log).assertIsDisplayed()
        nodes.onNodeWithText(text(R.string.carlink_diag_log_copy)).assertIsDisplayed().performClick()
        assertEquals(1, copies)
        assertEquals(0, closes)
        nodes.onNodeWithText(text(R.string.carlink_report_done)).assertIsDisplayed().performClick()
        assertEquals(1, closes)
    }

    @Test
    @Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w1920dp-h720dp-land-mdpi")
    fun arabicPutsTheQrCodeOnTheRight() {
        show()
        val qr = nodes.onNodeWithTag("carlink_full_log_qr").assertIsDisplayed().getBoundsInRoot()
        val panel = nodes.onNodeWithTag("carlink_full_log_preview").assertIsDisplayed().getBoundsInRoot()
        assertTrue("QR $qr, log $panel", qr.left >= panel.right)
        nodes.onNodeWithText(text(R.string.carlink_report_done)).assertIsDisplayed()
        nodes.onNodeWithText(text(R.string.carlink_diag_log_copy)).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w400dp-h860dp-port-mdpi")
    fun portraitPutsTheLogBelowTheQrCode() {
        show(profile = UiProfile.HANDHELD)
        val qr = nodes.onNodeWithTag("carlink_full_log_qr").assertIsDisplayed().getBoundsInRoot()
        val panel = nodes.onNodeWithTag("carlink_full_log_preview").getBoundsInRoot()
        assertTrue("QR $qr, log $panel", panel.top >= qr.bottom)
        nodes.onNodeWithText(text(R.string.carlink_report_done)).assertIsDisplayed()
    }

    @Test fun showsLoadingWhileTheLogIsPrepared() {
        show(preview = FullLogPreview.Loading)
        nodes.onNodeWithText(text(R.string.carlink_fulllog_preparing)).assertIsDisplayed()
    }

    @Test fun noNetworkKeepsRetryReportCopyAndClose() {
        show(ui = FullLogQrUi.NoNetwork)
        nodes.onNodeWithText(text(R.string.carlink_fulllog_retry)).performClick()
        nodes.onNodeWithText(text(R.string.carlink_report_action)).performClick()
        nodes.onNodeWithText(text(R.string.carlink_diag_log_copy)).performClick()
        nodes.onNode(
            androidx.compose.ui.test.hasContentDescription(text(R.string.carlink_about_close))
        ).performClick()
        assertEquals(1, retries)
        assertEquals(1, reports)
        assertEquals(1, copies)
        assertEquals(1, closes)
    }
}

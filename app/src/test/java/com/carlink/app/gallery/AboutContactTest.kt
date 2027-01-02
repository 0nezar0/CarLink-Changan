package com.carlink.app.gallery

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.carlink.app.R
import com.carlink.app.ui.about.AboutContent
import com.carlink.app.ui.about.previewFacts
import com.carlink.app.ui.components.ltr
import com.carlink.app.ui.theme.CarLinkTheme
import com.carlink.app.ui.theme.ThemeMode
import com.carlink.app.ui.theme.UiProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.test.core.app.ApplicationProvider
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w1920dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutContactTest {
    private val rule = createAndroidComposeRule<ComponentActivity>()

    // Stop looping animations before the screen starts, as the gallery does.
    private val stillPictures = object : ExternalResource() {
        private var previous = 1f
        override fun before() {
            val resolver = RuntimeEnvironment.getApplication().contentResolver
            previous = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        }
        override fun after() {
            Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, previous)
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(stillPictures).around(rule)

    @Test fun aboutShowsTheSupportEmailAndOpensIt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("حول", app.getString(R.string.carlink_about_title))
        assertEquals(View.LAYOUT_DIRECTION_RTL, app.resources.configuration.layoutDirection)

        // Ordinary test runs advance a fixed number of frames; screenshot capture drives its own scrolling.
        val manualClock = System.getProperty("carlink.screenshots") != "true"
        if (manualClock) rule.mainClock.autoAdvance = false
        rule.setContent {
            CarLinkTheme(profile = UiProfile.CAR, themeMode = ThemeMode.DARK) {
                AboutContent(previewFacts, onBack = {})
            }
        }
        if (manualClock) repeat(4) {
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
        }
        val identity = rule.onNodeWithText("CarLinkBox", useUnmergedTree = true).fetchSemanticsNode()
        val developer = rule.onNodeWithText("نزار الحازمي", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("Arabic About puts the first pane on the right",
            identity.positionInRoot.x > developer.positionInRoot.x)

        val recording = System.getProperty("carlink.screenshots") == "true"
        val contact = rule.onNodeWithText(ltr("alhazmi.n.car@gmail.com"), useUnmergedTree = true)
        contact.assertExists()
        rule.onNodeWithText(ltr("0nezar0@users.noreply.github.com"), useUnmergedTree = true).assertDoesNotExist()

        // Scrolling the whole page is only needed to frame the screenshot.
        if (recording) {
            contact.performScrollTo()
            // Move the contact card up from the bottom edge so the whole card is in view.
            var pane = contact.fetchSemanticsNode().parent
            while (pane != null && !pane.config.contains(SemanticsActions.ScrollBy)) pane = pane.parent
            val offset = contact.fetchSemanticsNode().positionInRoot.y - 360f
            val scroll = pane?.config?.get(SemanticsActions.ScrollBy)?.action
            if (scroll != null) rule.runOnIdle { scroll(0f, offset) }
            rule.waitForIdle()
            contact.assertIsDisplayed()
        }

        if (System.getProperty("carlink.screenshots") == "true") {
            rule.runOnIdle {
                val view = rule.activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                assertEquals(1920, bitmap.width)
                assertEquals(720, bitmap.height)
                val file = File(System.getProperty("carlink.repoRoot"), "docs/screenshots/about/about_contact_cs75-1920x720_dark_ar.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }

        while (shadowOf(app).nextStartedActivity != null) { }
        var clickable: androidx.compose.ui.semantics.SemanticsNode? = rule.onNodeWithText(ltr("alhazmi.n.car@gmail.com")).fetchSemanticsNode()
        while (clickable != null && !clickable.config.contains(SemanticsActions.OnClick)) clickable = clickable.parent
        val click = checkNotNull(clickable?.config?.get(SemanticsActions.OnClick)?.action)
        rule.runOnIdle { assertTrue(click()) }
        val intent = checkNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("mailto:alhazmi.n.car@gmail.com", intent.dataString)
    }
}

package com.carlink.app.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.carlink.app.R
import com.carlink.app.ui.about.AboutContent
import com.carlink.app.ui.about.previewFacts
import com.carlink.app.ui.theme.CarLinkTheme
import com.carlink.app.ui.theme.ThemeMode
import com.carlink.app.ui.theme.UiProfile
import java.io.File
import org.junit.Assume
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w400dp-h860dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class AboutUpstreamCreditScreenshotTest {
    companion object {
        @ClassRule @JvmField
        val onlyWhenRecording: TestRule = TestRule { base, _ ->
            object : Statement() {
                override fun evaluate() {
                    Assume.assumeTrue(System.getProperty("carlink.screenshots") == "true")
                    base.evaluate()
                }
            }
        }
    }

    protected open val profile = UiProfile.HANDHELD
    protected open val imageName = "about_upstream_credit_phone-portrait_dark_ar.png"
    private val rule = createAndroidComposeRule<ComponentActivity>()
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

    @Test fun recordArabicThanksCard() {
        val areas = System.getProperty("carlink.gallery.areas")
        Assume.assumeTrue(areas == null || areas.split(',').map { it.trim() }.contains("about"))
        val only = System.getProperty("carlink.screenshots.only").orEmpty()
        Assume.assumeTrue(only.isBlank() || only.toRegex().containsMatchIn(imageName))

        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            CarLinkTheme(profile = profile, themeMode = ThemeMode.DARK) {
                AboutContent(previewFacts, onBack = {})
            }
        }
        val body = rule.onNodeWithText(context.getString(R.string.carlink_about_thanks_body,
            com.carlink.app.ui.components.ltr("F-e-n-y-x")), useUnmergedTree = true)
        val view = rule.activity.window.decorView
        val node = body.fetchSemanticsNode()
        var pane = node.parent
        while (pane != null && !pane.config.contains(SemanticsActions.ScrollBy)) pane = pane.parent
        val scroll = pane?.config?.get(SemanticsActions.ScrollBy)?.action
        if (scroll != null) rule.runOnIdle { scroll(0f, node.positionInRoot.y - view.height * 0.16f) }
        rule.waitForIdle()
        body.assertIsDisplayed()
        rule.onNodeWithText("CarLink · F-e-n-y-x", useUnmergedTree = true).assertIsDisplayed()

        rule.runOnIdle {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File(System.getProperty("carlink.repoRoot"), "docs/screenshots/about/$imageName")
            file.parentFile!!.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w1920dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutUpstreamCreditCarScreenshotTest : AboutUpstreamCreditScreenshotTest() {
    override val profile = UiProfile.CAR
    override val imageName = "about_upstream_credit_cs75-1920x720_dark_ar.png"
}

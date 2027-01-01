package com.carlink.app.ui.about

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.carlink.app.R
import com.carlink.app.ui.components.ltr
import com.carlink.app.diagnostics.AppInfo
import com.carlink.app.ui.theme.CarLinkTheme
import com.carlink.app.ui.theme.ThemeMode
import com.carlink.app.ui.theme.UiProfile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w1920dp-h720dp-land-mdpi")
class AboutProjectTest {
    @get:Rule val rule = createComposeRule()

    private fun check(profile: UiProfile, scroll: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("تطوير وبرمجة: نزار الحازمي",
            context.getString(R.string.carlink_about_programming_credit))
        assertEquals("https://0nezar0.github.io/carlink-releases/box/", CARLINK_PROJECT_URL)
        rule.setContent {
            CarLinkTheme(profile = profile, themeMode = ThemeMode.DARK) { AboutContent(previewFacts, onBack = {}) }
        }
        assertEquals("CarLink Box", context.getString(R.string.carlink_about_project_title))
        assertEquals("امسح الرمز لزيارة صفحة النسخة", context.getString(R.string.carlink_about_project_qr))
        // The identity section above the card shows the same product name.
        val titles = rule.onAllNodesWithText(context.getString(R.string.carlink_about_project_title))
        assertEquals(2, titles.fetchSemanticsNodes().size)
        val title = titles[1]
        assertEquals("يدعم قطعة الأوتوكيت (AutoKit) وقطعة البوكس (AI Box)",
            context.getString(R.string.carlink_about_project_adapters))
        val adapters = rule.onNodeWithText(context.getString(R.string.carlink_about_project_adapters)
            .replace("(AutoKit)", ltr("(AutoKit)")).replace("(AI Box)", ltr("(AI\u00A0Box)")))
        val credit = rule.onNodeWithText(context.getString(R.string.carlink_about_programming_credit))
        val caption = rule.onNodeWithText(context.getString(R.string.carlink_about_project_qr), useUnmergedTree = true)
        val code = rule.onNodeWithContentDescription(
            context.getString(R.string.carlink_about_qr_a11y, "0nezar0.github.io/carlink-releases/box/"),
            useUnmergedTree = true)
        for (node in listOf(title, adapters, credit, code, caption)) {
            if (scroll) node.performScrollTo()
            node.assertIsDisplayed()
        }
        rule.onNodeWithText(context.getString(R.string.carlink_about_thanks_body, ltr(AppInfo.ORIGINAL_CARLINK_AUTHOR)))
            .assertExists()
        rule.onNodeWithText(context.getString(R.string.carlink_about_edition_credit)).assertExists()
        rule.onNodeWithContentDescription(
            context.getString(R.string.carlink_about_qr_a11y, AppInfo.ORIGINAL_CARLINK_SOURCE.removePrefix("https://")),
            useUnmergedTree = true).assertExists()
    }

    @Test fun carShowsThisEditionsCreditAndProjectCode() = check(UiProfile.CAR, scroll = false)

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h480dp-land-mdpi")
    fun smallHeadUnitShowsThisEditionsCreditAndProjectCode() = check(UiProfile.CAR, scroll = false)

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w400dp-h860dp-port-xxhdpi")
    fun phoneShowsThisEditionsCreditAndProjectCode() = check(UiProfile.HANDHELD, scroll = true)
}

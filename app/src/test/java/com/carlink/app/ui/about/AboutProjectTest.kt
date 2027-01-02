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
        assertEquals("المطور", context.getString(R.string.carlink_about_developer_label))
        assertEquals("nezar alhazmi", context.getString(R.string.carlink_about_developer_name))
        assertEquals("https://0nezar0.github.io/carlink-releases/box/", CARLINK_PROJECT_URL)
        rule.setContent {
            CarLinkTheme(profile = profile, themeMode = ThemeMode.DARK) { AboutContent(previewFacts, onBack = {}) }
        }
        assertEquals("CarLinkBox", context.getString(R.string.carlink_box_app_name))
        assertEquals("امسح الرمز لصفحة التنزيل والتحديثات", context.getString(R.string.carlink_about_project_qr))
        // The product name belongs to the identity section only.
        val titles = rule.onAllNodesWithText("CarLinkBox")
        assertEquals(1, titles.fetchSemanticsNodes().size)
        val label = rule.onNodeWithText("المطور")
        val title = rule.onNodeWithText(ltr(context.getString(R.string.carlink_about_developer_name)))
        assertEquals("0nezar0", context.getString(R.string.carlink_about_developer_nickname))
        val nickname = rule.onNodeWithText(ltr("0nezar0"))
        assertEquals("يعمل مباشرة على شاشة السيارة، ويدعم قطعة AutoKit وقطعة AI Box.",
            context.getString(R.string.carlink_about_project_adapters))
        val adapters = rule.onNodeWithText(context.getString(R.string.carlink_about_project_adapters)
            .replace("(AutoKit)", ltr("(AutoKit)")).replace("(AI Box)", ltr("(AI\u00A0Box)")))
        val caption = rule.onNodeWithText(context.getString(R.string.carlink_about_project_qr), useUnmergedTree = true)
        assertEquals("CarLinkBox · 0nezar0", context.getString(R.string.carlink_about_project_qr_caption))
        val nameCaption = rule.onNodeWithText(ltr("CarLinkBox · 0nezar0"), useUnmergedTree = true)
        val pageLink = rule.onNodeWithText(ltr("0nezar0.github.io/carlink-releases/box/"), useUnmergedTree = true)
        val code = rule.onNodeWithContentDescription(
            context.getString(R.string.carlink_about_qr_a11y, "0nezar0.github.io/carlink-releases/box/"),
            useUnmergedTree = true)
        for (node in listOf(label, title, nickname, adapters, code, nameCaption, pageLink, caption)) {
            if (scroll) node.performScrollTo()
            node.assertIsDisplayed()
        }
        rule.onNodeWithText(context.getString(R.string.carlink_about_thanks_body, ltr("F-e-n-y-x")))
            .assertExists()
        // The Changan edition credit line was removed: the developer card already names him.
        rule.onNodeWithText("نسخة شانجان", substring = true).assertDoesNotExist()
        rule.onNodeWithText("CS75 Plus", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription(
            context.getString(R.string.carlink_about_qr_a11y, "github.com/F-e-n-y-x/CarLink"),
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

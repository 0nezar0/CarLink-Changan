package com.carlink.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The actual HomeStage must place (not simply compose) the dial in a constrained portrait viewport. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w420dp-h840dp-port-mdpi")
class HomePortraitStageLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun dialVisibleEvenWhenHeroAndStatusNeedMoreThanViewport() {
        rule.setContent {
            HomeStage(
                modifier = Modifier.size(300.dp),
                landscape = false,
                statusGap = 16.dp,
                columnGap = 24.dp,
                dialMin = 300.dp,
                dialMax = 560.dp,
                portraitDialMin = 160.dp,
                copy = { dense, _ ->
                    Box(Modifier.fillMaxWidth().height(if (dense) 330.dp else 460.dp))
                },
                panel = { Box(Modifier.fillMaxWidth().height(88.dp)) },
                strip = { Box(Modifier.fillMaxWidth().height(40.dp)) },
                dial = { Box(Modifier.fillMaxSize().testTag("portraitDial")) },
            )
        }
        rule.onNodeWithTag("portraitDial")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(138.dp)
    }
}

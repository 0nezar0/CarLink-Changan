package com.carlink.app.gallery

import com.carlink.app.ui.about.AboutContactTest
import org.junit.Assume
import org.junit.ClassRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.junit.rules.TestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screenshot workflow runs only the gallery package. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w1920dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutContactScreenshotTest : AboutContactTest() {
    companion object {
        // Do not launch an activity before the earlier ordinary tests when no screenshots are recorded.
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
}

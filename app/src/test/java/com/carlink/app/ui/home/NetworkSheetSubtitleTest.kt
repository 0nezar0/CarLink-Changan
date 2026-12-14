package com.carlink.app.ui.home

import android.app.Application
import com.carlink.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Home's and Settings' connection-type sheets open with the same sentence, which no longer mentions the retired Head unit server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class NetworkSheetSubtitleTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun englishBodyDoesNotMentionTheHeadUnitServer() {
        val body = app.getString(R.string.carlink_settings_method_sheet_body)
        assertEquals("Bluetooth starts the connection; the picture and sound then travel over Wi-Fi.", body)
        assertFalse(body.contains("server", ignoreCase = true))
    }

    @Test @Config(qualifiers = "ar") fun arabicBodyDoesNotMentionTheHeadUnitServer() {
        assertFalse(app.getString(R.string.carlink_settings_method_sheet_body).contains("خادم"))
    }

    @Test fun nowUsingNamesThePath() = assertEquals("Now using: Car hotspot.", app.getString(R.string.carlink_home_network_using, "Car hotspot"))

    @Test fun theOldSelfContainedHomeSentenceIsGone() =
        assertEquals(0, app.resources.getIdentifier("carlink_home_network_sheet_now", "string", app.packageName))
}

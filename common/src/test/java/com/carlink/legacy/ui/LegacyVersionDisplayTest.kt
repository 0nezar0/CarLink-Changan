package com.carlink.legacy.ui

import android.content.res.Configuration
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LegacyVersionDisplayTest {
    @Test fun settingsShowTheVersionNameWithoutAddingAnotherPrefix() {
        val layout = File("src/main/java/com/carlink/legacy/ui/CarLinkSettingsLayout.kt").readText()
        val dollar = '$'
        val shown = dollar + "{BuildConfig.CARLINK_LEGACY_VERSION_NAME} (" + dollar + "{BuildConfig.CARLINK_LEGACY_VERSION_CODE})"
        val quote = '"'
        assertTrue(layout.contains("value = " + quote + shown + quote))
        assertFalse(layout.contains("value = " + quote + "v" + shown + quote))
    }

    @Test fun aboutShowsTheNamedVersionInEnglishAndArabic() {
        val base = RuntimeEnvironment.getApplication()
        val en = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(Locale.ENGLISH) })
        assertEquals("Version Lite v1.0.2 (19022)", en.getString(R.string.carlink_legacy_about_version, "Lite v1.0.2", 19022))
        val ar = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(Locale("ar")) })
        assertTrue(ar.getString(R.string.carlink_legacy_about_version, "Lite v1.0.2", 19022).startsWith("الإصدار Lite v1.0.2 ("))
    }
}

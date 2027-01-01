package com.carlink.legacy.ui

import android.content.Context
import android.content.res.Configuration
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/** Lite rows that do the same job as a main-edition row show the main edition's label and detail. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LegacyModernLabelsTest {
    private val layout = File("src/main/java/com/carlink/legacy/ui/CarLinkSettingsLayout.kt").readText()

    private val renamed = mapOf(
        "frame_rate" to "carlink_advanced_cp_fps_title",
        "adapt_pip_resolution" to "carlink_advanced_cp_adapt_pip_title",
        "adapt_pip_resolution_description" to "carlink_advanced_cp_adapt_pip_description",
        "efficient_video" to "carlink_advanced_cp_hevc_title",
        "use_hevc_leave_off_for_the_widest_head_unit_compatibility" to "carlink_advanced_cp_hevc_description",
        "smooth_video" to "carlink_advanced_cp_smooth_title",
        "smooth_video_description" to "carlink_advanced_cp_smooth_description",
        "main_buffered_audio" to "carlink_advanced_cp_buffered_music_title",
        "main_buffered_audio_description" to "carlink_advanced_cp_buffered_music_description",
        "call_echo_cancellation" to "carlink_advanced_cp_echo_title",
        "call_echo_cancellation_description" to "carlink_advanced_cp_echo_description",
        "call_voice_filter" to "carlink_advanced_cp_voice_title",
        "call_voice_filter_description" to "carlink_advanced_cp_voice_description",
    )

    @Test fun matchingRowsUseTheMainEditionStrings() {
        for ((old, modern) in renamed) {
            assertFalse("$old is still shown", Regex("R\\.string\\.$old\\b").containsMatchIn(layout))
            assert(Regex("R\\.string\\.$modern\\b").containsMatchIn(layout)) { "$modern is not used" }
        }
    }

    @Test fun arabicLabelsAreTheMainEditions() {
        val base = RuntimeEnvironment.getApplication()
        val cfg = Configuration(base.resources.configuration).apply { setLocale(Locale("ar")) }
        val ar: Context = base.createConfigurationContext(cfg)
        assertEquals("معدّل الإطارات", ar.getString(R.string.carlink_advanced_cp_fps_title))
        assertEquals("إعادة ضبط الدقّة عند تقسيم الشاشة", ar.getString(R.string.carlink_advanced_cp_adapt_pip_title))
        assertEquals("ترميز الفيديو عالي الكفاءة (HEVC)", ar.getString(R.string.carlink_advanced_cp_hevc_title))
        assertEquals("عرض فيديو أكثر سلاسة (تجريبي)", ar.getString(R.string.carlink_advanced_cp_smooth_title))
        assertEquals("التخزين المؤقّت للموسيقى", ar.getString(R.string.carlink_advanced_cp_buffered_music_title))
        assertEquals("إلغاء صدى المكالمات", ar.getString(R.string.carlink_advanced_cp_echo_title))
        assertEquals("تحسين وضوح صوت المكالمات", ar.getString(R.string.carlink_advanced_cp_voice_title))
        assertEquals("إخراج الفيديو المباشر", ar.getString(R.string.carlink_advanced_cp_direct_output_title))
    }
}

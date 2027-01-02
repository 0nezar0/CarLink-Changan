package com.carlink.app.ui.settings

import com.carlink.core.settings.SettingsCategory
import com.carlink.core.settings.CarBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Cs75SettingsCategoryTest {
    @Test fun brandSpecificCategoryFollowsGeneral() {
        val withCs75 = categoryOrder(CarBrand.CHANGAN_CS75_PLUS)
        val without = categoryOrder(CarBrand.TOYOTA)
        assertEquals(SettingsCategory.CONNECTION, withCs75.first())
        assertEquals(SettingsCategory.GENERAL, withCs75[withCs75.lastIndex - 1])
        assertEquals(SettingsCategory.CHANGAN_CS75, withCs75.last())
        assertFalse(SettingsCategory.ADDED_FEATURES in withCs75)
        assertEquals(SettingsCategory.CONNECTION, without.first())
        assertEquals(SettingsCategory.GENERAL, without[without.lastIndex - 1])
        assertEquals(SettingsCategory.ADDED_FEATURES, without.last())
        assertFalse(SettingsCategory.CHANGAN_CS75 in without)
        assertEquals(withCs75.dropLast(1), without.dropLast(1))
    }

    // One tab per box, directly after Connection; all other categories retain their order.
    @Test fun eachBoxHasItsOwnTabUnderConnection() {
        for (brand in listOf(CarBrand.CHANGAN_CS75_PLUS, CarBrand.TOYOTA, null)) {
            val with = categoryOrder(brand, boxes = true)
            val without = categoryOrder(brand)
            assertEquals(listOf(SettingsCategory.CONNECTION, SettingsCategory.AUTOKIT, SettingsCategory.AI_BOX), with.take(3))
            assertFalse(SettingsCategory.BOXES in with)
            assertFalse(SettingsCategory.BOXES in without)
            assertFalse(SettingsCategory.AUTOKIT in without)
            assertFalse(SettingsCategory.AI_BOX in without)
            assertEquals(without, with - SettingsCategory.AUTOKIT - SettingsCategory.AI_BOX)
        }
    }

    @Test fun separateBoxTabsOnlyExposeTheirOwnExistingSettings() {
        fun source(name: String): String {
            val path = "src/main/java/com/carlink/app/ui/settings/$name.kt"
            return (File(path).takeIf { it.isFile } ?: File("app/$path")).readText()
        }
        val box = source("BoxSettingsCard")
        val ai = box.substringAfter("if (showAiBox) GlassGroup").substringBefore("if (showAutoKit) GlassGroup")
        val kit = box.substringAfter("if (showAutoKit) GlassGroup").substringBefore("if (sheet ==")
        for (setting in listOf("carlink_box_aibox_enable", "carlink_box_fps", "carlink_box_codec", "carlink_box_adb", "carlink_box_guard")) {
            assertTrue(setting, setting in ai)
        }
        for (setting in listOf("carlink_box_autokit_enable", "carlink_box_floating", "carlink_box_fps", "carlink_box_autokit_open", "carlink_box_carplay_size", "carlink_box_aa_dpi", "carlink_box_call_level", "carlink_box_mic_level", "carlink_box_codec", "carlink_box_info_title")) {
            assertTrue(setting, setting in kit)
        }
        assertFalse("carlink_box_autokit_enable" in ai)
        assertFalse("carlink_box_aibox_enable" in kit)
        assertTrue("aibox-carplay-delay" in ai)
        assertFalse("aibox-carplay-delay" in kit)
        assertTrue("carlink_box_aibox_carplay_delay_detail" in ai)
        assertTrue("AiBoxCarPlayMediaDelay.write" in box)
        assertFalse("EssentialSheet.AUDIO_DELAY" in ai)
        assertTrue("if (showAiBox) LaunchedEffect(aiBoxOn)" in box)
        val pages = source("SettingsPages")
        assertTrue("SettingsCategory.AUTOKIT -> BoxSettingsCard(showAiBox = false)" in pages)
        assertTrue("SettingsCategory.AI_BOX -> BoxSettingsCard(showAutoKit = false)" in pages)
        assertTrue(SettingsCategory.AI_BOX.title != SettingsCategory.AUTOKIT.title)
    }

    @Test fun boxTabLabelsArePresentInAllSupportedLocales() {
        val root = File("src/main/res").takeIf { it.isDirectory } ?: File("app/src/main/res")
        for (locale in listOf("values", "values-ar", "values-de", "values-es", "values-fr", "values-hu", "values-it", "values-ms", "values-pt", "values-tr", "values-zh-rCN")) {
            val text = File(root, "$locale/carlink_strings_settings.xml").readText()
            assertTrue("$locale missing AI Box delay explanation", Regex("""<string name="carlink_box_aibox_carplay_delay_detail">[^<]+</string>""").containsMatchIn(text))
            for (key in listOf("autokit", "ai_box", "autokit_summary", "ai_box_summary")) {
                assertTrue("$locale missing $key", Regex("""<string name="carlink_settings_cat_$key">[^<]+</string>""").containsMatchIn(text))
            }
        }
    }

    // CarLink 10182 (owner's request): the CS75 tab carries the same title as other cars' Extra features.
    @Test fun cs75TabIsTitledExtraFeatures() {
        assertEquals(SettingsCategory.ADDED_FEATURES.title, SettingsCategory.CHANGAN_CS75.title)
    }

    @Test fun everyNonCs75BrandGetsSharedAddedFeaturesCategory() {
        for (brand in CarBrand.entries.filterNot { it.isChanganCs75Plus }) {
            assertEquals("$brand should expose shared features", SettingsCategory.ADDED_FEATURES, categoryOrder(brand).last())
        }
        assertEquals(SettingsCategory.ADDED_FEATURES, categoryOrder(null).last())
    }

    @Test fun arabicAddedFeaturesTitleIsExact() {
        val xml = File("src/main/res/values-ar/carlink_strings_settings.xml").takeIf { it.isFile }
            ?: File("../src/main/res/values-ar/carlink_strings_settings.xml")
        val match = Regex("""<string name="carlink_settings_cat_added_features">([^<]+)</string>""").find(xml.readText())
            ?: error("missing carlink_settings_cat_added_features")
        assertEquals("مزايا إضافية", match.groupValues[1])
    }

    @Test fun arabicCs75TitlesIsolateTheLatinSegment() {
        val xml = File("src/main/res/values-ar/carlink_strings_settings.xml").takeIf { it.isFile }
            ?: File("../src/main/res/values-ar/carlink_strings_settings.xml")
        val text = xml.readText()
        // XML source uses the \u2068 escape; either the escape or the real isolate is fine.
        val fsi = "\\u2068"
        val pdi = "\\u2069"
        val isolated = fsi + "CS75 Plus 2023-2022" + pdi
        val isolatedChar = "⁨CS75 Plus 2023-2022⁩"
        for (name in listOf(
            "carlink_settings_group_changan",
            "carlink_settings_car_brand_cs75",
        )) {
            val match = Regex("""<string name="$name">([^<]+)</string>""").find(text)
                ?: error("missing $name")
            val value = match.groupValues[1]
            assertTrue(
                "$name must wrap the Latin model in FSI/PDI: $value",
                value.contains(isolated) || value.contains(isolatedChar),
            )
        }
    }

    @Test fun arabicFirstLaunchQuestionIsExact() {
        val xml = File("src/main/res/values-ar/carlink_strings_settings.xml").takeIf { it.isFile }
            ?: File("../src/main/res/values-ar/carlink_strings_settings.xml")
        val match = Regex("""<string name="carlink_cs75_first_launch_title">([^<]+)</string>""").find(xml.readText())
            ?: error("missing carlink_cs75_first_launch_title")
        // CarLink 10187 (owner's wording): the question names no model; the body and the Yes button carry it.
        assertEquals("ما نوع سيارتك؟", match.groupValues[1])
        // The Latin model stays isolated (FSI/PDI) so it reads correctly inside the Arabic sentence.
        val body = Regex("""<string name="carlink_cs75_first_launch_body">([^<]+)</string>""").find(xml.readText())
            ?: error("missing carlink_cs75_first_launch_body")
        assertTrue(body.groupValues[1].contains("\\u2068CS75 Plus 2023\\u2069"))
    }

    @Test fun arabicExperimentalTagIsExact() {
        val xml = File("src/main/res/values-ar/carlink_strings_settings.xml").takeIf { it.isFile }
            ?: File("../src/main/res/values-ar/carlink_strings_settings.xml")
        val match = Regex("""<string name="carlink_settings_experimental_tag">([^<]+)</string>""").find(xml.readText())
            ?: error("missing carlink_settings_experimental_tag")
        assertEquals("تجريبي", match.groupValues[1])
    }
}

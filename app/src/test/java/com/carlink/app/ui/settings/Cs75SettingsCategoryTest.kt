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

    // The owner asked for one tab per box, directly under Connection: AutoKit, then AI Box.
    @Test fun eachBoxHasItsOwnTabUnderConnection() {
        for (brand in listOf(CarBrand.CHANGAN_CS75_PLUS, CarBrand.TOYOTA, null)) {
            val with = categoryOrder(brand, boxes = true)
            val without = categoryOrder(brand)
            assertEquals(listOf(SettingsCategory.CONNECTION, SettingsCategory.AUTOKIT, SettingsCategory.AI_BOX), with.take(3))
            assertFalse(SettingsCategory.BOXES in with)
            assertEquals(without, with - SettingsCategory.AUTOKIT - SettingsCategory.AI_BOX)
        }
    }

    // The AI Box tab keeps every AI Box setting, including its call audio and microphone levels.
    @Test fun aiBoxTabShowsCallAudioAndMicrophone() {
        val src = File("src/main/java/com/carlink/app/ui/settings/BoxSettingsCard.kt").takeIf { it.isFile }
            ?: File("app/src/main/java/com/carlink/app/ui/settings/BoxSettingsCard.kt")
        val text = src.readText()
        val aiBox = text.substring(text.indexOf("if (showAiBox) GlassGroup"), text.indexOf("if (showAutoKit) GlassGroup"))
        assertTrue("call audio", "aibox-cp-call" in aiBox)
        assertTrue("CarPlay microphone", "aibox-cp-mic" in aiBox)
        assertTrue("Android Auto microphone", "sheet = \"aibox-mic\"" in aiBox)
        assertTrue("AI Box support switch stays", "carlink_box_aibox_enable" in aiBox)
        assertTrue("audio delay", "carlink_settings_audio_delay" in aiBox && "EssentialSheet.AUDIO_DELAY" in aiBox)
        assertTrue("Android Auto audio buffer for the Android mode", "aa_audio_buffer" in aiBox && "if (aiBoxAndroidMode)" in aiBox)
        val pages = (File("src/main/java/com/carlink/app/ui/settings/SettingsPages.kt").takeIf { it.isFile }
            ?: File("app/src/main/java/com/carlink/app/ui/settings/SettingsPages.kt")).readText()
        assertTrue(SettingsCategory.AI_BOX.title != SettingsCategory.AUTOKIT.title)
        assertTrue("SettingsCategory.AI_BOX -> BoxSettingsCard(showAutoKit = false)" in pages)
        assertTrue("SettingsCategory.AUTOKIT -> BoxSettingsCard(showAiBox = false)" in pages)
        assertTrue("audio delay wired to the shared setting", "audioDelay = ui.unified.audioDelay" in pages)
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

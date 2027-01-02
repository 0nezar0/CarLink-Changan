package com.carlink.app.ui.about

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutUpstreamCreditTest {
    private val folders = listOf("values", "values-ar", "values-de", "values-es", "values-fr",
        "values-hu", "values-it", "values-ms", "values-pt", "values-tr", "values-zh-rCN")

    private fun strings(folder: String): Map<String, String> {
        val root = File(checkNotNull(System.getProperty("carlink.repoRoot")))
        val file = File(root, "app/src/main/res/$folder/carlink_strings_diagnostics.xml")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("string")
        val result = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as org.w3c.dom.Element
            result[element.getAttribute("name")] = element.textContent
        }
        return result
    }

    @Test fun upstreamCreditsNameCarLinkInEveryLanguage() {
        val forbidden = Regex("""car\s*link[\s_-]*box|كارلينك\s*بوكس""", RegexOption.IGNORE_CASE)
        for (folder in folders) {
            val texts = strings(folder)
            val credits = mutableListOf("carlink_about_thanks_body", "carlink_about_thanks_qr",
                "carlink_about_credits_body", "carlink_about_credit_carlink")
            if (folder == "values") credits += "carlink_about_credit_carlink_name"
            for (key in credits) {
                val text = texts[key] ?: error("$folder is missing $key")
                assertTrue("$folder/$key should name CarLink: $text", text.contains("CarLink"))
                assertFalse("$folder/$key should not name CarLinkBox: $text", forbidden.containsMatchIn(text))
            }
            // The Hungarian Changan notice used "CarLink" before this credit fix.
            val own = if (folder == "values-hu") listOf("carlink_about_thanks_builds_on")
                else listOf("carlink_about_thanks_builds_on", "carlink_about_changan_notice")
            for (key in own) {
                val text = texts[key] ?: error("$folder is missing $key")
                assertTrue("$folder/$key should keep CarLinkBox: $text", text.contains("CarLinkBox"))
            }
        }
        val arabic = strings("values-ar")
        assertEquals("شكر خاص لمطوّر CarLink %1\$s على هذا العمل الرائع.", arabic["carlink_about_thanks_body"])
        assertEquals("CarLink · F-e-n-y-x", arabic["carlink_about_thanks_qr"])
    }
}

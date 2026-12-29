package com.shilapi.xcertplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SettingsTranslationsTest {
    private val res = File("src/main/res")
    private val placeholder = Regex("%(?:\\d+\\$)?[+-]?\\d*(?:\\.\\d+)?[sdf]")
    private val carLinkLocales = listOf(
        "values-ar", "values-de", "values-es", "values-fr", "values-hu",
        "values-it", "values-ms", "values-pt", "values-tr", "values-zh-rCN",
    )

    @Test fun everyStringIsTranslatedWithTheSamePlaceholders() {
        // 1. Base DiPlay engine strings (strings.xml + settings_strings.xml, excluding carlink_*.xml)
        val baseEngine = stringsIn(File(res, "values")) { !it.name.startsWith("carlink_") }
        val engineLocales = res.listFiles { file ->
            file.name.matches(Regex("values-[a-z]{2}(-r[A-Z]{2})?")) && File(file, "strings.xml").isFile
        }!!
        for (locale in engineLocales) {
            val translated = stringsIn(locale) { !it.name.startsWith("carlink_") }
            assertEquals(locale.name, emptySet<String>(), baseEngine.keys - translated.keys)
            for ((name, text) in baseEngine) {
                val translation = translated.getValue(name)
                assertTrue("${locale.name}/$name", translation.isNotBlank())
                assertEquals("${locale.name}/$name", placeholders(text), placeholders(translation))
            }
        }

        // 2. CarLink legacy strings (carlink_legacy_strings.xml) across all 11 CarLink locales
        val baseLegacy = stringsIn(File(res, "values")) { it.name == "carlink_legacy_strings.xml" }
        assertTrue("Expected carlink_legacy_strings.xml entries", baseLegacy.isNotEmpty())
        for (locName in carLinkLocales) {
            val dir = File(res, locName)
            assertTrue("Missing CarLink locale dir $locName", dir.isDirectory)
            val translated = stringsIn(dir) { it.name == "carlink_legacy_strings.xml" }
            assertEquals(locName, emptySet<String>(), baseLegacy.keys - translated.keys)
            for ((name, text) in baseLegacy) {
                val translation = translated.getValue(name)
                assertTrue("$locName/$name", translation.isNotBlank())
                assertEquals("$locName/$name", placeholders(text), placeholders(translation))
            }
        }

        // 3. All CarLink UI strings (carlink_*.xml) across all 11 CarLink locales
        val baseCarLink = stringsIn(File(res, "values")) { it.name.startsWith("carlink_") }
        for (locName in carLinkLocales) {
            val translated = stringsIn(File(res, locName)) { it.name.startsWith("carlink_") }
            assertEquals("$locName CarLink strings", emptySet<String>(), baseCarLink.keys - translated.keys)
            for ((name, text) in baseCarLink) {
                val translation = translated.getValue(name)
                assertTrue("$locName/$name", translation.isNotBlank())
                assertEquals("$locName/$name", placeholders(text), placeholders(translation))
            }
        }
    }

    @Test fun theHotspotInterfaceHelpNamesTheFieldByItsLabel() {
        val folders = res.listFiles { file ->
            file.name.matches(Regex("values(-[a-z]{2}(-r[A-Z]{2})?)?")) && File(file, "strings.xml").isFile
        }!!
        for (folder in folders) {
            val text = stringsIn(folder) { !it.name.startsWith("carlink_") }
            val fieldLabel = text.getValue("settings_hotspot_interface")
            val neededHelp = text.getValue("settings_hotspot_interface_needed_help")
            val notFoundHelp = text.getValue("connection_help_hotspot_interface_not_found")
            assertTrue("${folder.name}: $neededHelp", fieldLabel in neededHelp)
            assertTrue("${folder.name}: $notFoundHelp", fieldLabel in notFoundHelp)
        }
    }

    @Test fun noWifiServiceDiagnosticLinesSurviveRedactorUnchanged() {
        for (entered in listOf(true, false)) {
            val line = "generation=2 ${com.shilapi.xcertplay.network.ManualHotspotLines.noWifiService(entered)}"
            assertEquals(line, DiagnosticRedactor.redact(line))
        }
        val failureLine = "Could not establish MANUAL hotspot: ${com.shilapi.xcertplay.network.ManualHotspotLines.interfaceRequired()}"
        assertEquals(failureLine, DiagnosticRedactor.redact(failureLine))
    }

    private fun placeholders(text: String) = placeholder.findAll(text.replace("%%", "")).map { it.value }.sorted().toList()

    private fun stringsIn(folder: File, predicate: (File) -> Boolean): Map<String, String> = folder.listFiles { file ->
        file.isFile && file.extension == "xml" && !file.name.startsWith("._") && predicate(file)
    }!!
        .flatMap { file ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            (0 until nodes.length).mapNotNull { index ->
                val node = nodes.item(index)
                val translatable = node.attributes.getNamedItem("translatable")?.nodeValue
                if (translatable == "false") null
                else node.attributes.getNamedItem("name").nodeValue to node.textContent
            }
        }
        .toMap()
}

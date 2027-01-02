package com.carlink.legacy.update

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LegacyDiagnosticFolderStringsTest {
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null) {
            if (File(dir, "common/src/main/res/xml/apk_update_paths.xml").isFile) return dir
            dir = dir.parentFile
        }
        throw AssertionError("Repository root not found")
    }

    @Test fun everyLocaleNamesTheLiteReportFolder() {
        var found = 0
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (module in listOf("common", "autoreceiver", "mobile")) {
            val dirs = File(repoRoot(), module + "/src/main/res").listFiles().orEmpty()
                .filter { it.isDirectory && it.name.startsWith("values") }
            for (dir in dirs) {
                for (file in dir.listFiles().orEmpty().filter { it.extension == "xml" }) {
                    if (!file.readText().contains("CarLink")) continue
                    val doc = builder.parse(file)
                    val strings = doc.getElementsByTagName("string")
                    for (i in 0 until strings.length) {
                        val text = strings.item(i).textContent
                        assertFalse(file.path, text.contains("Download/CarLink Box") || text.contains("Downloads/CarLink Box"))
                        if (text.contains("Download/CarLinkBox Lite") || text.contains("Downloads/CarLinkBox Lite")) found++
                    }
                }
            }
        }
        assertTrue(found >= 17)
    }
}

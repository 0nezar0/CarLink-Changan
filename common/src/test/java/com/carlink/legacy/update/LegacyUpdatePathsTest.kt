package com.carlink.legacy.update

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LegacyUpdatePathsTest {
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null) {
            if (File(dir, "common/src/main/res/xml/apk_update_paths.xml").isFile) return dir
            dir = dir.parentFile
        }
        throw AssertionError("Repository root not found")
    }

    @Test fun installerCanShareNewAndPreviousUpdateFolders() {
        val file = File(repoRoot(), "common/src/main/res/xml/apk_update_paths.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.documentElement.childNodes
        val entries = mutableListOf<Triple<String, String, String>>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is org.w3c.dom.Element) {
                entries += Triple(node.tagName, node.getAttribute("name"), node.getAttribute("path"))
            }
        }
        assertEquals(entries.size, entries.map { it.second }.toSet().size)
        for ((tag, prefix) in listOf(
            "external-path" to "Download/",
            "external-files-path" to "Download/",
            "cache-path" to "updates/",
        )) {
            val paths = entries.filter { it.first == tag }.map { it.third }
            assertTrue(paths.contains(prefix + LegacyUpdateFiles.FOLDER_NAME + "/"))
            assertTrue(paths.contains(prefix + "CarLink Box Lite/"))
        }
        assertTrue(entries.any { it.first == "cache-path" && it.third == "carlink-updates/" })
    }

}

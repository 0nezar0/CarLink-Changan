package com.carlink.app.ui.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullLogPreviewTest {
    private fun entry(n: Int, text: String = "Event $n"): String =
        "2027-01-01 08:30:%02d.000  AA I  %s".format(java.util.Locale.US, n % 60, text)

    @Test fun showsOnlyConnectionEventsNewestFirstAndKeepsMultilineEntriesTogether() {
        val log = """
            CarLink report
            2027-01-01 00:00:00.000  header
            ${entry(1)}
            ${entry(2, "Failed connection")}
              continuation
            ${entry(3)}

            ==== System log (CarLink processes) ====
            ${entry(4, "System event")}
        """.trimIndent()
        assertEquals(
            listOf(entry(3), entry(2, "Failed connection"), "  continuation", entry(1)).joinToString("\n"),
            fullLogPreview(log),
        )
    }

    @Test fun hidesPrivateValuesBeforeShowingTheLog() {
        val log = listOf(
            entry(1, "peer 192.0.2.10 device aa:bb:cc:dd:ee:ff serial=TESTSERIAL123 password=demoSecret"),
            entry(2, "peer 2001:db8::1234"),
        ).joinToString("\n")
        val shown = fullLogPreview(log)
        for (privateValue in listOf("192.0.2.10", "aa:bb:cc:dd:ee:ff", "TESTSERIAL123", "demoSecret", "2001:db8::1234")) {
            assertFalse(shown, shown.contains(privateValue))
        }
        assertTrue(shown, shown.contains("****"))
    }

    @Test fun limitsThePreviewAndHandlesAnEmptyConnectionLog() {
        assertEquals("", fullLogPreview(listOf("CarLink report", "", "==== System log (CarLink processes) ====", entry(1)).joinToString(System.lineSeparator())))
        val many = (1..200).joinToString("\n") { entry(it) }
        val lines = fullLogPreview(many).lines()
        assertEquals(150, lines.size)
        assertEquals(entry(200), lines.first())
        assertEquals(entry(51), lines.last())
        assertTrue(fullLogPreview(entry(1, "x".repeat(40_000))).length <= 30_000)
    }
}

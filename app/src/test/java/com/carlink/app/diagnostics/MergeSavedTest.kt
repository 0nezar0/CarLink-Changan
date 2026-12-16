package com.carlink.app.diagnostics

import com.carlink.core.diagnostics.EventLog
import org.junit.Assert.assertEquals
import org.junit.Test

/** The export reads carlink.log whole: another process's later lines are not dropped. */
class MergeSavedTest {
    private fun e(t: Long, m: String) = EventLog.Entry(t, "CarLink", m)

    @Test fun anotherProcessesLaterLinesStay() {
        val saved = listOf(e(1, "a #s2 pid=10 proc=main"), e(5, "start #s1 pid=20 proc=main"), e(6, "b #s2 pid=10 proc=main"))
        val memory = listOf(e(1, "a #s2 pid=10 proc=main"), e(6, "b #s2 pid=10 proc=main"), e(9, "c #s2 pid=10 proc=main"))
        assertEquals(
            listOf("a #s2 pid=10 proc=main", "start #s1 pid=20 proc=main", "b #s2 pid=10 proc=main", "c #s2 pid=10 proc=main"),
            ConnectionLog.mergeSaved(saved, memory).map { it.message },
        )
    }

    @Test fun aLineSavedTwiceStaysTwice() {
        val saved = listOf(e(3, "x"), e(3, "x"))
        assertEquals(2, ConnectionLog.mergeSaved(saved, listOf(e(3, "x"))).size)
    }

    @Test fun aMultiLineEntryIsMatchedByItsFirstLine() {
        val saved = listOf(e(4, "probe: classification=NONE"))
        val memory = listOf(e(4, "probe: classification=NONE\n  signals=none"))
        assertEquals(1, ConnectionLog.mergeSaved(saved, memory).size)
    }

    @Test fun nothingSavedKeepsMemory() =
        assertEquals(listOf("m"), ConnectionLog.mergeSaved(emptyList(), listOf(e(1, "m"))).map { it.message })
}

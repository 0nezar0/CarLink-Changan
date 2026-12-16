package com.carlink.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The system log section says whose pids it shows; pid tags survive the export's privacy pass. */
class SystemLogNoteTest {
    private val pkg = "com.carlink.app.hudtest"

    @Test fun noteNamesTheExporterAndTheLiveProcesses() {
        val note = ConnectionLog.systemLogNote("pid=3632 proc=main", listOf(3954 to "$pkg:aa", 3632 to pkg), pkg)
        assertTrue(note, note.endsWith("exported by pid=3632 proc=main; alive at export: pid=3632 proc=main, pid=3954 proc=aa"))
        assertTrue(note, "a missing line proves nothing" in note)
    }

    @Test fun unknownProcessesAreSaid() {
        val note = ConnectionLog.systemLogNote("", emptyList(), pkg)
        assertTrue(note, note.endsWith("exported by pid=? proc=?; alive at export: unknown"))
    }

    @Test fun theSystemLogStaysUnfilteredByPid() {
        // Filtering by pid would lose the lines of a process that already ended.
        val command = ConnectionLog.appLogcatCommand()
        assertEquals(listOf("logcat", "-d", "-v", "threadtime", "-t", "5000"), command)
    }

    @Test fun pidTagsSurviveThePrivacyPass() {
        val line = "CarLink: start ANDROID_AUTO WIRELESS known=true #s1 pid=3632 proc=main"
        assertEquals(line, ExportLogPrivacy().redact(line))
    }
}

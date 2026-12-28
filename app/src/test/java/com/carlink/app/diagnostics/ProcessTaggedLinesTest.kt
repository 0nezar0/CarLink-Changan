package com.carlink.app.diagnostics

import com.carlink.core.core.Engine
import org.junit.Assert.assertEquals
import org.junit.Test

/** Session lines now end with `pid=… proc=…` after `#s<n>` (ProcessTag): the export's readers see the same session. */
class ProcessTaggedLinesTest {
    private fun lines(vararg rows: Pair<Long, String>): List<LogLine> =
        rows.map { LogLine(it.first, LogSource.CARLINK, null, it.second) }.sortedByDescending { it.timeMillis }

    private val plain = lines(
        1L to "CarLink: start ANDROID_AUTO WIRELESS known=true #s2",
        2L to "CarLink: ANDROID_AUTO starting on CAR_HOTSPOT (attempt 2) #s2",
        3L to "CarLink: ANDROID_AUTO connected on CAR_HOTSPOT in 5581 ms #s2",
    )
    private val tagged = lines(
        1L to "CarLink: start ANDROID_AUTO WIRELESS known=true #s2 pid=3632 proc=main",
        2L to "CarLink: ANDROID_AUTO starting on CAR_HOTSPOT (attempt 2) #s2 pid=3632 proc=main",
        3L to "CarLink: ANDROID_AUTO connected on CAR_HOTSPOT in 5581 ms #s2 pid=3632 proc=main",
    )

    @Test fun sessionFactsAreTheSame() = assertEquals(SessionFactsSummary.summarize(plain), SessionFactsSummary.summarize(tagged))

    @Test fun issueReportFindsTheSessionNumber() {
        val start = GitHubIssueReport.lastStart(tagged, Engine.ANDROID_AUTO)!!
        assertEquals(2, GitHubIssueReport.sessionNumber(start))
    }
}

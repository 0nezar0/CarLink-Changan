package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessTagTest {
    private val pkg = "com.carlink.app.hudtest"

    @Test fun mainProcessIsMain() = assertEquals("pid=3632 proc=main", ProcessTag.format(3632, pkg, pkg))

    @Test fun androidAutoProcessIsItsSuffix() = assertEquals("pid=3954 proc=aa", ProcessTag.format(3954, "$pkg:aa", pkg))

    @Test fun unknownNameIsSaid() = assertEquals("pid=7 proc=unknown", ProcessTag.format(7, "", pkg))

    @Test fun tagFollowsTheSessionNumber() = assertEquals(
        "start ANDROID_AUTO WIRELESS known=true #s1 pid=3632 proc=main",
        ProcessTag.append("start ANDROID_AUTO WIRELESS known=true #s1", "pid=3632 proc=main"),
    )

    @Test fun noTagLeavesTheLine() = assertEquals("stopped in 5 ms #s2", ProcessTag.append("stopped in 5 ms #s2", ""))
}

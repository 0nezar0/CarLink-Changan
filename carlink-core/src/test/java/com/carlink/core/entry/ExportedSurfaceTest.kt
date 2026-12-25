package com.carlink.core.entry

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An engine entry point other apps must not reach. It is open by default upstream, so an engine
 * update (docs/VENDOR_CHANGES.md, upstream-diff procedure) would quietly bring that back.
 */
class ExportedSurfaceTest {
    /**
     * Android Auto's projection screen turns key broadcasts into key presses on the phone. Only
     * DiAuto's own receivers send them (with setPackage), so the receiver is not exported.
     */
    @Test fun otherAppsCannotSendKeysIntoAndroidAuto() {
        val source = vendorFile("diauto/app/src/main/java/com/andrerinas/openheadunit/aap/AapProjectionActivity.kt").readText()
        val registrations = source.lines().filter { "registerReceiver(this, keyEventReceiver" in it }
        assertTrue("keyEventReceiver registration not found", registrations.isNotEmpty())
        for (line in registrations) assertTrue(line, "RECEIVER_NOT_EXPORTED" in line)
    }

    private fun vendorFile(path: String): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "vendor").isDirectory) dir = dir.parentFile
        return File(dir ?: error("vendor/ not found above ${System.getProperty("user.dir")}"), "vendor/$path")
    }
}

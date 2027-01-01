package com.carlink.legacy.update

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class LegacyUpdateFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun publicFolderIsUsedWhenAllowedAndWritable() {
        val public = tmp.newFolder("Download")
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(true, public, own, tmp.newFolder("cache"))
        assertEquals(File(public, "CarLink Box Lite"), dir)
        assertTrue(dir.isDirectory)
    }

    @Test fun ownFolderIsUsedWhenPublicIsNotAllowed() {
        val public = tmp.newFolder("Download")
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(false, public, own, tmp.newFolder("cache"))
        assertEquals(File(own, "CarLink Box Lite"), dir)
        assertFalse(File(public, "CarLink Box Lite").exists())
    }

    @Test fun ownFolderIsUsedWhenPublicCannotBeCreated() {
        val blocker = tmp.newFile("Download") // a file where the Download folder would be
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(true, blocker, own, tmp.newFolder("cache"))
        assertEquals(File(own, "CarLink Box Lite"), dir)
    }

    @Test fun cacheIsTheLastResort() {
        val cache = tmp.newFolder("cache")
        val dir = LegacyUpdateFiles.choose(true, null, null, cache)
        assertEquals(File(cache, "updates/CarLink Box Lite"), dir)
        assertTrue(dir.isDirectory)
    }

    @Test fun savedCopyKeepsTheReleaseNameAndBytes() {
        val apk = tmp.newFile("CarLinkBoxLite-Android4.4-19022.apk").apply { writeBytes(ByteArray(70_000) { it.toByte() }) }
        val dir = File(tmp.newFolder("Download"), "CarLink Box Lite")
        val saved = LegacyUpdateFiles.save(apk, dir)
        assertNotNull(saved)
        assertEquals("CarLinkBoxLite-Android4.4-19022.apk", saved!!.name)
        assertArrayEquals(apk.readBytes(), saved.readBytes())
        assertTrue(saved.canRead())
    }

    @Test fun saveFailsCleanlyWhenTheFolderIsAFile() {
        val apk = tmp.newFile("CarLinkBoxLite-Android4.4-19022.apk").apply { writeText("apk") }
        val blocker = tmp.newFile("blocked")
        assertNull(LegacyUpdateFiles.save(apk, blocker))
    }

    @Test fun onlyOlderLiteUpdatesAreStale() {
        val dir = tmp.newFolder("CarLink Box Lite")
        val old = File(dir, "CarLinkBoxLite-Android4.4-19019.apk").apply { writeText("a") }
        val same = File(dir, "CarLinkBoxLite-Android4.4-19021.apk").apply { writeText("b") }
        val newer = File(dir, "CarLinkBoxLite-Android4.4-19022.apk").apply { writeText("c") }
        val report = File(dir, "carlink-report.txt").apply { writeText("d") }
        val other = File(dir, "CarLinkBox-CS75Plus2023-v2.5.0.apk").apply { writeText("e") }
        assertEquals(listOf(old), LegacyUpdateFiles.stale(dir, 19021))
        assertTrue(listOf(same, newer, report, other).all { it.isFile })
    }
}

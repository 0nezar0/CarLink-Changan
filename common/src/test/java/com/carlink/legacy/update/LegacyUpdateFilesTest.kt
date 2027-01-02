package com.carlink.legacy.update

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.os.Environment
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class LegacyUpdateFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun publicFolderIsUsedWhenAllowedAndWritable() {
        val public = tmp.newFolder("Download")
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(true, public, own, tmp.newFolder("cache"))
        assertEquals(File(public, "CarLinkBox Lite"), dir)
        assertTrue(dir.isDirectory)
    }

    @Test fun ownFolderIsUsedWhenPublicIsNotAllowed() {
        val public = tmp.newFolder("Download")
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(false, public, own, tmp.newFolder("cache"))
        assertEquals(File(own, "CarLinkBox Lite"), dir)
        assertFalse(File(public, "CarLinkBox Lite").exists())
    }

    @Test fun ownFolderIsUsedWhenPublicCannotBeCreated() {
        val blocker = tmp.newFile("Download") // a file where the Download folder would be
        val own = tmp.newFolder("own")
        val dir = LegacyUpdateFiles.choose(true, blocker, own, tmp.newFolder("cache"))
        assertEquals(File(own, "CarLinkBox Lite"), dir)
    }

    @Test fun cacheIsTheLastResort() {
        val cache = tmp.newFolder("cache")
        val dir = LegacyUpdateFiles.choose(true, null, null, cache)
        assertEquals(File(cache, "updates/CarLinkBox Lite"), dir)
        assertTrue(dir.isDirectory)
    }

    @Test fun savedCopyKeepsTheReleaseNameAndBytes() {
        val apk = tmp.newFile("CarLinkBoxLite-Android4.4-19022.apk").apply { writeBytes(ByteArray(70_000) { it.toByte() }) }
        val dir = File(tmp.newFolder("Download"), "CarLinkBox Lite")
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
        val dir = tmp.newFolder("CarLinkBox Lite")
        val old = File(dir, "CarLinkBoxLite-Android4.4-19019.apk").apply { writeText("a") }
        val same = File(dir, "CarLinkBoxLite-Android4.4-19021.apk").apply { writeText("b") }
        val newer = File(dir, "CarLinkBoxLite-Android4.4-19022.apk").apply { writeText("c") }
        val report = File(dir, "carlink-report.txt").apply { writeText("d") }
        val other = File(dir, "CarLinkBox-CS75Plus2023-v2.5.0.apk").apply { writeText("e") }
        assertEquals(listOf(old), LegacyUpdateFiles.stale(dir, 19021))
        assertTrue(listOf(same, newer, report, other).all { it.isFile })
    }

    @Test fun newDownloadsUseTheUnifiedFolderAndLeavePreviousFoldersUntouched() {
        val root = tmp.newFolder("downloads")
        val previous = File(root, "CarLink Box Lite").also { it.mkdirs() }
        val old = File(previous, "CarLinkBoxLite-Android4.4-19019.apk").apply { writeText("old version") }
        val apk = tmp.newFile("CarLinkBoxLite-Android4.4-19023.apk").apply { writeText("new version") }

        val dir = LegacyUpdateFiles.choose(true, root, null, tmp.newFolder("cache"))
        assertEquals(File(root, "CarLinkBox Lite"), dir)
        LegacyUpdateFiles.stale(dir, 19021).forEach { it.delete() }
        assertEquals(File(dir, apk.name), LegacyUpdateFiles.save(apk, dir))

        assertTrue(LegacyUpdateFiles.stale(previous, 19021).isEmpty())
        assertNull(LegacyUpdateFiles.save(apk, previous))
        assertEquals(listOf(old.name), previous.listFiles()!!.map { it.name })
        assertEquals("old version", old.readText())
    }

    @Test fun previousApksAreFoundInPublicPrivateAndCacheFolders() {
        val context = RuntimeEnvironment.getApplication()
        var allowPublic = true
        val storageContext = object : android.content.ContextWrapper(context) {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                if (permission == android.Manifest.permission.WRITE_EXTERNAL_STORAGE) {
                    return if (allowPublic) android.content.pm.PackageManager.PERMISSION_GRANTED
                    else android.content.pm.PackageManager.PERMISSION_DENIED
                }
                return super.checkPermission(permission, pid, uid)
            }
        }
        val previousStorageState = Environment.getExternalStorageState()
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        val name = "CarLinkBoxLite-Android4.4-19023.apk"
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!,
            File(context.cacheDir, "updates"),
        )
        val dirs = roots.map { File(it, "CarLink Box Lite") }
        try {
            val files = dirs.map { dir ->
                dir.mkdirs()
                File(dir, name).apply { writeText("verified apk") }
            }
            File(dirs[1], "CarLinkBoxLite-Android4.4-19024.apk").writeText("another version")
            assertEquals("Storage state: " + Environment.getExternalStorageState(),
                files.map { it.canonicalPath },
                LegacyUpdateFiles.legacyApks(storageContext, name).map { it.canonicalPath })
            allowPublic = false
            assertEquals(files.drop(1).map { it.canonicalPath },
                LegacyUpdateFiles.legacyApks(storageContext, name).map { it.canonicalPath })
            allowPublic = true

            val cache = tmp.newFolder("private-cache")
            var checked: File? = null
            val reused = LegacyUpdateFiles.copyLegacyApk(
                LegacyUpdateFiles.legacyApks(storageContext, name), cache, name, files[0].length(),
                { checksum(files[0]) }, {}, { checked = it },
            )
            assertNotNull(reused)
            assertNotNull(checked)
            assertEquals(File(cache, name), reused)
            assertEquals("verified apk", reused!!.readText())
            files.forEach { assertEquals("verified apk", it.readText()) }
        } finally {
            dirs.forEach { it.deleteRecursively() }
            org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(previousStorageState)
        }
    }

    @Test fun missingPreviousFoldersAreNotCreatedByLookingForApks() {
        val context = RuntimeEnvironment.getApplication()
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!,
            File(context.cacheDir, "updates"),
        )
        val before = roots.map { File(it, "CarLink Box Lite").exists() }
        LegacyUpdateFiles.legacyApks(context, "CarLinkBoxLite-Android4.4-19023.apk")
        assertEquals(before, roots.map { File(it, "CarLink Box Lite").exists() })
        var asked = false
        assertNull(LegacyUpdateFiles.copyLegacyApk(emptyList(), tmp.newFolder("cache"),
            "CarLinkBoxLite-Android4.4-19023.apk", 1L, { asked = true; "" }, {}, {}))
        assertFalse(asked)
    }

    @Test fun invalidPreviousApksFallBackAndAnotherValidCopyCanBeUsed() {
        val name = "CarLinkBoxLite-Android4.4-19023.apk"
        val bad = File(tmp.newFolder("first"), name).apply { writeText("bad apk") }
        val good = File(tmp.newFolder("second"), name).apply { writeText("goodapk") }
        assertEquals(bad.length(), good.length())
        val cache = tmp.newFolder("cache")
        val cached = File(cache, name).apply { writeText("existing cache") }
        val hash = checksum(good)

        assertNull(LegacyUpdateFiles.copyLegacyApk(listOf(bad), cache, name, good.length(),
            { hash }, {}, {}))
        assertEquals("existing cache", cached.readText())
        assertNull(LegacyUpdateFiles.copyLegacyApk(listOf(good), cache, name, good.length() + 1,
            { hash }, {}, {}))
        assertNull(LegacyUpdateFiles.copyLegacyApk(listOf(good), cache, name, good.length(),
            { hash }, {}, { throw java.io.IOException("wrong signer") }))
        assertNull(LegacyUpdateFiles.copyLegacyApk(listOf(good), cache, name, good.length(),
            { throw java.io.IOException("offline") }, {}, {}))
        assertEquals(listOf(name), cache.listFiles()!!.map { it.name })

        val reused = LegacyUpdateFiles.copyLegacyApk(listOf(bad, good), cache, name, good.length(),
            { hash }, {}, {})
        assertEquals("goodapk", reused!!.readText())
        assertEquals("bad apk", bad.readText())
        assertEquals("goodapk", good.readText())
    }

    @Test fun cancellingReuseDeletesOnlyThePrivateTemporaryCopy() {
        val name = "CarLinkBoxLite-Android4.4-19023.apk"
        val old = File(tmp.newFolder("CarLink Box Lite"), name).apply { writeText("verified apk") }
        val cache = tmp.newFolder("cache")
        var cancelled = false
        try {
            LegacyUpdateFiles.copyLegacyApk(listOf(old), cache, name, old.length(),
                { checksum(old) },
                { if (cancelled) throw CancellationException("cancelled") },
                { cancelled = true })
            fail("Cancellation must stop reuse")
        } catch (_: CancellationException) {
            // The private attempt is discarded.
        }
        assertTrue(cache.listFiles()!!.isEmpty())
        assertEquals("verified apk", old.readText())
    }

    private fun checksum(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
}

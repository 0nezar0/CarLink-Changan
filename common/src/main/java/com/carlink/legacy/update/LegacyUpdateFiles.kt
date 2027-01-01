package com.carlink.legacy.update

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Where a downloaded Lite update is kept for a manual install: Downloads/CarLink Box Lite, the same
 * idea as the main edition's Downloads/CarLink Box (its UpdateFiles), under Lite's own name so the
 * two apps never share or clean up each other's folder when both are installed.
 *
 * On Android 9 and older that is the public Download folder when Lite has storage access (asked
 * when the driver taps "Download"). Without it, on Android 10 and newer, or when that folder cannot
 * be written, Lite's own Download/CarLink Box Lite (Android/data/<package>/files), then the cache,
 * which is where the download itself always goes first.
 */
object LegacyUpdateFiles {
    /** The folder's name inside Downloads. */
    const val FOLDER_NAME = "CarLink Box Lite"

    private val APK_NAME = Regex("CarLinkBoxLite-Android4\\.4-(\\d+)\\.apk")

    /** Picks the folder: the public one only when [publicAllowed] and it can be written. */
    fun choose(publicAllowed: Boolean, publicDownloads: File?, ownDownloads: File?, cache: File): File {
        if (publicAllowed && publicDownloads != null) {
            val dir = File(publicDownloads, FOLDER_NAME)
            if (writable(dir)) return dir
        }
        if (ownDownloads != null) {
            val dir = File(ownDownloads, FOLDER_NAME)
            if (writable(dir)) return dir
        }
        return File(cache, "updates/$FOLDER_NAME").also { it.mkdirs() }
    }

    private fun writable(dir: File): Boolean =
        runCatching { (dir.isDirectory || dir.mkdirs()) && dir.canWrite() }.getOrDefault(false)

    private fun storageGranted(context: Context): Boolean =
        context.checkPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE, Process.myPid(), Process.myUid()) ==
            PackageManager.PERMISSION_GRANTED

    /** The folder for this download, resolved each time: storage access can change between two downloads. */
    fun folder(context: Context): File {
        val sdk = Build.VERSION.SDK_INT
        val publicAllowed = sdk < 29 && storageGranted(context) &&
            runCatching { Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED }.getOrDefault(false)
        return choose(
            publicAllowed,
            runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull(),
            runCatching { context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) }.getOrNull(),
            context.cacheDir,
        )
    }

    /** Android 6 to 9 ask for storage access before the public folder can be written. */
    fun needsStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT in 23..28 && !storageGranted(context)

    /**
     * Copies the verified [apk] into [dir] under its own name, checks the copy's SHA-256 against the
     * source, and makes it readable by a file manager or installer. Null when the copy failed.
     */
    fun save(apk: File, dir: File): File? {
        val target = File(dir, apk.name)
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create ${dir.name}")
            apk.copyTo(target, overwrite = true)
            if (target.length() != apk.length() || !sha256(target).contentEquals(sha256(apk))) {
                throw IOException("Saved update differs from the verified download")
            }
            target.setReadable(true, false)
            dir.setReadable(true, false)
            dir.setExecutable(true, false)
            target
        } catch (error: Exception) {
            target.delete()
            null
        }
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    /**
     * Update APKs in [dir] older than the installed [installedCode]. The installed version's own APK
     * stays, so the folder keeps one copy to reinstall from. Any other file is never touched.
     */
    fun stale(dir: File, installedCode: Int): List<File> =
        dir.listFiles().orEmpty().filter { file ->
            val code = APK_NAME.matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()
            file.isFile && code != null && code < installedCode
        }
}

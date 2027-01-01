package com.carlink.legacy.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.DiPlayApkInstaller
import com.shilapi.xcertplay.DiPlayUpdateClient
import com.shilapi.xcertplay.DiPlayUpdateDialogs
import com.shilapi.xcertplay.UpdateDownload
import com.shilapi.xcertplay.compat.isRealSdkAtLeast
import com.shilapi.xcertplay.host.R
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * In-app updater for CarLink Box Lite — the same flow the main edition's updater uses, so a driver
 * who moves between the two sees one behaviour: an automatic check a little after launch that only
 * ever adds a row (never a dialog over a car that is starting), a manual "Check for update" that
 * opens a dialog, then download → verify → install with the engine's themed dialogs and installer.
 *
 * What differs from the main edition is only release discovery: Lite releases are `lite-<n>` tags on
 * the Lite releases repository ([LegacyUpdateCheck]), compared by version code; everything else —
 * the Android 4.4 TLS stack, the SHA-256 and signer checks, the FileProvider install — is the
 * engine's, reused so it stays in one place.
 */
class CarLinkLegacyUpdater(private val activity: Activity) {
    init { DiPlayUpdateClient.configure(activity) }
    private val prefs = activity.getSharedPreferences("carlink_legacy_updates", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor { job ->
        Thread(job, "carlink-legacy-updater").apply { isDaemon = true }
    }
    @Volatile private var closed = false
    @Volatile private var busy = false
    @Volatile private var activeDownload: UpdateDownload? = null
    private var awaitingInstallPermission: File? = null
    private var publicInstallCopy: File? = null
    /** The release waiting for the storage-access answer (Android 6 to 9). */
    private var awaitingStoragePermission: LegacyUpdateCheck.LiteRelease? = null
    private var downloadDialog: DiPlayUpdateDialogs.ProgressHandle? = null

    /** The release the last check found, kept as a settings row until the driver opens it. */
    @Volatile private var availableRelease: LegacyUpdateCheck.LiteRelease? = null

    /** Called on the UI thread with a label for the waiting release, or null once it is gone. */
    @Volatile var onReleaseAvailable: ((String?) -> Unit)? = null

    fun autoEnabled(): Boolean = LegacySettingsPrefs.updateAutoCheck(activity)

    /** A friendly label for the waiting release ("1.0.0 (19020)"-style), or null when up to date. */
    fun availableLabel(): String? = availableRelease?.title

    fun checkAutomatically() {
        if (!autoEnabled() || closed) return
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("last_success", 0L) in 0 until 24L * 60 * 60 * 1000) return
        // Network may be absent when the car boots; retry on a later launch after an hour.
        if (now - prefs.getLong("last_attempt", 0L) in 0 until 60L * 60 * 1000) return
        prefs.edit().putLong("last_attempt", now).apply()
        check(manual = false)
    }

    fun check(manual: Boolean) {
        if (closed) return
        if (busy) { if (manual) toast(R.string.update_checking); return }
        busy = true
        if (manual) toast(R.string.update_checking)
        worker.execute {
            try {
                val installed = installedCode()
                val includeTests = LegacySettingsPrefs.updateIncludeTests(activity)
                val json = DiPlayUpdateClient.carlinkFetch(LegacyUpdateCheck.LIST_URL)
                val release = LegacyUpdateCheck.pickLatest(json, installed, includeTests)
                if (!manual) prefs.edit().putLong("last_success", System.currentTimeMillis()).apply()
                onUi {
                    when {
                        release == null -> { clearAvailable(); if (manual) toast(R.string.update_up_to_date) }
                        manual -> showRelease(release)
                        else -> publishRelease(release)
                    }
                }
            } catch (error: Exception) {
                android.util.Log.w("LiteUpdate", "Release check failed", error)
                if (manual) onUi { showFailure(error) }
            } finally {
                busy = false
            }
        }
    }

    /** Records the release so the settings page can show a row; never opens a window. */
    private fun publishRelease(release: LegacyUpdateCheck.LiteRelease) {
        availableRelease = release
        onReleaseAvailable?.invoke(release.title)
    }

    private fun clearAvailable() {
        if (availableRelease != null) {
            availableRelease = null
            onReleaseAvailable?.invoke(null)
        }
    }

    /** Opens the waiting release, if any (the settings "update available" row). */
    fun openAvailable() {
        val release = availableRelease ?: return
        if (closed || busy) return
        showRelease(release)
    }

    private fun showRelease(release: LegacyUpdateCheck.LiteRelease) {
        availableRelease = release
        onReleaseAvailable?.invoke(release.title)
        val notes = release.notes.ifBlank { activity.getString(R.string.update_no_notes) }
        DiPlayUpdateDialogs.available(
            activity, release.title, notes, activity.getString(R.string.update_parked_notice),
            activity.getString(R.string.update_download),
            activity.getString(android.R.string.cancel),
        ) { download(release) }
    }

    private fun download(release: LegacyUpdateCheck.LiteRelease) {
        if (closed || busy) return
        if (CarPlayBackgroundSession.hasSession()) { showNotice(R.string.update_disconnect_first); return }
        // Android 6 to 9: the APK is saved to the public Downloads/CarLink Box Lite only with storage
        // access, asked once here; denied still downloads (Lite's own folder), as in the main edition.
        if (LegacyUpdateFiles.needsStoragePermission(activity)) {
            awaitingStoragePermission = release
            val asked = runCatching {
                activity.requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), STORAGE_PERMISSION_REQUEST)
            }.isSuccess
            if (asked) return
            awaitingStoragePermission = null
        }
        startDownload(release)
    }

    /** The storage-access question was answered (granted or not): continue the download that asked. */
    fun onRequestPermissionsResult(requestCode: Int) {
        if (requestCode != STORAGE_PERMISSION_REQUEST) return
        val release = awaitingStoragePermission ?: return
        awaitingStoragePermission = null
        startDownload(release)
    }

    private fun startDownload(release: LegacyUpdateCheck.LiteRelease) {
        if (closed || busy) return
        if (CarPlayBackgroundSession.hasSession()) { showNotice(R.string.update_disconnect_first); return }
        val request = UpdateDownload()
        activeDownload = request
        busy = true
        publicInstallCopy = null
        clearAvailable()
        downloadDialog = DiPlayUpdateDialogs.progress(activity) { request.cancel() }
        val engineRelease = DiPlayUpdateClient.Release(
            release.tag, release.notes, release.apkName, release.apkUrl, release.checksumUrl, release.size,
        )
        worker.execute {
            try {
                var lastUiTime = 0L
                var lastSampleTime = android.os.SystemClock.elapsedRealtime()
                var lastSampleBytes = 0L
                var downloadSpeed = 0L
                val file = DiPlayUpdateClient.downloadWithDetails(
                    engineRelease, File(activity.cacheDir, "carlink-updates"), request,
                ) { percent, bytes ->
                    request.checkOpen()
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastUiTime >= 180 || percent == 100) {
                        val duration = now - lastSampleTime
                        if (duration > 0) downloadSpeed = (bytes - lastSampleBytes).coerceAtLeast(0L) * 1000L / duration
                        lastSampleBytes = bytes
                        lastSampleTime = now
                        lastUiTime = now
                        onUi { downloadDialog?.update(percent, bytes, release.size, downloadSpeed) }
                    }
                }
                if (request.cancelled || closed) return@execute
                onUi { downloadDialog?.verifying(activity) }
                verifyPackage(file, release)
                request.checkOpen()
                onUi { downloadDialog?.preparing(activity) }
                // Keep the verified APK in Downloads/CarLink Box Lite, on every Android version, so it
                // can be found and installed by hand with a file manager.
                val sharedCopy = try {
                    val dir = LegacyUpdateFiles.folder(activity)
                    runCatching { LegacyUpdateFiles.stale(dir, installedCode()).forEach { it.delete() } }
                    LegacyUpdateFiles.save(file, dir)
                } catch (error: Exception) {
                    android.util.Log.w("LiteUpdate", "Update folder unavailable", error)
                    null
                } ?: try {
                    DiPlayApkInstaller.createPublicCopy(activity, file) { verifyPackage(it, release) }
                } catch (error: Exception) {
                    android.util.Log.w("LiteUpdate", "Public APK copy unavailable", error)
                    null
                }
                if (request.cancelled || closed) return@execute
                onUi {
                    if (request.cancelled) return@onUi
                    publicInstallCopy = sharedCopy
                    downloadDialog?.dismiss()
                    downloadDialog = null
                    showInstallPrompt(file, release.title)
                }
            } catch (error: Exception) {
                if (!request.cancelled) {
                    android.util.Log.w("LiteUpdate", "Update download or verification failed", error)
                    onUi { if (!request.cancelled) showFailure(error) }
                }
            } finally {
                onUi {
                    activeDownload = null
                    downloadDialog?.dismiss()
                    downloadDialog = null
                    busy = false
                }
            }
        }
    }

    /** Package, version code and signing certificate must all match before the installer opens. */
    @Suppress("DEPRECATION")
    private fun verifyPackage(apk: File, release: LegacyUpdateCheck.LiteRelease) {
        // GET_SIGNATURES remains supported on Android 4.4+ and works on old vendor APK parsers.
        val pm = activity.packageManager
        val installed = pm.getPackageInfo(activity.packageName, PackageManager.GET_SIGNATURES)
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
            ?: throw IOException("Downloaded file is not a readable APK")
        if (candidate.packageName != installed.packageName ||
            candidate.versionCode != release.number ||
            candidate.versionCode <= installed.versionCode
        ) throw IOException("APK package or version does not match the release")
        val installedCerts = installed.signatures?.map { it.toCharsString() }?.sorted()
        val candidateCerts = candidate.signatures?.map { it.toCharsString() }?.sorted()
        if (installedCerts.isNullOrEmpty() || candidateCerts != installedCerts) {
            throw IOException("APK signing certificate differs from the installed app")
        }
    }

    private fun showInstallPrompt(file: File, version: String) {
        val copiedToDownloads = publicInstallCopy
        val message = buildString {
            append(activity.getString(R.string.update_install_notice))
            if (copiedToDownloads != null) {
                append("\n\n")
                append(activity.getString(R.string.update_manual_saved, copiedToDownloads.absolutePath))
            }
        }
        DiPlayUpdateDialogs.installReady(
            activity, version, message,
            activity.getString(R.string.update_install),
            activity.getString(android.R.string.cancel),
        ) { requestInstall(file) }
    }

    private fun requestInstall(file: File) {
        if (CarPlayBackgroundSession.hasSession()) { showNotice(R.string.update_disconnect_first); return }
        if (isRealSdkAtLeast(26) && !activity.packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = file
            DiPlayUpdateDialogs.confirm(
                activity,
                activity.getString(R.string.update_permission_title),
                activity.getString(R.string.update_permission_message),
                activity.getString(R.string.update_open_settings),
                activity.getString(android.R.string.cancel),
            ) {
                try {
                    activity.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
                    )
                } catch (error: Exception) {
                    showInstallerUnavailable(error)
                }
            }
            return
        }
        // Hand the installer the copy in the update folder when there is one: the provider serves that
        // folder (and Lite's download cache), so Android 7+ gets a content:// URI it accepts.
        val shared = publicInstallCopy?.takeIf { it.isFile }
        val result = DiPlayApkInstaller.launch(activity, shared ?: file, publicInstallCopy)
        if (result.launched) awaitingInstallPermission = null else showInstallerUnavailable(result.error)
    }

    private fun showInstallerUnavailable(error: Exception?) {
        android.util.Log.w("LiteUpdate", "No system package installer accepted the verified APK", error)
        val copy = publicInstallCopy
        val message = if (copy?.isFile == true) {
            activity.getString(R.string.update_manual_install_help, copy.absolutePath)
        } else {
            activity.getString(R.string.update_manual_install_no_copy)
        }
        DiPlayUpdateDialogs.confirm(
            activity, activity.getString(R.string.update_install_unavailable), message,
            activity.getString(android.R.string.ok),
        ) {}
    }

    private fun showNotice(message: Int) {
        DiPlayUpdateDialogs.confirm(
            activity, activity.getString(R.string.update_failed), activity.getString(message),
            activity.getString(android.R.string.ok),
        ) {}
    }

    /** After returning from the unknown-sources settings page, offer the install again. */
    fun onResume() {
        val file = awaitingInstallPermission ?: return
        if (isRealSdkAtLeast(26) && activity.packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = null
            DiPlayUpdateDialogs.installReady(
                activity, "", activity.getString(R.string.update_install_notice),
                activity.getString(R.string.update_install),
                activity.getString(android.R.string.cancel),
            ) { requestInstall(file) }
        }
    }

    fun close() {
        closed = true
        activeDownload?.cancel()
        awaitingInstallPermission = null
        awaitingStoragePermission = null
        availableRelease = null
        onReleaseAvailable = null
        downloadDialog?.dismiss()
        downloadDialog = null
        worker.shutdownNow()
    }

    private fun showFailure(error: Exception) {
        val isTimeout = generateSequence<Throwable>(error) { it.cause }.any {
            it is java.net.SocketTimeoutException || it is java.net.ConnectException ||
                it.message?.contains("timeout", ignoreCase = true) == true
        }
        val message = when {
            DiPlayUpdateClient.isObsoleteSslv3Failure(error) -> activity.getString(R.string.update_tls_unavailable)
            isTimeout -> activity.getString(R.string.update_network_timeout, LegacyUpdateCheck.PAGE_URL)
            else -> error.message ?: error.javaClass.simpleName
        }
        DiPlayUpdateDialogs.confirm(
            activity, activity.getString(R.string.update_failed), message,
            activity.getString(android.R.string.ok),
        ) {}
    }

    @Suppress("DEPRECATION")
    private fun installedCode(): Int =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionCode

    private fun onUi(action: () -> Unit) {
        activity.runOnUiThread {
            if (!closed && !activity.isFinishing && !activity.isDestroyed) action()
        }
    }

    companion object {
        /** requestPermissions code for storage access before a download. */
        const val STORAGE_PERMISSION_REQUEST = 4412
    }

    private fun toast(message: Int) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show() }
}

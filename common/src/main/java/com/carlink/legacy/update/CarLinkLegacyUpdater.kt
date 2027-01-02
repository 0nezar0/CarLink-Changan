package com.carlink.legacy.update

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateUtils
import androidx.core.content.FileProvider
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.CarPlayBackgroundSession
import com.shilapi.xcertplay.DiPlayApkInstaller
import com.shilapi.xcertplay.DiPlayUpdateClient
import com.shilapi.xcertplay.UpdateDownload
import com.shilapi.xcertplay.compat.isRealSdkAtLeast
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.host.R
import java.io.File
import java.util.concurrent.Executors

/**
 * In-app updater for CarLinkBox Lite, with the main edition's steps: offer → Download & install →
 * verify → Android's installer, with a manual install and the saved file when that does not open.
 * Releases are Lite's own lite-<n> tags ([LegacyUpdateCheck]); the engine supplies the Android 4.4
 * TLS stack and the installer.
 */
class CarLinkLegacyUpdater(private val activity: Activity) {
    init { DiPlayUpdateClient.configure(activity) }

    private enum class Screen { NONE, AVAILABLE, DOWNLOADING, PERMISSION, WAITING, INSTALLING, FAILED }

    private val prefs = activity.getSharedPreferences("carlink_legacy_updates", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { job ->
        Thread(job, "carlink-legacy-updater").apply { isDaemon = true }
    }
    @Volatile private var closed = false
    private var busy = false
    private var checking = false
    private var manualWanted = false
    private var activeDownload: UpdateDownload? = null
    private var awaitingStoragePermission: LegacyUpdateCheck.LiteRelease? = null
    private var availableRelease: LegacyUpdateCheck.LiteRelease? = null
    private var current: LegacyUpdateCheck.LiteRelease? = null
    private var apk: File? = null
    private var publicInstallCopy: File? = null
    private var expectedHash: ByteArray? = null
    private var screen = Screen.NONE
    private var shown: CarLinkUpdateDialog? = null
    private var foreground = true
    private var pendingOffer: LegacyUpdateCheck.LiteRelease? = null
    private var checkStatus = 0
    private var channel = LegacySettingsPrefs.updateIncludeTests(activity)

    /** The activity can hold an automatic offer back while setup or another question is open. */
    var canOfferAutomatically: () -> Boolean = { true }

    /** CarPlay, Android Auto or a connected box: an update must not interrupt the driver. */
    var inSession: () -> Boolean = { CarPlayBackgroundSession.hasSession() }

    /** Called on the UI thread when the About row or the waiting release changes. */
    @Volatile var onReleaseAvailable: ((String?) -> Unit)? = null

    fun autoEnabled(): Boolean = LegacySettingsPrefs.updateAutoCheck(activity)

    fun availableLabel(): String? = availableRelease?.let { displayVersion(it) }

    private val autoCheck = Runnable {
        if (!closed && foreground) runAutomaticCheck()
    }

    private val poll = object : Runnable {
        override fun run() {
            if (closed || !foreground) return
            advanceWaiting()
            schedulePoll()
        }
    }

    /** Called when the activity resumes: check a little later, after the car's own startup. */
    fun checkAutomatically() {
        if (closed) return
        main.removeCallbacks(autoCheck)
        main.postDelayed(autoCheck, 8_000L)
    }

    private fun runAutomaticCheck() {
        if (closed || busy || checking || screen != Screen.NONE) return
        if (!autoEnabled() || inSession()) return
        if (!LegacyUpdateRules.due(System.currentTimeMillis(),
                prefs.getLong("last_success", 0L), prefs.getLong("last_attempt", 0L))) return
        check(manual = false)
    }

    private fun notifyChanged() {
        onReleaseAvailable?.invoke(availableLabel())
    }

    private fun displayVersion(release: LegacyUpdateCheck.LiteRelease): String =
        LegacyUpdateRules.version(release.title, release.number.toString())

    private fun versionLabel(release: LegacyUpdateCheck.LiteRelease): String =
        activity.getString(R.string.carlink_update_version, displayVersion(release))

    fun check(manual: Boolean) {
        if (closed) return
        if (busy) {
            if (manual && checking) {
                manualWanted = true
                checkStatus = R.string.carlink_about_updates_checking
                notifyChanged()
            }
            return
        }
        val installed = installedCode()
        val includeTests = LegacySettingsPrefs.updateIncludeTests(activity)
        channel = includeTests
        prefs.edit().putLong("last_attempt", System.currentTimeMillis()).apply()
        busy = true
        checking = true
        manualWanted = manual
        if (manual) {
            checkStatus = R.string.carlink_about_updates_checking
            notifyChanged()
        }
        worker.execute {
            try {
                val json = DiPlayUpdateClient.carlinkFetch(LegacyUpdateCheck.LIST_URL)
                val release = LegacyUpdateCheck.pickLatest(json, installed, includeTests)
                val now = System.currentTimeMillis()
                prefs.edit().putLong("last_success", now).apply()
                onUi {
                    busy = false
                    checking = false
                    val requested = manualWanted
                    manualWanted = false
                    if (includeTests != LegacySettingsPrefs.updateIncludeTests(activity)) {
                        checkStatus = 0
                        prefs.edit().putLong("last_success", 0L).putLong("last_attempt", 0L).apply()
                        notifyChanged()
                        return@onUi
                    }
                    checkStatus = if (requested && release == null) R.string.carlink_about_updates_up_to_date else 0
                    pendingOffer = null
                    availableRelease = release
                    if (release != null) {
                        val ignored = prefs.getString("ignored_tag", null)
                        if (!requested && release.tag.equals(ignored, ignoreCase = true)) {
                            availableRelease = null
                        } else if (requested) {
                            showRelease(release)
                        } else {
                            pendingOffer = release
                            advanceWaiting()
                            schedulePoll()
                        }
                    }
                    notifyChanged()
                }
            } catch (error: Exception) {
                android.util.Log.w("LiteUpdate", "Release check failed", error)
                onUi {
                    busy = false
                    checking = false
                    checkStatus = if (manualWanted) LegacyUpdateRules.checkError(error) else 0
                    manualWanted = false
                    notifyChanged()
                }
            }
        }
    }

    /** The test-version switch changed: what the other channel offered no longer counts. */
    fun channelChanged() {
        if (closed) return
        val includeTests = LegacySettingsPrefs.updateIncludeTests(activity)
        if (includeTests == channel) return
        channel = includeTests
        prefs.edit().putLong("last_success", 0L).putLong("last_attempt", 0L).apply()
        if (screen == Screen.NONE || screen == Screen.AVAILABLE) {
            availableRelease = null
            pendingOffer = null
            if (screen == Screen.AVAILABLE) closeDialog()
        }
        checkStatus = 0
        notifyChanged()
        if (foreground) {
            main.removeCallbacks(autoCheck)
            main.postDelayed(autoCheck, 500L)
        }
    }

    /** The line under About's "Check for updates". */
    fun aboutDescription(): String {
        if (checking && checkStatus == R.string.carlink_about_updates_checking) {
            return activity.getString(checkStatus)
        }
        val waiting = availableLabel()
        if (waiting != null) return activity.getString(R.string.carlink_update_available, waiting)
        if (checkStatus != 0) return activity.getString(checkStatus)
        val installed = LegacyUpdateRules.version(BuildConfig.CARLINK_LEGACY_VERSION_NAME, BuildConfig.CARLINK_LEGACY_VERSION_NAME)
        val last = prefs.getLong("last_success", 0L)
        if (last <= 0L) return activity.getString(R.string.carlink_about_updates_never, installed)
        val now = System.currentTimeMillis()
        val relative = if (now - last in 0 until 60_000L) activity.getString(R.string.carlink_about_updates_just_now)
            else DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS).toString()
        return activity.getString(R.string.carlink_about_updates_last_checked, installed, relative)
    }

    /** Opens the waiting release, if any (the About "update available" row). */
    fun openAvailable() {
        val release = availableRelease ?: return
        if (closed || busy) return
        showRelease(release)
    }

    private fun present(next: Screen, dialog: CarLinkUpdateDialog): CarLinkUpdateDialog {
        shown?.dismiss()
        shown = dialog
        screen = next
        return dialog
    }

    private fun closeDialog() {
        shown?.dismiss()
        shown = null
        screen = Screen.NONE
        main.removeCallbacks(poll)
    }

    private fun action(label: Int, run: () -> Unit) = CarLinkUpdateAction(label, run)

    private fun showRelease(release: LegacyUpdateCheck.LiteRelease) {
        pendingOffer = null
        current = release
        availableRelease = release
        notifyChanged()
        val installed = LegacyUpdateRules.version(BuildConfig.CARLINK_LEGACY_VERSION_NAME, BuildConfig.CARLINK_LEGACY_VERSION_NAME)
        present(Screen.AVAILABLE, CarLinkUpdateDialog(
            activity, activity.getString(R.string.carlink_update_available_title), versionLabel(release),
            activity.getString(R.string.carlink_update_installed, installed),
            onBack = { later() },
        ).notes(release.notes).show(
            action(R.string.carlink_update_download) { download(release) },
            action(R.string.carlink_update_later) { later() },
            action(R.string.carlink_update_ignore) {
                prefs.edit().putString("ignored_tag", release.tag).apply()
                availableRelease = null
                closeDialog()
                notifyChanged()
            },
        ))
    }

    private fun later() {
        pendingOffer = null
        closeDialog()
        notifyChanged()
    }

    private fun download(release: LegacyUpdateCheck.LiteRelease) {
        if (closed || busy || awaitingStoragePermission != null) return
        // Android 6 to 9: public Downloads needs storage access; denied still downloads to Lite's own folder.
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
        val request = UpdateDownload()
        activeDownload = request
        busy = true
        current = release
        apk = null
        publicInstallCopy = null
        expectedHash = null
        val title = activity.getString(R.string.carlink_update_downloading_title, displayVersion(release))
        present(Screen.DOWNLOADING, CarLinkUpdateDialog(activity, title, "")
            .progress(true)
            .body(activity.getString(R.string.carlink_update_download_body))
            .show(null, action(R.string.carlink_update_cancel) { cancelDownload(release) }))
        val engineRelease = DiPlayUpdateClient.Release(
            release.tag, release.notes, release.apkName, release.apkUrl, release.checksumUrl, release.size,
        )
        val cache = File(activity.cacheDir, "carlink-updates")
        worker.execute {
            var downloaded: File? = null
            try {
                var lastUiTime = 0L
                // CarLink: reuse only a private copy of a previously saved APK, verified for this release.
                val previous = LegacyUpdateFiles.copyLegacyApk(
                    candidates = LegacyUpdateFiles.legacyApks(activity, release.apkName),
                    cache = cache,
                    apkName = release.apkName,
                    size = release.size,
                    expected = { DiPlayUpdateClient.checksum(engineRelease, request) },
                    checkOpen = { request.checkOpen() },
                    verify = { verifyPackage(it, release) },
                )
                val file = previous ?: DiPlayUpdateClient.downloadWithDetails(engineRelease, cache, request) { percent, bytes ->
                    request.checkOpen()
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastUiTime >= 180 || percent == 100) {
                        lastUiTime = now
                        onUi {
                            if (activeDownload === request && !request.cancelled) {
                                shown?.update(percent, bytes, release.size)
                            }
                        }
                    }
                }
                downloaded = file
                request.checkOpen()
                onUi {
                    if (activeDownload === request && !request.cancelled) {
                        present(Screen.DOWNLOADING, CarLinkUpdateDialog(
                            activity, activity.getString(R.string.carlink_update_verifying_title), versionLabel(release))
                            .progress(false)
                            .body(activity.getString(R.string.carlink_update_verifying_body))
                            .show(null, action(R.string.carlink_update_cancel) { cancelDownload(release) }))
                    }
                }
                verifyPackage(file, release)
                val hash = LegacyUpdateRules.sha256(file)
                request.checkOpen()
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
                request.checkOpen()
                onUi {
                    if (activeDownload !== request || request.cancelled) return@onUi
                    activeDownload = null
                    busy = false
                    apk = file
                    publicInstallCopy = sharedCopy
                    expectedHash = hash
                    screen = Screen.WAITING
                    waitingNotice = false
                    advanceWaiting()
                    schedulePoll()
                }
            } catch (error: Exception) {
                val kind = LegacyUpdateRules.downloadError(error)
                downloaded?.delete()
                if (!request.cancelled) {
                    android.util.Log.w("LiteUpdate", "Update download or verification failed", error)
                }
                onUi {
                    if (activeDownload !== request || request.cancelled) return@onUi
                    activeDownload = null
                    busy = false
                    showFailure(release, kind, DiPlayUpdateClient.isObsoleteSslv3Failure(error))
                }
            }
        }
    }

    private fun cancelDownload(release: LegacyUpdateCheck.LiteRelease) {
        activeDownload?.cancel()
        activeDownload = null
        busy = false
        showRelease(release)
    }

    /** Package, version code and signing certificate must all match before the installer opens. */
    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File, release: LegacyUpdateCheck.LiteRelease) {
        // GET_SIGNATURES remains supported on Android 4.4+ and works on old vendor APK parsers.
        val pm = activity.packageManager
        val installed = pm.getPackageInfo(activity.packageName, PackageManager.GET_SIGNATURES)
        val candidate = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ?: throw LegacyUpdateException(LegacyUpdateError.UNREADABLE)
        if (candidate.packageName != installed.packageName) throw LegacyUpdateException(LegacyUpdateError.PACKAGE)
        if (candidate.versionCode <= installed.versionCode) throw LegacyUpdateException(LegacyUpdateError.NOT_NEWER)
        if (candidate.versionCode != release.number) throw LegacyUpdateException(LegacyUpdateError.UNREADABLE)
        val installedCerts = installed.signatures?.map { it.toCharsString() }?.sorted()
        val candidateCerts = candidate.signatures?.map { it.toCharsString() }?.sorted()
        if (installedCerts.isNullOrEmpty() || candidateCerts != installedCerts) {
            throw LegacyUpdateException(LegacyUpdateError.SIGNER)
        }
    }

    private fun installFile(): File? = publicInstallCopy?.takeIf { it.isFile } ?: apk?.takeIf { it.isFile }

    private fun needsPermission(): Boolean =
        isRealSdkAtLeast(26) && !activity.packageManager.canRequestPackageInstalls()

    private fun advanceWaiting() {
        if (closed || !foreground) return
        if (screen == Screen.WAITING && !busy) {
            if (inSession()) {
                if (shown == null || !waitingNotice) showWaiting()
                return
            }
            if (needsPermission()) showPermission() else launchInstall(manual = false)
            return
        }
        val offer = pendingOffer ?: return
        if (!autoEnabled()) {
            pendingOffer = null
            return
        }
        if (screen == Screen.NONE && !busy && !inSession() && canOfferAutomatically() && activity.hasWindowFocus()) {
            pendingOffer = null
            showRelease(offer)
        }
    }

    private var waitingNotice = false

    private fun showWaiting() {
        val release = current ?: return
        present(Screen.WAITING, CarLinkUpdateDialog(
            activity, activity.getString(R.string.carlink_update_installing_title, displayVersion(release)),
            versionLabel(release))
            .body(activity.getString(R.string.carlink_update_disconnect_first))
            .show(null, action(R.string.carlink_update_cancel) { later() }))
        waitingNotice = true
    }

    private fun schedulePoll() {
        main.removeCallbacks(poll)
        if (!closed && foreground && (pendingOffer != null || screen == Screen.WAITING)) {
            main.postDelayed(poll, 1_500L)
        }
    }

    private fun showPermission() {
        val release = current ?: return
        val file = installFile()
        val d = CarLinkUpdateDialog(
            activity, activity.getString(R.string.carlink_update_permission_title), versionLabel(release))
            .body(activity.getString(R.string.carlink_update_permission_body))
        if (file != null) d.manual(file.absolutePath, hint = false)
        val secondary = ArrayList<CarLinkUpdateAction>()
        if (file != null) secondary += action(R.string.carlink_update_install_manually) { launchInstall(manual = true) }
        secondary += action(R.string.carlink_update_cancel) { showRelease(release) }
        present(Screen.PERMISSION, d.show(
            action(R.string.carlink_update_open_settings) { openPermissionSettings() },
            *secondary.toTypedArray()))
    }

    private fun openPermissionSettings() {
        val own = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
        try {
            activity.startActivity(own)
        } catch (error: Exception) {
            try {
                // Some head units lack the per-app page; the general "unknown apps" list then.
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            } catch (fallback: Exception) {
                android.util.Log.w("LiteUpdate", "Unknown-apps settings unavailable", fallback)
                current?.let { showFailure(it, LegacyUpdateError.INSTALL) }
            }
        }
    }

    /** Re-checks the file just before handing it over: the copy in public Downloads can be changed. */
    private fun launchInstall(manual: Boolean) {
        if (closed || busy) return
        val release = current ?: return
        val file = installFile()
        val expected = expectedHash
        if (file == null || expected == null) {
            showFailure(release, LegacyUpdateError.INSTALL)
            return
        }
        if (inSession()) {
            screen = Screen.WAITING
            showWaiting()
            schedulePoll()
            return
        }
        val previous = screen
        val privateDownload = apk
        busy = true
        worker.execute {
            val same = runCatching { LegacyUpdateRules.sha256(file).contentEquals(expected) }.getOrDefault(false)
            val verifiedPrivate = if (!same && privateDownload != null && privateDownload != file &&
                runCatching { LegacyUpdateRules.sha256(privateDownload).contentEquals(expected) }.getOrDefault(false)) privateDownload else null
            onUi {
                busy = false
                if (current !== release || screen != previous || closed) return@onUi
                var verified = file
                if (!same) {
                    // The copy in Downloads changed or disappeared. Use only the private download
                    // that was verified, and only if it is still byte-for-byte the same.
                    val privateFile = verifiedPrivate
                    if (privateFile == null) {
                        apk = null
                        publicInstallCopy = null
                        showFailure(release, LegacyUpdateError.INSTALL)
                        return@onUi
                    }
                    verified = privateFile
                    publicInstallCopy = null
                }
                if (inSession() || !foreground) {
                    screen = Screen.WAITING
                    waitingNotice = false
                    advanceWaiting()
                    schedulePoll()
                    return@onUi
                }
                val result = DiPlayApkInstaller.launch(activity, verified, publicInstallCopy)
                if (result.launched) {
                    showInstalling(release, verified)
                } else {
                    android.util.Log.w("LiteUpdate", "No system package installer accepted the verified APK", result.error)
                    showFailure(release, LegacyUpdateError.INSTALL)
                    if (manual) LegacyUpdateInstall.openContainingFolder(activity, verified)
                }
            }
        }
    }

    private fun showInstalling(release: LegacyUpdateCheck.LiteRelease, file: File) {
        present(Screen.INSTALLING, CarLinkUpdateDialog(
            activity, activity.getString(R.string.carlink_update_installing_title, displayVersion(release)),
            versionLabel(release), onBack = { later() })
            .body(activity.getString(R.string.carlink_update_installing_body))
            .manual(file.absolutePath)
            .show(
                action(R.string.carlink_update_install_manually) { launchInstall(manual = true) },
                action(R.string.carlink_update_close) { later() },
            ))
    }

    private fun showFailure(release: LegacyUpdateCheck.LiteRelease, error: LegacyUpdateError,
                            tls: Boolean = false) {
        val file = if (error.keepsApk) installFile() else null
        val d = CarLinkUpdateDialog(
            activity, activity.getString(R.string.carlink_update_failed_title), versionLabel(release),
            error = true, onBack = { later() })
        var text = activity.getString(error.message)
        d.body(text)
        if (file != null) d.manual(file.absolutePath)
        else if (error.keepsApk || tls) {
            // A separate line keeps the URL intact inside right-to-left text.
            val page = activity.getString(R.string.carlink_update_download_page, "\n" + LegacyUpdateCheck.PAGE_URL)
            d.body(page.replace(" \n", "\n"))
        }
        val close = action(R.string.carlink_update_close) { later() }
        val retry = action(R.string.carlink_update_try_again) { download(release) }
        when {
            file != null -> {
                val primary = action(R.string.carlink_update_install_manually) { launchInstall(manual = true) }
                if (error.canRetry) present(Screen.FAILED, d.show(primary, retry, close))
                else present(Screen.FAILED, d.show(primary, close))
            }
            error.canRetry -> present(Screen.FAILED, d.show(retry, close))
            else -> present(Screen.FAILED, d.show(null, close))
        }
        notifyChanged()
    }

    fun onPause() {
        foreground = false
        main.removeCallbacks(autoCheck)
        main.removeCallbacks(poll)
    }

    /** After returning from the unknown-sources settings page, continue the install. */
    fun onResume() {
        foreground = true
        if (screen == Screen.PERMISSION && !busy && !needsPermission()) {
            screen = Screen.WAITING
            waitingNotice = false
        }
        advanceWaiting()
        schedulePoll()
    }

    fun close() {
        closed = true
        activeDownload?.cancel()
        activeDownload = null
        awaitingStoragePermission = null
        availableRelease = null
        pendingOffer = null
        onReleaseAvailable = null
        closeDialog()
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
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
}

/** Last resort when no installer takes the APK: show the folder that holds it, as the main edition does. */
internal object LegacyUpdateInstall {
    fun folderIntents(context: Context, file: File): List<Intent> {
        val folder = file.parentFile ?: return emptyList()
        val intents = ArrayList<Intent>()
        if (DiPlayApkInstaller.isLegacyInstall(Build.VERSION.SDK_INT, Build.VERSION.RELEASE.orEmpty())) {
            intents += Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(folder), "resource/folder")
        } else {
            val uri = runCatching {
                FileProvider.getUriForFile(context, context.packageName + ".apk-updates", folder)
            }.getOrNull()
            if (uri != null) {
                intents += Intent(Intent.ACTION_VIEW).setDataAndType(uri, "resource/folder")
                intents += Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.document/directory")
            }
        }
        intents += Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        intents.forEach { it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK) }
        return intents
    }

    fun openContainingFolder(context: Context, file: File): Boolean =
        folderIntents(context, file).any { intent -> runCatching { context.startActivity(intent) }.isSuccess }
}

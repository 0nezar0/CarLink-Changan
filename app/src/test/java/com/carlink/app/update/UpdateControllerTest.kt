package com.carlink.app.update

import android.app.Application
import com.carlink.app.ui.UiPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * The updater's flow with fakes for GitHub, the verifier's inspector and the installer. Every
 * fake answers at once and the dispatcher is Unconfined, so each call runs to its end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class UpdateControllerTest {
    @get:Rule val temp = TemporaryFolder()

    private val hour = 60 * 60 * 1000L
    private var now = 1_760_000_000_000L
    private val apkBytes = "the new CarLink"
    private var release = UpdatePolicyTest.release("v1.1.0")
    private var outcome: CheckOutcome = CheckOutcome.Newer(release)
    private var checks = 0
    private var facts: ApkFacts? = ApkFacts(Updates.RELEASE_PACKAGE, 10100L, setOf(ReleaseKey.normalized))
    private var checksum: String? = null
    private var downloadFails = false
    private var downloadCalls = 0
    private val installer = FakeInstaller()
    private val prefs = MemoryPrefs()
    private lateinit var downloadDir: File

    private val http = object : UpdateHttp {
        override fun getText(url: String, accept: String?): HttpText =
            HttpText(200, checksum ?: JavaSha256.sha256Hex(apkBytes.toByteArray()) + "  CarLink-1.1.0.apk")

        override fun download(url: String, destination: File, isCancelled: () -> Boolean, onProgress: (Long, Long?) -> Unit) {
            downloadCalls++
            if (downloadFails) throw IOException("connection reset")
            destination.parentFile!!.mkdirs()
            destination.writeText(apkBytes)
            onProgress(apkBytes.length.toLong(), apkBytes.length.toLong())
        }
    }

    private var quiet: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    private fun controller(
        supported: Boolean = true,
        prefs: UpdatePrefs = this.prefs,
        legacyApks: (AppVersion) -> List<File> = { emptyList() },
    ): UpdateController {
        downloadDir = File(temp.root, "updates")
        return UpdateController(
            scope = CoroutineScope(Dispatchers.Unconfined), io = Dispatchers.Unconfined,
            source = { checks++; outcome }, http = http,
            verifier = UpdateVerifier(JavaSha256, { facts }, Updates.RELEASE_PACKAGE, 10000L),
            installer = installer, prefs = prefs, current = AppVersion(1, 0, 0), supported = supported,
            downloadDir = { downloadDir }, clock = { now }, awaitSessionQuiet = { quiet?.await() }, legacyApks = legacyApks,
        )
    }

    @Test fun installWaitsUntilNoSessionRuns() {
        quiet = kotlinx.coroutines.CompletableDeferred()
        val c = controller()
        c.checkNow()
        c.download()
        assertTrue("nothing installs over a projection", installer.installed.isEmpty())
        quiet!!.complete(Unit)
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(apkBytes, installer.installed.single())
        assertTrue("the public Downloads copy is kept", keptApk.exists())
        assertEquals(apkBytes, keptApk.readText())
    }

    @Test fun fileChangedAfterFirstVerifyIsNotInstalled() {
        quiet = kotlinx.coroutines.CompletableDeferred()
        val c = controller()
        c.checkNow()
        c.download()
        assertTrue("nothing installs over a projection", installer.installed.isEmpty())
        assertEquals(apkBytes, keptApk.readText())
        keptApk.writeText("tampered after verify")
        quiet!!.complete(Unit)
        val failed = c.state.value as UpdateState.Failed
        assertEquals(UpdateError.CHECKSUM_MISMATCH, failed.error)
        assertFalse("the bad file is deleted", keptApk.exists())
        assertTrue(installer.installed.isEmpty())
        assertNull(c.manualApk.value)
        assertEquals(ManualInstall.NONE, c.installManually())
    }

    @Test fun signerChangedAfterFirstVerifyIsNotInstalled() {
        quiet = kotlinx.coroutines.CompletableDeferred()
        val c = controller()
        c.checkNow()
        c.download()
        facts = facts!!.copy(signerSha256 = setOf("f".repeat(64)))
        quiet!!.complete(Unit)
        val failed = c.state.value as UpdateState.Failed
        assertEquals(UpdateError.WRONG_SIGNER, failed.error)
        assertFalse("the refused file is deleted", keptApk.exists())
        assertTrue(installer.installed.isEmpty())
        assertNull(c.manualApk.value)
    }

    @Test fun fileChangedWhileWaitingForPermissionIsNotInstalled() {
        installer.allowed = false
        val c = controller()
        c.checkNow()
        c.download()
        assertEquals(UpdateState.NeedsPermission(release), c.state.value)
        keptApk.writeText("tampered while waiting")
        installer.allowed = true
        c.maybeAutoCheck(true)
        val failed = c.state.value as UpdateState.Failed
        assertEquals(UpdateError.CHECKSUM_MISMATCH, failed.error)
        assertFalse(keptApk.exists())
        assertTrue(installer.installed.isEmpty())
        assertNull(c.manualApk.value)
    }

    @Test fun fileChangedDuringSessionCopyIsNotInstalled() {
        installer.tamperOnInstall = true
        val c = controller()
        c.checkNow()
        c.download()
        val failed = c.state.value as UpdateState.Failed
        assertEquals(UpdateError.CHECKSUM_MISMATCH, failed.error)
        assertFalse("the bad file is deleted", keptApk.exists())
        assertTrue(installer.installed.isEmpty())
        assertNull(c.manualApk.value)
    }

    @Test fun noAutomaticCheckDuringASession() {
        val c = controller()
        assertFalse(c.maybeAutoCheck(sessionQuiet = false))
        assertEquals(0, checks)
        assertEquals(UpdateState.Idle, c.state.value)
        assertTrue(c.maybeAutoCheck(sessionQuiet = true))
        assertEquals(UpdateState.Available(release), c.state.value)
    }

    @Test fun automaticCheckWaitsSixHoursAfterLater() {
        val c = controller()
        c.maybeAutoCheck(true)
        c.later()
        assertEquals(UpdateState.Idle, c.state.value)
        now += 5 * hour
        assertFalse(c.maybeAutoCheck(true))
        now += 1 * hour
        assertTrue(c.maybeAutoCheck(true))
        assertEquals(2, checks)
        assertEquals(UpdateState.Available(release), c.state.value)
    }

    @Test fun debugBuildsAndTheSwitchStopChecks() {
        assertFalse(controller(supported = false).maybeAutoCheck(true))
        controller(supported = false).checkNow()
        prefs.autoCheckUpdates = false
        assertFalse(controller().maybeAutoCheck(true))
        assertEquals(0, checks)
    }

    @Test fun theReportSheetLearnsOfANewerVersionAndCanOfferIt() {
        val c = controller()
        c.refreshNewer()
        assertEquals("a quiet check: no dialog", UpdateState.Idle, c.state.value)
        assertEquals(release, c.newer.value)
        c.refreshNewer()
        assertEquals("known already: no second request", 1, checks)
        c.offerNewer()
        assertEquals(UpdateState.Available(release), c.state.value)
        // Ignored for the automatic dialog, still named on the report sheet.
        c.ignore()
        assertEquals(release, c.newer.value)
        assertNull(controller(supported = false).also { it.refreshNewer() }.newer.value)
    }

    @Test fun ignoredVersionIsNotOfferedAgainButANewerOneIs() {
        val c = controller()
        c.maybeAutoCheck(true)
        c.ignore()
        assertEquals("v1.1.0", prefs.ignoredUpdateTag)
        now += 7 * hour
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.Idle, c.state.value)
        release = UpdatePolicyTest.release("v1.2.0")
        outcome = CheckOutcome.Newer(release)
        now += 7 * hour
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.Available(release), c.state.value)
    }

    @Test fun ignoredVersionPersistsInUiPreferences() {
        val app = RuntimeEnvironment.getApplication()
        val c = controller(prefs = UiPreferences(app))
        c.checkNow()
        c.ignore()
        val reopened = UiPreferences(app)
        assertEquals("v1.1.0", reopened.ignoredUpdateTag)
        assertEquals(now, reopened.lastUpdateCheckMillis)
        assertTrue("on by default", reopened.autoCheckUpdates)
        // A fresh start within six hours stays quiet; the ignored tag stays silent after that.
        assertFalse(controller(prefs = reopened).maybeAutoCheck(true))
        now += 7 * hour
        val later = controller(prefs = UiPreferences(app))
        assertTrue(later.maybeAutoCheck(true))
        assertEquals(UpdateState.Idle, later.state.value)
    }

    @Test fun manualCheckAnswers() {
        val c = controller()
        outcome = CheckOutcome.UpToDate
        c.checkNow()
        assertEquals(UpdateState.UpToDate, c.state.value)
        c.dismiss()
        outcome = CheckOutcome.RateLimited
        c.checkNow()
        assertEquals(UpdateState.CheckFailed(rateLimited = true), c.state.value)
        c.dismiss()
        outcome = CheckOutcome.Failed("offline")
        c.checkNow()
        assertEquals(UpdateState.CheckFailed(rateLimited = false), c.state.value)
        c.dismiss()
        // A private release repository answers 404: say so, never "up to date".
        outcome = CheckOutcome.NotFound
        c.checkNow()
        assertEquals(UpdateState.CheckFailed(rateLimited = false, notFound = true), c.state.value)
    }

    @Test fun automaticFailuresStaySilent() {
        outcome = CheckOutcome.RateLimited
        val c = controller()
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.Idle, c.state.value)
        outcome = CheckOutcome.NotFound
        now += 7 * hour
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.Idle, c.state.value)
    }

    @Test fun downloadVerifyAndInstall() {
        val c = controller()
        c.checkNow()
        c.download()
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(apkBytes, installer.installed.single())
        // The verified APK stays in Downloads/CarLink under its release name.
        val kept = File(downloadDir, ReleaseRepo.apkName(AppVersion(1, 1)))
        assertEquals(listOf(kept), downloadDir.listFiles()!!.toList())
        assertEquals(apkBytes, kept.readText())
        c.onInstallStatus(InstallStatus.WaitingForUser)
        assertEquals(UpdateState.Installing(release), c.state.value)
        c.onInstallStatus(InstallStatus.Aborted)
        assertEquals(UpdateError.INSTALL_CANCELLED, (c.state.value as UpdateState.Failed).error)
        assertTrue("a cancelled install keeps the checked file", kept.exists())
    }

    private val keptApk get() = File(downloadDir, ReleaseRepo.apkName(AppVersion(1, 1)))

    @Test fun manualInstallOpensTheVerifiedApkWhileInstalling() {
        val c = controller()
        c.checkNow()
        assertNull(c.manualApk.value)
        c.download()
        // A head unit may block the session silently: the dialog already offers the file.
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(keptApk, c.manualApk.value)
        assertEquals(ManualInstall.INSTALLER, c.installManually())
        assertEquals(listOf(keptApk), installer.manualOpened)
        assertTrue("opening it by hand never deletes it", keptApk.exists())
        c.dismiss()
        assertNull(c.manualApk.value)
        assertTrue("closing the dialog keeps the file", keptApk.exists())
    }

    @Test fun installFailureKeepsTheFileForManualInstall() {
        val c = controller()
        c.checkNow()
        c.download()
        c.onInstallStatus(InstallStatus.Failure("INSTALL_FAILED_ABORTED"))
        assertEquals(UpdateError.INSTALL, (c.state.value as UpdateState.Failed).error)
        assertTrue(keptApk.exists())
        assertEquals(keptApk, c.manualApk.value)
        assertEquals(ManualInstall.INSTALLER, c.installManually())
        assertEquals(listOf(keptApk), installer.manualOpened)
        assertEquals("the file is still there after the manual install was opened", apkBytes, keptApk.readText())
    }

    @Test fun cancelledInstallKeepsTheFileForManualInstall() {
        val c = controller()
        c.checkNow()
        c.download()
        c.onInstallStatus(InstallStatus.Aborted)
        assertEquals(UpdateError.INSTALL_CANCELLED, (c.state.value as UpdateState.Failed).error)
        assertEquals(keptApk, c.manualApk.value)
        assertEquals(ManualInstall.INSTALLER, c.installManually())
    }

    @Test fun sessionThatCannotBeWrittenKeepsTheFileForManualInstall() {
        installer.installThrows = true
        val c = controller()
        c.checkNow()
        c.download()
        assertEquals(UpdateError.INSTALL, (c.state.value as UpdateState.Failed).error)
        assertTrue(keptApk.exists())
        assertEquals(keptApk, c.manualApk.value)
    }

    @Test fun manualInstallIsOfferedWhileWaitingForPermission() {
        installer.allowed = false
        val c = controller()
        c.checkNow()
        c.download()
        assertEquals(UpdateState.NeedsPermission(release), c.state.value)
        assertEquals(keptApk, c.manualApk.value)
        assertEquals(ManualInstall.INSTALLER, c.installManually())
        c.cancel()
        assertNull(c.manualApk.value)
        assertEquals(ManualInstall.NONE, c.installManually())
    }

    @Test fun manualInstallFallsBackToTheFolderAndThenToThePath() {
        val c = controller()
        c.checkNow()
        c.download()
        c.onInstallStatus(InstallStatus.Failure(null))
        installer.manualOpens = false
        assertEquals(ManualInstall.FOLDER, c.installManually())
        assertEquals(listOf(keptApk), installer.folderOpened)
        installer.folderOpens = false
        assertEquals(ManualInstall.NONE, c.installManually())
        // Nothing opened: the file and the path the dialog shows are still there.
        assertTrue(keptApk.exists())
        assertEquals(keptApk, c.manualApk.value)
    }

    @Test fun manualInstallNeverReachesAFileThatFailedVerification() {
        checksum = "0".repeat(64)
        val c = assertFailure(UpdateError.CHECKSUM_MISMATCH)
        assertNull(c.manualApk.value)
        assertEquals(ManualInstall.NONE, c.installManually())
        assertTrue(installer.manualOpened.isEmpty())
    }

    @Test fun manualInstallStringsExistInEveryLocale() {
        val res = File("src/main/res").takeIf { it.isDirectory } ?: File("app/src/main/res")
        val dirs = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") && File(f, "carlink_strings_update.xml").isFile }!!
        assertTrue("English and the translations", dirs.size >= 11)
        for (dir in dirs) {
            val xml = File(dir, "carlink_strings_update.xml").readText()
            for (key in listOf("carlink_update_install_manually", "carlink_update_manual_path", "carlink_update_manual_hint")) {
                assertTrue("${dir.name} has $key", xml.contains("name=\"$key\""))
            }
        }
        val arabic = File(res, "values-ar/carlink_strings_update.xml").readText()
        assertTrue(arabic.contains("تثبيت يدوي"))
    }

    @Test fun askForInstallPermissionThenContinue() {
        installer.allowed = false
        val c = controller()
        c.checkNow()
        c.download()
        assertEquals(UpdateState.NeedsPermission(release), c.state.value)
        c.openInstallPermission()
        assertTrue(installer.openedSettings)
        // Back on Home without allowing it: still waiting.
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.NeedsPermission(release), c.state.value)
        installer.allowed = true
        c.maybeAutoCheck(true)
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(1, installer.installed.size)
    }

    @Test fun checksumMismatchDeletesTheFile() {
        checksum = "0".repeat(64)
        assertFailure(UpdateError.CHECKSUM_MISMATCH)
    }

    @Test fun missingChecksumFails() {
        checksum = "Not Found"
        assertFailure(UpdateError.CHECKSUM_MISSING)
    }

    @Test fun wrongSignerDeletesTheFile() {
        facts = facts!!.copy(signerSha256 = setOf("f".repeat(64)))
        assertFailure(UpdateError.WRONG_SIGNER)
    }

    @Test fun olderApkDeletesTheFile() {
        facts = facts!!.copy(versionCode = 10000L)
        assertFailure(UpdateError.NOT_NEWER)
    }

    @Test fun networkFailureCanBeRetried() {
        downloadFails = true
        val c = assertFailure(UpdateError.DOWNLOAD)
        assertTrue(UpdateError.DOWNLOAD.canRetry)
        downloadFails = false
        c.download()
        assertEquals(UpdateState.Installing(release), c.state.value)
    }

    @Test fun validLegacyApkIsCopiedAndInstalledWithoutDownloadingOrDeletingTheOriginal() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}").apply {
            parentFile!!.mkdirs()
            writeText(apkBytes)
        }
        downloadFails = true
        val c = controller(legacyApks = { version -> assertEquals(release.version, version); listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(listOf(apkBytes), installer.installed)
        assertEquals(apkBytes, old.readText())
        assertEquals(downloadDir, c.manualApk.value!!.parentFile)
        assertEquals(0, downloadCalls)
    }

    @Test fun invalidLegacyApkFallsBackToDownloadAndLeavesOriginalUntouched() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}").apply {
            parentFile!!.mkdirs()
            writeText("bad old bytes")
        }
        val c = controller(legacyApks = { listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(listOf(apkBytes), installer.installed)
        assertEquals("bad old bytes", old.readText())
        assertEquals(1, downloadCalls)
    }

    @Test fun legacyApkNeverBypassesMissingTrustedChecksum() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}").apply {
            parentFile!!.mkdirs()
            writeText(apkBytes)
        }
        checksum = "Not Found"
        val c = controller(legacyApks = { listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateError.CHECKSUM_MISSING, (c.state.value as UpdateState.Failed).error)
        assertEquals(0, downloadCalls)
        assertTrue(installer.installed.isEmpty())
        assertEquals(apkBytes, old.readText())
    }

    @Test fun cancellingAReusedApkNeverDeletesLegacySource() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}").apply {
            parentFile!!.mkdirs()
            writeText(apkBytes)
        }
        installer.allowed = false
        downloadFails = true
        val c = controller(legacyApks = { listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateState.NeedsPermission(release), c.state.value)
        c.cancel()
        assertEquals(UpdateState.Available(release), c.state.value)
        assertEquals(apkBytes, old.readText())
        assertTrue(downloadDir.listFiles().isNullOrEmpty())
    }

    @Test fun wrongSignerInLegacyApkCannotBeInstalledEvenWithMatchingRemoteHash() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}").apply {
            parentFile!!.mkdirs()
            writeText(apkBytes)
        }
        facts = facts!!.copy(signerSha256 = setOf("f".repeat(64)))
        val c = controller(legacyApks = { listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateError.WRONG_SIGNER, (c.state.value as UpdateState.Failed).error)
        assertEquals(1, downloadCalls)
        assertTrue(installer.installed.isEmpty())
        assertFalse(keptApk.exists())
        assertEquals(apkBytes, old.readText())
    }

    @Test fun unreadableLegacyCandidateFallsBackToDownload() {
        val old = File(temp.root, "CarLink Box/${ReleaseRepo.apkName(release.version)}")
        val c = controller(legacyApks = { listOf(old) })
        c.checkNow()
        c.download()
        assertEquals(UpdateState.Installing(release), c.state.value)
        assertEquals(1, downloadCalls)
        assertFalse(old.exists())
    }

    @Test fun startupCleanupDoesNotTouchOldFolder() {
        val oldDir = File(temp.root, "CarLink Box").apply { mkdirs() }
        val oldApk = File(oldDir, "CarLink-CS75Plus2023-v0.9.apk").apply { writeText("old APK") }
        val oldReport = File(oldDir, "report.txt").apply { writeText("old report") }
        controller(legacyApks = { listOf(oldApk) })
        assertEquals("old APK", oldApk.readText())
        assertEquals("old report", oldReport.readText())
    }

    @Test fun olderUpdateApksAreRemovedAtStartButNothingElse() {
        val dir = File(temp.root, "updates").apply { mkdirs() }
        fun file(name: String) = File(dir, name).apply { writeText(name) }
        val older = file("CarLink-CS75Plus2023-v0.9.apk")
        val installed = file("CarLink-CS75Plus2023-v1.0.apk")
        val newer = file("CarLink-CS75Plus2023-v1.1.apk")
        val report = file("CarLink-report-2026-11-19.txt")
        val other = file("CarLink-0.9.0.apk")
        controller() // installed version 1.0
        assertFalse(older.exists())
        listOf(installed, newer, report, other).forEach { assertTrue(it.name, it.exists()) }
    }

    private fun assertFailure(error: UpdateError): UpdateController {
        val c = controller()
        c.checkNow()
        c.download()
        val failed = c.state.value as UpdateState.Failed
        assertEquals(error, failed.error)
        assertTrue("no APK left behind", downloadDir.listFiles().isNullOrEmpty())
        assertTrue(installer.installed.isEmpty())
        return c
    }

    private class MemoryPrefs : UpdatePrefs {
        override var autoCheckUpdates = true
        override var testVersions = false
        override var ignoredUpdateTag: String? = null
        override var lastUpdateCheckMillis = 0L
    }

    private class FakeInstaller : UpdateInstaller {
        var allowed = true
        var openedSettings = false
        var installThrows = false
        var tamperOnInstall = false
        val installed = mutableListOf<String>()
        override fun canInstall() = allowed
        override fun openInstallPermissionSettings() { openedSettings = true }
        override fun install(file: File, expectedSha256: String) {
            if (installThrows) throw IOException("session refused")
            if (tamperOnInstall) file.writeText("changed during copy")
            val actual = JavaSha256.sha256Hex(file)
            if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                throw ApkChecksumChangedException(actual, expectedSha256)
            }
            installed += file.readText()
        }
        var manualOpens = true
        var folderOpens = true
        val manualOpened = mutableListOf<File>()
        val folderOpened = mutableListOf<File>()
        override fun openForManualInstall(file: File): Boolean { manualOpened += file; return manualOpens }
        override fun openContainingFolder(file: File): Boolean { folderOpened += file; return folderOpens }
    }
}

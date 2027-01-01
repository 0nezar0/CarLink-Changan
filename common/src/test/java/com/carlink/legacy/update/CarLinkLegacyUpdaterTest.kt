package com.carlink.legacy.update

import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import com.shilapi.xcertplay.host.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkLegacyUpdaterTest {
    @get:Rule val tmp = TemporaryFolder()

    private val locales = listOf("values", "values-ar", "values-de", "values-es", "values-fr", "values-hu",
        "values-it", "values-ms", "values-pt", "values-tr", "values-zh-rCN")

    private fun release(title: String = "DiPlay — something else 1.0.3 (تجريبي)") = LegacyUpdateCheck.LiteRelease(
        19023, "lite-19023", title, "## New\n- **تحسين استقرار الاتصال**\n- تحسين عرض النوافذ",
        LegacyUpdateCheck.apkName(19023), "https://example.invalid/a.apk", "https://example.invalid/a.sha256", 30_000_000L,
    )

    private fun all(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    private fun call(u: CarLinkLegacyUpdater, name: String, vararg args: Any?): Any? {
        val m = CarLinkLegacyUpdater::class.java.declaredMethods.first {
            it.name == name && it.parameterTypes.size == args.size
        }
        m.isAccessible = true
        return m.invoke(u, *args)
    }

    private fun set(u: CarLinkLegacyUpdater, name: String, value: Any?) {
        CarLinkLegacyUpdater::class.java.getDeclaredField(name).apply { isAccessible = true }.set(u, value)
    }

    private fun shown(u: CarLinkLegacyUpdater): CarLinkUpdateDialog =
        CarLinkLegacyUpdater::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(u) as CarLinkUpdateDialog

    private fun texts(u: CarLinkLegacyUpdater): List<String> =
        all(shown(u).dialog.window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }

    private fun click(u: CarLinkLegacyUpdater, a: Activity, id: Int) {
        val b = all(shown(u).dialog.window!!.decorView).filterIsInstance<Button>()
            .first { it.text.toString() == a.getString(id) }
        b.performClick()
    }

    @Test fun versionsUseOnlyTheNumberFromTheReleaseTitle() {
        assertEquals("v1.0.3", LegacyUpdateRules.version("CarLinkBox Lite v1.0.3 (تجريبي)", "1"))
        assertEquals("v1.0.1", LegacyUpdateRules.version("CarLink Box Lite 1.0.1 (تجريبي)", "1"))
        assertEquals("v1.0.3", LegacyUpdateRules.version("DiPlay 1.0.3", "1"))
        assertEquals("19018", LegacyUpdateRules.version("CarLink Box Lite — 19018 (تجريبي)", "19018"))
        assertEquals("v1.0.3", LegacyUpdateRules.version("Lite v1.0.3", "1"))
        assertEquals("New\n• تحسين استقرار الاتصال\n• تحسين عرض النوافذ", LegacyUpdateRules.plainNotes(release().notes))
    }

    @Test fun automaticChecksRunEverySixHoursAndRetrySoonerAfterFailure() {
        val h = 60 * 60 * 1000L
        assertTrue(LegacyUpdateRules.due(10 * h, 0, 0))
        assertFalse(LegacyUpdateRules.due(15 * h, 10 * h, 10 * h))
        assertTrue(LegacyUpdateRules.due(16 * h, 10 * h, 10 * h))
        assertFalse(LegacyUpdateRules.due(16 * h + 60_000L, 10 * h, 16 * h))
        assertTrue(LegacyUpdateRules.due(16 * h + 5 * 60_000L, 10 * h, 16 * h))
        assertTrue(LegacyUpdateRules.due(9 * h, 10 * h, 10 * h))
    }

    @Test fun failuresUseTheMainEditionsMessages() {
        assertEquals(LegacyUpdateError.CHECKSUM, LegacyUpdateRules.downloadError(
            java.io.IOException("Downloaded APK size or SHA-256 does not match the published release")))
        assertEquals(LegacyUpdateError.DOWNLOAD, LegacyUpdateRules.downloadError(java.io.IOException("offline")))
        assertEquals(LegacyUpdateError.SIGNER, LegacyUpdateRules.downloadError(LegacyUpdateException(LegacyUpdateError.SIGNER)))
        assertEquals(R.string.carlink_about_updates_rate_limited,
            LegacyUpdateRules.checkError(java.io.IOException("Update server returned HTTP 429")))
        assertEquals(R.string.carlink_about_updates_not_found,
            LegacyUpdateRules.checkError(java.io.IOException("Update server returned HTTP 404")))
        assertEquals(R.string.carlink_about_updates_failed, LegacyUpdateRules.checkError(java.io.IOException("offline")))
    }

    @Test fun everyUpdaterTextIsTranslatedWithoutTheEngineName() {
        for (loc in locales) {
            for (name in listOf("carlink_strings_update.xml", "update_strings.xml", "update_availability.xml")) {
                val f = File("src/main/res", loc + "/" + name)
                assertTrue(f.path, f.isFile)
                val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName("string")
                val base = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(File("src/main/res/values", name)).getElementsByTagName("string")
                assertEquals(f.path, base.length, nodes.length)
                for (i in 0 until nodes.length) {
                    val text = nodes.item(i).textContent
                    assertTrue(f.path + ": " + text, text.isNotBlank())
                    assertFalse(f.path + ": " + text, text.contains("DiPlay", true) || text.contains("chery-coder") ||
                        text.contains("الأصلي"))
                }
            }
        }
    }

    @Test fun ignoringAVersionHidesItAndLaterKeepsItOnAbout() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val a = controller.get()
        val u = CarLinkLegacyUpdater(a)
        try {
            call(u, "showRelease", release())
            var t = texts(u)
            assertTrue(t.toString(), t.contains(a.getString(R.string.carlink_update_version, "v1.0.3")))
            assertFalse(t.toString(), t.any { it.contains("DiPlay") })
            click(u, a, R.string.carlink_update_later)
            assertEquals("v1.0.3", u.availableLabel())

            u.openAvailable()
            click(u, a, R.string.carlink_update_ignore)
            assertNull(u.availableLabel())
            assertEquals("lite-19023", a.getSharedPreferences("carlink_legacy_updates", 0).getString("ignored_tag", null))
            u.openAvailable()
        } finally {
            u.close()
            controller.pause().stop().destroy()
        }
    }

    private fun waitIdle(condition: () -> Boolean) {
        var tries = 0
        while (!condition() && tries++ < 200) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun manualInstallOpensTheVerifiedFileAndRefusesAChangedOne() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val a = controller.get()
        val u = CarLinkLegacyUpdater(a)
        try {
            val file = tmp.newFile("CarLinkBoxLite-Android4.4-19023.apk").apply { writeText("verified") }
            val r = release()
            set(u, "current", r)
            set(u, "apk", file)
            set(u, "expectedHash", LegacyUpdateRules.sha256(file))
            call(u, "showFailure", r, LegacyUpdateError.INSTALL, false)
            click(u, a, R.string.carlink_update_install_manually)
            var opened: Intent? = null
            waitIdle {
                if (opened == null) opened = shadowOf(a).nextStartedActivity
                opened != null
            }
            assertNotNull(opened)
            assertEquals("application/vnd.android.package-archive", opened!!.type)
            assertTrue(texts(u).toString(), texts(u).contains(a.getString(R.string.carlink_update_installing_title, "v1.0.3")))

            file.writeText("changed")
            click(u, a, R.string.carlink_update_install_manually)
            waitIdle { texts(u).contains(a.getString(R.string.carlink_update_failed_title)) }
            assertTrue(texts(u).toString(), texts(u).contains(a.getString(R.string.carlink_update_failed_title)))
            assertNull(shadowOf(a).nextStartedActivity)
            assertTrue(file.isFile)
        } finally {
            u.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun folderFallbackEndsWithTheDownloadsScreen() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val file = tmp.newFile("update.apk")
        val intents = LegacyUpdateInstall.folderIntents(a, file)
        assertEquals(DownloadManager.ACTION_VIEW_DOWNLOADS, intents.last().action)
        assertTrue(intents.all { it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0 })
    }

    @Test fun automaticInstallWaitsWhileASessionRuns() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val a = controller.get()
        val u = CarLinkLegacyUpdater(a)
        try {
            val file = tmp.newFile("waiting.apk").apply { writeText("verified") }
            set(u, "current", release())
            set(u, "apk", file)
            set(u, "expectedHash", LegacyUpdateRules.sha256(file))
            u.inSession = { true }
            call(u, "launchInstall", false)
            assertTrue(texts(u).toString(), texts(u).contains(a.getString(R.string.carlink_update_disconnect_first)))
            assertNull(shadowOf(a).nextStartedActivity)
            u.inSession = { false }
            call(u, "advanceWaiting")
            assertTrue(texts(u).toString(), texts(u).contains(a.getString(R.string.carlink_update_permission_title)))
            assertNull(shadowOf(a).nextStartedActivity)
            shadowOf(a.packageManager).setCanRequestPackageInstalls(true)
            u.onPause()
            u.onResume()
            var opened: Intent? = null
            waitIdle {
                if (opened == null) opened = shadowOf(a).nextStartedActivity
                opened != null
            }
            assertNotNull(opened)
        } finally {
            u.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun arabicScreenshotsOfEveryUpdateDialog() {
        val failures = ArrayList<String>()
        val app = RuntimeEnvironment.getApplication()
        app.applicationInfo.flags = app.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
        data class Screen(val tag: String, val w: Int, val h: Int, val q: String)
        val screens = listOf(
            Screen("1920x720", 1920, 720, "ar-w1920dp-h720dp-land-mdpi"),
            Screen("800x480", 800, 480, "ar-w800dp-h480dp-land-mdpi"),
            Screen("portrait", 1080, 2340, "ar-w360dp-h780dp-port-xxhdpi"),
        )
        for (screen in screens) {
            RuntimeEnvironment.setQualifiers(screen.q)
            val controller = Robolectric.buildActivity(Activity::class.java).setup()
            val a = controller.get()
            val dm = a.resources.displayMetrics
            dm.widthPixels = screen.w
            dm.heightPixels = screen.h
            val u = CarLinkLegacyUpdater(a)
            val r = release("CarLinkBox Lite v1.0.3 (تجريبي)")
            val file = File("/storage/emulated/0/Download/CarLink Box Lite/CarLinkBoxLite-Android4.4-19023.apk")
            try {
                set(u, "current", r)
                fun capture(name: String, dialog: CarLinkUpdateDialog) {
                    try {
                        val window = dialog.dialog.window!!
                        val panel = window.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                        (panel.parent as ViewGroup).removeView(panel)
                        panel.layoutDirection = View.LAYOUT_DIRECTION_RTL
                        val holder = FrameLayout(a).apply {
                            layoutDirection = View.LAYOUT_DIRECTION_RTL
                            setBackgroundColor(0xFF101820.toInt())
                            addView(panel, FrameLayout.LayoutParams(
                                minOf(window.attributes.width, screen.w), -2, Gravity.CENTER))
                        }
                        val ws = View.MeasureSpec.makeMeasureSpec(screen.w, View.MeasureSpec.EXACTLY)
                        val hs = View.MeasureSpec.makeMeasureSpec(screen.h, View.MeasureSpec.EXACTLY)
                        repeat(2) {
                            holder.measure(ws, hs)
                            holder.layout(0, 0, screen.w, screen.h)
                        }
                        val bmp = Bitmap.createBitmap(screen.w, screen.h, Bitmap.Config.ARGB_8888)
                        holder.draw(Canvas(bmp))
                        val out = File("build/outputs/carlink-legacy-screenshots").apply { mkdirs() }
                        File(out, "updater-" + name + "-ar-" + screen.tag + ".png").outputStream().use {
                            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        bmp.recycle()
                        assertTrue(name + " outside " + screen.tag,
                            panel.left >= 0 && panel.top >= 0 && panel.right <= screen.w && panel.bottom <= screen.h)
                        val labels = all(panel).filterIsInstance<TextView>().joinToString("\n") { it.text }
                        assertFalse(labels, labels.contains("DiPlay"))
                        if (name == "install-failed-no-copy") {
                            assertTrue(labels, labels.contains("\n" + LegacyUpdateCheck.PAGE_URL))
                        }
                    } catch (e: Throwable) {
                        failures += name + " " + screen.tag + ": " + e
                    } finally {
                        dialog.dismiss()
                    }
                }
                call(u, "showRelease", r.copy(notes = r.notes.replace("## New\n", "")))
                capture("available", shown(u))

                val downloading = CarLinkUpdateDialog(a,
                    a.getString(R.string.carlink_update_downloading_title, "v1.0.3"), "")
                    .progress(true).body(a.getString(R.string.carlink_update_download_body))
                    .show(null, CarLinkUpdateAction(R.string.carlink_update_cancel) {})
                downloading.update(41, 12_300_000L, 30_000_000L)
                capture("downloading", downloading)

                capture("verifying", CarLinkUpdateDialog(a, a.getString(R.string.carlink_update_verifying_title),
                    a.getString(R.string.carlink_update_version, "v1.0.3"))
                    .progress(false).body(a.getString(R.string.carlink_update_verifying_body))
                    .show(null, CarLinkUpdateAction(R.string.carlink_update_cancel) {}))

                // Use a real temporary file so the controller finds a saved APK.
                val saved = tmp.newFolder()
                val real = File(saved, file.name).apply { writeText("verified") }
                set(u, "apk", real)
                call(u, "showPermission")
                capture("permission", shown(u))
                call(u, "showInstalling", r, file)
                capture("installing", shown(u))
                // Show the public path the driver normally sees, without writing to shared storage.
                val publicFile = object : File(file.absolutePath) {
                    override fun isFile(): Boolean = true
                }
                set(u, "publicInstallCopy", publicFile)
                call(u, "showFailure", r, LegacyUpdateError.INSTALL, false)
                capture("install-failed", shown(u))
                set(u, "publicInstallCopy", null)
                set(u, "apk", null)
                call(u, "showFailure", r, LegacyUpdateError.INSTALL, false)
                capture("install-failed-no-copy", shown(u))
                call(u, "showFailure", r, LegacyUpdateError.DOWNLOAD, false)
                capture("download-failed", shown(u))
            } finally {
                u.close()
                controller.pause().stop().destroy()
            }
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    @Test fun arabicScreenshotsOfTheAboutUpdatesSection() {
        RuntimeEnvironment.setQualifiers("ar-w1920dp-h720dp-land-mdpi")
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val a = controller.get()
        a.applicationInfo.flags = a.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
        val w = 1920
        val h = 720
        val dm = a.resources.displayMetrics
        dm.widthPixels = w
        dm.heightPixels = h
        val factor = com.carlink.legacy.ui.CarLinkScale.factor(
            com.carlink.legacy.ui.LegacySettingsPrefs.interfaceScale(a), minOf(w, h) / dm.density)
        com.carlink.legacy.ui.CarLinkScale.noteUnscaledDensity(a, dm.density)
        val density = dm.density * factor
        dm.density = density
        dm.scaledDensity = density * a.resources.configuration.fontScale
        dm.densityDpi = (160 * density).toInt()
        val u = CarLinkLegacyUpdater(a)
        try {
            var available = false
            val about = com.carlink.legacy.ui.CarLinkAboutLayout(a, com.carlink.legacy.ui.CarLinkPalette.Dark,
                object : com.carlink.legacy.ui.CarLinkAboutLayout.Updates {
                    override fun onCheckForUpdate() {}
                    override fun updateAvailableLabel(): String? = u.availableLabel()
                    override fun updateDescription(): String = u.aboutDescription()
                    override fun onUpdateChannelChanged() { u.channelChanged() }
                }) {}
            a.setContentView(about)
            about.layoutDirection = View.LAYOUT_DIRECTION_RTL
            a.getSharedPreferences("carlink_legacy_updates", 0).edit()
                .putLong("last_success", System.currentTimeMillis()).apply()

            for (state in listOf("idle", "available")) {
                available = state == "available"
                set(u, "availableRelease", if (available) release("CarLinkBox Lite v1.0.3") else null)
                about.refreshUpdates()
                shadowOf(android.os.Looper.getMainLooper()).idle()
                val ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
                val hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                about.measure(ws, hs)
                about.layout(0, 0, w, h)

                val card = com.carlink.legacy.ui.CarLinkAboutLayout::class.java.getDeclaredField("updatesCard")
                    .apply { isAccessible = true }.get(about) as ViewGroup
                var parent = card.parent
                while (parent != null && parent !is android.widget.ScrollView) parent = parent.parent
                val scroll = parent as android.widget.ScrollView
                val bounds = android.graphics.Rect(0, 0, card.width, card.height)
                scroll.offsetDescendantRectToMyCoords(card, bounds)
                scroll.scrollTo(0, (bounds.top - (12 * density).toInt()).coerceAtLeast(0))
                about.measure(ws, hs)
                about.layout(0, 0, w, h)

                val visible = android.graphics.Rect()
                assertTrue(card.getGlobalVisibleRect(visible))
                assertEquals("updates card is fully visible", card.height, visible.height())
                val labels = all(card).filterIsInstance<TextView>().map { it.text.toString() }
                assertTrue(labels.toString(), labels.contains(u.aboutDescription()))
                for (id in listOf(R.string.carlink_about_updates, R.string.carlink_update_check_now,
                    R.string.carlink_update_auto, R.string.carlink_update_tests)) {
                    assertTrue(labels.toString(), labels.contains(a.getString(id)))
                }
                if (available) {
                    assertTrue(labels.toString(), labels.contains(a.getString(R.string.carlink_update_available, "v1.0.3")))
                }
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                about.draw(Canvas(bmp))
                val out = File("build/outputs/carlink-legacy-screenshots").apply { mkdirs() }
                File(out, "updater-about-" + state + "-ar-1920x720.png").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bmp.recycle()
            }
        } finally {
            u.close()
            controller.pause().stop().destroy()
        }
    }
}

package com.carlink.legacy.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Verifies CarLink's legacy Android Views UI renders cleanly in Arabic RTL across all three
 * target car head-unit resolutions (1920x720, 1024x600, 800x480) and saves PNG previews.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkLegacyUiScreenshotTest {

    private val sizes = listOf(
        Triple("1920x720", 1920, 720),
        Triple("1024x600", 1024, 600),
        Triple("800x480", 800, 480),
    )

    private fun rtlContext(widthPx: Int, heightPx: Int, density: Float = 1.0f): Context {
        val base = RuntimeEnvironment.getApplication()
        val cfg = Configuration(base.resources.configuration)
        val locale = Locale("ar")
        Locale.setDefault(locale)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        val ctx = base.createConfigurationContext(cfg)
        ctx.resources.displayMetrics.widthPixels = widthPx
        ctx.resources.displayMetrics.heightPixels = heightPx
        ctx.resources.displayMetrics.density = density
        ctx.resources.displayMetrics.densityDpi = (160 * density).toInt()
        // The density CarLinkLegacyActivity.attachBaseContext gives them on the head unit (CarLinkScale),
        // set on this context so its size and language stay.
        val factor = CarLinkScale.factor(LegacySettingsPrefs.interfaceScale(ctx),
            minOf(widthPx, heightPx) / density)
        CarLinkScale.noteUnscaledDensity(ctx, density)
        ctx.resources.displayMetrics.density = density * factor
        ctx.resources.displayMetrics.scaledDensity = density * factor * ctx.resources.configuration.fontScale
        ctx.resources.displayMetrics.densityDpi = (160 * density * factor).toInt()
        return ctx
    }

    private fun renderToPng(view: View, widthPx: Int, heightPx: Int, fileName: String) {
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, widthPx, heightPx)
        assertEquals(widthPx, view.measuredWidth)
        assertEquals(heightPx, view.measuredHeight)

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        view.draw(canvas)

        val outDir = File("build/outputs/carlink-legacy-screenshots").apply { mkdirs() }
        FileOutputStream(File(outDir, fileName)).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
    }

    @Test
    fun homeScreenRendersWithVisibleDialAtAllCarResolutions() {
        val noop = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() {}
            override fun onUsbConnect() {}
            override fun onStartSelf() {}
            override fun onOpenSettings() {}
            override fun onSelectPhoneOrMode() {}
            override fun onOpenNetwork() {}
            override fun onOpenBluetooth() {}
        }
        for ((tag, w, h) in sizes) {
            val ctx = rtlContext(w, h)
            val home = CarLinkHomeLayout(ctx, CarLinkPalette.Dark, noop)
            home.render(CarLinkHomeLayout.State(
                phoneName = "iPhone",
                engineLabel = "CarPlay",
                networkLabel = "Wi-Fi Direct",
                boxAttachedName = "AutoKit",
                bluetoothOn = true,
            ))
            renderToPng(home, w, h, "home-ar-$tag.png")
            assertTrue("Dial width must be > 0 at $tag", home.dialView.width >= 120)
            assertTrue("Dial height must be > 0 at $tag", home.dialView.height >= 120)
            assertEquals("Dial must stay square at $tag", home.dialView.width, home.dialView.height)
        }
    }

    @Test
    fun settingsScreenRendersModernCategoryOrderAtAllCarResolutions() {
        assertEquals(
            listOf(
                CarLinkSettingsLayout.Tab.CONNECTION,
                CarLinkSettingsLayout.Tab.AUTOKIT,
                CarLinkSettingsLayout.Tab.AI_BOX,
                CarLinkSettingsLayout.Tab.DISPLAY,
                CarLinkSettingsLayout.Tab.SOUND,
                CarLinkSettingsLayout.Tab.NAVIGATION,
                CarLinkSettingsLayout.Tab.CAR,
                CarLinkSettingsLayout.Tab.GENERAL,
                CarLinkSettingsLayout.Tab.EXTRA_FEATURES,
            ),
            CarLinkSettingsLayout.Tab.values().toList(),
        )
        val noop = object : CarLinkSettingsLayout.Callbacks {
            override fun onBack() {}
            override fun onOpenAbout() {}
            override fun onLearnWheelKey(role: com.shilapi.xcertplay.WheelZoomSettings.Role) {}
            override fun wheelKeyBeingLearnt(): com.shilapi.xcertplay.WheelZoomSettings.Role? = null
            override fun onEnableWheelKeys() {}
            override fun onOpenAutoKit() {}
            override fun onLaunchAiBox() {}
            override fun onOpenDiagnostics() {}
            override fun onPickIphone() {}
            override fun onEditNetwork(sameWifi: Boolean) {}
            override fun onSetupAgain() {}
            override fun onChooseLanguage() {}
            override fun onAppearanceChanged() {}
            override fun onLocationWanted() {}
            override fun onScaleChanged() = Unit
            override fun onBackup() = Unit
            override fun onRestore() = Unit
        }
        for ((tag, w, h) in sizes) {
            val ctx = rtlContext(w, h)
            val settings = CarLinkSettingsLayout(ctx, CarLinkPalette.Dark, noop)
            for (tab in CarLinkSettingsLayout.Tab.values()) {
                settings.selectTab(tab)
                renderToPng(settings, w, h, "settings-${tab.name.lowercase()}-ar-$tag.png")
            }
            assertTrue("About ends the category list at $tag", texts(settings).contains(ctx.getString(R.string.carlink_settings_about)))
        }
    }

    /** The Advanced and Lab engine rows added from the main edition, with Show advanced on and Lab unlocked. */
    @Test
    fun settingsAdvancedCardsShowTheMainEditionEngineRows() {
        val ctx = rtlContext(1920, 720)
        LegacySettingsPrefs.setShowAdvanced(ctx, true)
        LegacySettingsPrefs.setLabUnlocked(ctx, true)
        val settings = CarLinkSettingsLayout(ctx, CarLinkPalette.Dark, noopSettings())
        val scroll = CarLinkSettingsLayout::class.java.getDeclaredField("contentScrollView")
            .apply { isAccessible = true }.get(settings) as android.widget.ScrollView
        val expected = mapOf(
            CarLinkSettingsLayout.Tab.CONNECTION to R.string.carlink_advanced_cp_usb_charging_title,
            CarLinkSettingsLayout.Tab.DISPLAY to R.string.carlink_advanced_cp_scale_title,
            CarLinkSettingsLayout.Tab.SOUND to R.string.carlink_advanced_aa_sink_title,
            CarLinkSettingsLayout.Tab.CAR to R.string.carlink_advanced_aa_rotary_title,
            CarLinkSettingsLayout.Tab.GENERAL to R.string.carlink_advanced_cp_debug_title,
        )
        for ((tab, title) in expected) {
            settings.selectTab(tab)
            assertTrue("$tab shows the added advanced rows", texts(settings).contains(ctx.getString(title)))
            renderToPng(settings, 1920, 720, "settings-advanced-${tab.name.lowercase()}-top-ar-1920x720.png")
            val content = scroll.getChildAt(0)
            var y = 600
            var page = 1
            while (y < content.height - 120) {
                scroll.scrollTo(0, y)
                renderToPng(settings, 1920, 720, "settings-advanced-${tab.name.lowercase()}-p$page-ar-1920x720.png")
                y += 600
                page++
            }
        }
        settings.selectTab(CarLinkSettingsLayout.Tab.AUTOKIT)
        assertTrue(texts(settings).contains(ctx.getString(R.string.carlink_box_info_title)))
        renderToPng(settings, 1920, 720, "settings-autokit-ar-1920x720.png")
        LegacySettingsPrefs.setShowAdvanced(ctx, false)
        LegacySettingsPrefs.setLabUnlocked(ctx, false)
    }

    @Test
    fun aboutScreenShowsTheUpdaterWhereTheMainEditionHasIt() {
        for ((tag, w, h) in sizes) {
            val ctx = rtlContext(w, h)
            ctx.applicationInfo.flags = ctx.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
            val about = CarLinkAboutLayout(ctx, CarLinkPalette.Dark, object : CarLinkAboutLayout.Updates {
                override fun onCheckForUpdate() {}
                override fun updateAvailableLabel(): String? = null
            }) {}
            renderToPng(about, w, h, "about-updates-ar-$tag.png")
            val shown = texts(about)
            assertTrue(shown.contains(ctx.getString(R.string.carlink_about_updates)))
            assertTrue(shown.contains(ctx.getString(R.string.carlink_update_check_now)))
            assertTrue(shown.contains(ctx.getString(R.string.carlink_update_auto)))
            assertTrue(shown.contains(ctx.getString(R.string.carlink_update_tests)))

            val settings = CarLinkSettingsLayout(ctx, CarLinkPalette.Dark, noopSettings())
            settings.openTab(CarLinkSettingsLayout.Tab.GENERAL)
            assertTrue("the updater left Settings", !texts(settings).contains(ctx.getString(R.string.carlink_update_check_now)))
        }
    }

    private fun noopSettings() = object : CarLinkSettingsLayout.Callbacks {
        override fun onBack() {}
        override fun onOpenAbout() {}
        override fun onLearnWheelKey(role: com.shilapi.xcertplay.WheelZoomSettings.Role) {}
        override fun wheelKeyBeingLearnt(): com.shilapi.xcertplay.WheelZoomSettings.Role? = null
        override fun onEnableWheelKeys() {}
        override fun onOpenAutoKit() {}
        override fun onLaunchAiBox() {}
        override fun onOpenDiagnostics() {}
        override fun onPickIphone() {}
        override fun onEditNetwork(sameWifi: Boolean) {}
        override fun onSetupAgain() {}
        override fun onChooseLanguage() {}
        override fun onAppearanceChanged() {}
        override fun onLocationWanted() {}
        override fun onScaleChanged() = Unit
        override fun onBackup() = Unit
        override fun onRestore() = Unit
    }

    @Test
    fun aboutScreenShowsTheSupportEmailAndOpensIt() {
        val ctx = rtlContext(1920, 720)
        ctx.applicationInfo.flags = ctx.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
        val about = CarLinkAboutLayout(ctx, CarLinkPalette.Dark, object : CarLinkAboutLayout.Updates {
            override fun onCheckForUpdate() {}
            override fun updateAvailableLabel(): String? = null
        }) {}
        renderToPng(about, 1920, 720, "about-contact-top-ar-1920x720.png")
        assertEquals(View.LAYOUT_DIRECTION_RTL, about.layoutDirection)
        val shown = texts(about)
        assertTrue(shown.contains("alhazmi.n.car@gmail.com"))
        assertTrue(shown.contains("تواصل"))
        assertTrue(!shown.any { it.contains("@users.noreply.github.com") })

        fun findEmail(view: View): View? {
            if (view is android.widget.TextView && view.text.toString() == "alhazmi.n.car@gmail.com") return view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = findEmail(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val email = checkNotNull(findEmail(about))
        val root = about.getChildAt(0) as android.view.ViewGroup
        val scroll = (0 until root.childCount).map { root.getChildAt(it) }
            .filterIsInstance<android.widget.ScrollView>().first()
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        renderToPng(about, 1920, 720, "about-contact-ar-1920x720.png")
        val visible = android.graphics.Rect()
        assertTrue("support email is visible", email.getLocalVisibleRect(visible))
        assertEquals(email.height, visible.height())

        val app = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication())
        while (app.nextStartedActivity != null) { }
        var row: View = email
        while (!row.isClickable) row = row.parent as View
        assertTrue(row.performClick())
        val intent = checkNotNull(app.nextStartedActivity)
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("mailto:alhazmi.n.car@gmail.com", intent.dataString)
    }

    /** Every text a view shows, its child views included. */
    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is android.widget.TextView) out += view.text.toString()
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) out += texts(view.getChildAt(i))
        return out
    }

    @Test
    fun aboutScreenShowsBaseAndPortCreditsFromBuildConfig() {
        val ctx = rtlContext(1024, 600)
        val about = CarLinkAboutLayout(ctx, CarLinkPalette.Dark) {}
        renderToPng(about, 1024, 600, "about-ar-1024x600.png")
        assertEquals("DiPlay-Legacy-Android", com.shilapi.xcertplay.host.BuildConfig.BASE_ENGINE_NAME)
        assertEquals("0.4.25", com.shilapi.xcertplay.host.BuildConfig.BASE_ENGINE_VERSION)
        assertEquals("2.5.4", com.shilapi.xcertplay.host.BuildConfig.CARLINK_PORT_VERSION)
        assertEquals(10217, com.shilapi.xcertplay.host.BuildConfig.CARLINK_PORT_CODE)
    }

    @Test
    fun aboutScreenShowsThisEditionsCreditAndProjectCode() {
        val cases = listOf(
            Triple("1920x720", 1920 to 720, 1f),
            Triple("800x480", 800 to 480, 1f),
            Triple("portrait-1080x2340", 1080 to 2340, 3f),
        )
        for ((tag, size, density) in cases) {
            val (w, h) = size
            val ctx = rtlContext(w, h, density)
            ctx.applicationInfo.flags = ctx.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
            val about = CarLinkAboutLayout(ctx, CarLinkPalette.Dark) {}
            renderToPng(about, w, h, "about-project-ar-$tag.png")
            val shown = texts(about)
            val creditAt = shown.indexOf(ltrValue("nezar alhazmi"))
            assertTrue("credit at $tag", creditAt > 0 && creditAt + 1 < shown.size)
            assertEquals("label at $tag", "المطور", shown[creditAt - 1])
            assertEquals("nickname at $tag", ltrValue("0nezar0"), shown[creditAt + 1])
            assertEquals("adapters at $tag", "يعمل مباشرة على شاشة السيارة، ويدعم قطعة AutoKit وقطعة AI Box.",
                ctx.getString(R.string.carlink_about_project_adapters))
            assertEquals("adapters at $tag", ctx.getString(R.string.carlink_about_project_adapters), shown[creditAt + 2])
            assertEquals("title once at $tag", 1, shown.count { it == "CarLinkBox Lite" })
            assertEquals("developer once at $tag", 1, shown.count { it.contains("nezar alhazmi") })
            assertTrue("no repeated adapter support at $tag",
                shown.drop(creditAt - 1).take(3).count { it.contains("AutoKit") } == 1)
            assertEquals("امسح الرمز لصفحة التنزيل والتحديثات", ctx.getString(R.string.carlink_about_project_qr))
            assertTrue("caption at $tag", shown.contains(ctx.getString(R.string.carlink_about_project_qr)))
            assertEquals("CarLinkBox Lite · 0nezar0", ctx.getString(R.string.carlink_about_project_qr_caption))
            val nameAt = shown.indexOf(ltrValue("CarLinkBox Lite · 0nezar0"))
            assertTrue("name caption at $tag", nameAt >= 0)
            assertEquals("page link under the name caption at $tag",
                ltrValue("0nezar0.github.io/carlink-releases/lite/"), shown[nameAt + 1])
            assertTrue("existing credit at $tag", shown.contains(ctx.getString(R.string.carlink_legacy_base_note)))

            val qr = about.findViewWithTag<android.widget.ImageView>(CarLinkAboutLayout.PROJECT_QR_TAG)
            org.junit.Assert.assertNotNull("QR at $tag", qr)
            assertTrue("QR size at $tag", qr.width > 0 && qr.width == qr.height)
            val drawn = Bitmap.createBitmap(qr.width, qr.height, Bitmap.Config.ARGB_8888)
            qr.draw(Canvas(drawn))
            assertEquals("https://0nezar0.github.io/carlink-releases/lite/", decodeReportQr(drawn))
            drawn.recycle()

            val position = IntArray(2)
            val origin = IntArray(2)
            qr.getLocationInWindow(position)
            about.getLocationInWindow(origin)
            assertTrue("QR inside width at $tag", position[0] >= origin[0] && position[0] + qr.width <= origin[0] + w)
            if (tag == "1920x720") {
                assertTrue("QR visible on the car screen", position[1] + qr.height <= origin[1] + h)
            } else if (tag == "portrait-1080x2340") {
                // The phone puts the code under the credit; show it scrolled into view as well.
                val root = about.getChildAt(0) as android.view.ViewGroup
                val scroll = (0 until root.childCount).map { root.getChildAt(it) }
                    .filterIsInstance<android.widget.ScrollView>().first()
                scroll.scrollTo(0, (ctx.resources.displayMetrics.density * 200).toInt())
                renderToPng(about, w, h, "about-project-scrolled-ar-$tag.png")
            }
        }
    }

    @Test
    fun connectionTypeSheetRendersOnHeadUnitAndPhonePortrait() {
        val noop = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() {}
            override fun onUsbConnect() {}
            override fun onStartSelf() {}
            override fun onOpenSettings() {}
            override fun onSelectPhoneOrMode() {}
            override fun onOpenNetwork() {}
            override fun onOpenBluetooth() {}
        }
        val cases = listOf(Triple("1024x600", 1024 to 600, 1f), Triple("portrait-1080x2340", 1080 to 2340, 3f))
        for ((tag, size, density) in cases) {
            val (w, h) = size
            LegacySettingsPrefs.seedEngine(RuntimeEnvironment.getApplication())
            val ctx = rtlContext(w, h, density)
            ctx.applicationInfo.flags = ctx.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
            val home = CarLinkHomeLayout(ctx, CarLinkPalette.Dark, noop)
            home.render(CarLinkHomeLayout.State(phoneName = "iPhone", engineLabel = "CarPlay", bluetoothOn = true,
                networkLabel = ctx.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct)))
            val sheet = connectionTypeSheet(ctx, com.carlink.legacy.connection.LegacyWirelessPath.WIFI_DIRECT)
            val panel = sheet.buildPanel()
            val sheetW = sheet.panelWidth()
            val holder = android.widget.FrameLayout(ctx).apply {
                addView(home, android.widget.FrameLayout.LayoutParams(-1, -1))
                addView(View(ctx).apply { setBackgroundColor(0x8C000000.toInt()) }, android.widget.FrameLayout.LayoutParams(-1, -1))
                addView(panel, android.widget.FrameLayout.LayoutParams(sheetW, -2,
                    android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL))
            }
            renderToPng(holder, w, h, "connection-type-ar-$tag.png")
            assertTrue(panel.height in 1..h)
        }
    }

    @Test
    fun phonePortraitRendersModernNarrowStructure() {
        val homeNoop = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() {}
            override fun onUsbConnect() {}
            override fun onStartSelf() {}
            override fun onOpenSettings() {}
            override fun onSelectPhoneOrMode() {}
            override fun onOpenNetwork() {}
            override fun onOpenBluetooth() {}
        }
        val settingsNoop = object : CarLinkSettingsLayout.Callbacks {
            override fun onBack() {}
            override fun onOpenAbout() {}
            override fun onLearnWheelKey(role: com.shilapi.xcertplay.WheelZoomSettings.Role) {}
            override fun wheelKeyBeingLearnt(): com.shilapi.xcertplay.WheelZoomSettings.Role? = null
            override fun onEnableWheelKeys() {}
            override fun onOpenAutoKit() {}
            override fun onLaunchAiBox() {}
            override fun onOpenDiagnostics() {}
            override fun onPickIphone() {}
            override fun onEditNetwork(sameWifi: Boolean) {}
            override fun onSetupAgain() {}
            override fun onChooseLanguage() {}
            override fun onAppearanceChanged() {}
            override fun onLocationWanted() {}
            override fun onScaleChanged() = Unit
            override fun onBackup() = Unit
            override fun onRestore() = Unit
        }
        val w = 1080
        val h = 2340
        val home = CarLinkHomeLayout(rtlContext(w, h, 3f), CarLinkPalette.Dark, homeNoop)
        home.render(CarLinkHomeLayout.State(engineLabel = "CarPlay", networkLabel = "Wi-Fi Direct"))
        renderToPng(home, w, h, "home-ar-portrait-1080x2340.png")

        val settings = CarLinkSettingsLayout(rtlContext(w, h, 3f), CarLinkPalette.Dark, settingsNoop)
        renderToPng(settings, w, h, "settings-grid-ar-portrait-1080x2340.png")
        settings.openTab(CarLinkSettingsLayout.Tab.CONNECTION)
        renderToPng(settings, w, h, "settings-connection-ar-portrait-1080x2340.png")
        settings.openTab(CarLinkSettingsLayout.Tab.EXTRA_FEATURES)
        renderToPng(settings, w, h, "settings-extra_features-ar-portrait-1080x2340.png")
        assertTrue(settings.handleBack())
        assertTrue(!settings.handleBack())

        val about = CarLinkAboutLayout(rtlContext(w, h, 3f), CarLinkPalette.Dark) {}
        renderToPng(about, w, h, "about-ar-portrait-1080x2340.png")
    }

    @Test
    fun phoneSheetRendersOnHeadUnitAndPhonePortrait() {
        val noop = object : CarLinkHomeLayout.Callbacks {
            override fun onPrimaryConnect() {}
            override fun onUsbConnect() {}
            override fun onStartSelf() {}
            override fun onOpenSettings() {}
            override fun onSelectPhoneOrMode() {}
            override fun onOpenNetwork() {}
            override fun onOpenBluetooth() {}
        }
        val cases = listOf(Triple("1024x600", 1024 to 600, 1f), Triple("portrait-1080x2340", 1080 to 2340, 3f))
        for ((tag, size, density) in cases) {
            val (w, h) = size
            val app = RuntimeEnvironment.getApplication()
            com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:01", "Nizar iPhone")
            com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:02", "Family iPhone")
            LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:03", "Pixel")
            LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:04", "Galaxy S24")
            val ctx = rtlContext(w, h, density)
            ctx.applicationInfo.flags = ctx.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL
            val home = CarLinkHomeLayout(ctx, CarLinkPalette.Dark, noop)
            home.render(CarLinkHomeLayout.State(phoneName = "Family iPhone", engineLabel = "CarPlay", bluetoothOn = true,
                networkLabel = ctx.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct)))
            val sheet = phonesSheet(ctx, SavedPhones.list(ctx), {}, {}, {})
            val panel = sheet.buildPanel()
            val sheetW = sheet.panelWidth()
            val holder = android.widget.FrameLayout(ctx).apply {
                addView(home, android.widget.FrameLayout.LayoutParams(-1, -1))
                addView(View(ctx).apply { setBackgroundColor(0x8C000000.toInt()) }, android.widget.FrameLayout.LayoutParams(-1, -1))
                addView(panel, android.widget.FrameLayout.LayoutParams(sheetW, -2,
                    android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL))
            }
            renderToPng(holder, w, h, "phones-ar-$tag.png")
            assertTrue(panel.height in 1..h)
        }
    }
}

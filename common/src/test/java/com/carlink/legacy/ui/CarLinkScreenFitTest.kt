package com.carlink.legacy.ui

import android.content.Context
import com.carlink.legacy.autokit.AutoKitLink
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.lang.reflect.Proxy
import java.util.Locale

/** No option may be cut off or pushed out of the screen, on phones and small head units, in both languages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLinkScreenFitTest {
    /** Width and height in dp, less the system bars, and the font scale. */
    private val screens = listOf(
        // Phones (portrait & landscape, normal & large font)
        Triple(320, 500, 1f), Triple(360, 640, 1f), Triple(412, 820, 1f), Triple(360, 700, 1.3f),
        Triple(640, 360, 1f), Triple(820, 412, 1f),
        // Head units (800x480, 1024x600, 1280x480, 1280x720, 1920x720 at mdpi/hdpi)
        Triple(533, 320, 1f), Triple(740, 312, 1f), Triple(800, 336, 1f), Triple(853, 320, 1f), Triple(860, 360, 1.3f),
        Triple(800, 480, 1f), Triple(1024, 600, 1f), Triple(1280, 480, 1f), Triple(1280, 720, 1f),
        // 1920x720 or 1280x480, 1024x600 and 800x480 as CarLinkScale.fit draws them
        Triple(1156, 433, 1f), Triple(741, 434, 1f), Triple(723, 434, 1f),
        // Tablets (portrait & landscape)
        Triple(600, 960, 1f), Triple(768, 1024, 1f), Triple(1024, 768, 1f),
    )
    private val density = 1.5f

    private fun context(language: String, w: Int, h: Int, font: Float, d: Float = density): Context {
        val base = RuntimeEnvironment.getApplication()
        base.applicationInfo.flags = base.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL // as in mobile's manifest
        val locale = Locale(language)
        val cfg = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
            screenWidthDp = w
            screenHeightDp = h
            densityDpi = (160 * d).toInt()
            fontScale = font
        }
        return base.createConfigurationContext(cfg).apply {
            resources.displayMetrics.let {
                it.density = d
                it.scaledDensity = d * font
                it.widthPixels = (w * d).toInt()
                it.heightPixels = (h * d).toInt()
            }
        }
    }

    private inline fun <reified T> noop(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    private fun problems(view: View, w: Int, h: Int, name: String): List<String> {
        view.layoutDirection = view.resources.configuration.layoutDirection
        val pw = (w * density).toInt()
        val ph = (h * density).toInt()
        repeat(2) {
            view.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, pw, ph)
        }
        val bitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File("build/outputs/carlink-legacy-fit").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return ArrayList<String>().also { walk(view, name, it) }
    }

    private fun walk(view: View, name: String, out: MutableList<String>) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout
            val shown = view.height - view.compoundPaddingTop - view.compoundPaddingBottom
            if (layout == null || view.width == 0) out += "$name: no room for '${view.text}'"
            else {
                if ((0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }) out += "$name: shortened '${view.text}'"
                if (layout.height > shown + 1) out += "$name: cut in height '${view.text}'"
            }
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.width > 0 && child.isClickableOrText()) {
                val label = (child as? TextView)?.text ?: child.javaClass.simpleName
                if (child.left < 0 || child.right > view.width) out += "$name: '$label' leaves its row sideways"
                if (view !is ScrollView && view !is android.widget.AbsListView && (child.top < 0 || child.bottom > view.height)) out += "$name: '$label' leaves its box in height"
            }
            walk(child, name, out)
        }
    }

    private fun View.isClickableOrText() = isClickable || this is TextView || this is ViewGroup

    @Test
    fun nothingIsCutOffOnHome() {
        val states = mapOf(
            "empty" to CarLinkHomeLayout.State(engineLabel = "CarPlay", networkLabel = "NET"),
            "self" to CarLinkHomeLayout.State(engineLabel = "Android Auto", networkLabel = "NET", engineChosen = true,
                offersSelf = true, phoneOnCable = true),
            "connected" to CarLinkHomeLayout.State(phoneName = "iPhone", engineLabel = "Android Auto", networkLabel = "NET",
                connected = true, bluetoothOn = true),
            "waiting" to CarLinkHomeLayout.State(engineLabel = "Android Auto", networkLabel = "NET", engineChosen = true,
                waitingForPhone = true),
        )
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) for ((state, value) in states) {
            val c = context(language, w, h, font)
            val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
            home.render(value.copy(networkLabel = c.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_hotspot)))
            found += problems(home, w, h, "home-$state-$language-${w}x$h-$font")
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffWhileABoxConnects() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
            val c = context(language, w, h, font)
            val idle = CarLinkHomeLayout.State(bluetoothOn = true, networkLabel = "Wi-Fi Direct")
            val states = mapOf(
                "attached" to idle.copy(boxAttachedName = "AutoKit"),
                "reaching" to idle.withBox(c, AutoKitLink.State(1)),
                "phone" to idle.withBox(c, AutoKitLink.State(2, boxName = "AutoBox-1234")),
                "picture" to idle.withBox(c, AutoKitLink.State(3, engine = "Android Auto")),
                "refused" to idle.withBox(c, AutoKitLink.State(1, permissionRefused = true)),
                "connected" to idle.withBox(c, AutoKitLink.State(4, connected = true, engine = "CarPlay"), "AutoKit"),
            )
            for ((state, value) in states) {
                val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
                home.render(value)
                found += problems(home, w, h, "box-$state-$language-${w}x$h-$font")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffInTheSetup() {
        val found = ArrayList<String>()
        val permissions = CarLinkSetup.items(33).mapIndexed { i, (item, names) -> SetupPermission(item, names, i % 3 == 0) }
        val base = SetupState(permissions = permissions, carName = "Changan-T7", hotspot = "CAR-WIFI-5G",
            known = listOf(SetupPhone("1", "Nezar", null), SetupPhone("2", "Sara's iPhone", com.shilapi.xcertplay.mirroring.PhoneKind.IPHONE)))
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
            val c = context(language, w, h, font)
            val states = SetupStep.values().associate { it.name.lowercase() to base.copy(step = it) } + mapOf(
                "cable" to base.copy(step = SetupStep.PAIR, cable = true),
                "btoff" to base.copy(step = SetupStep.PAIR, bluetoothOn = false, carName = null),
            )
            for ((name, state) in states) {
                val view = CarLinkSetupLayout(c, CarLinkPalette.Dark, noop())
                view.render(state)
                found += problems(view, w, h, "setup-$name-$language-${w}x$h-$font")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffWhileWaitingForCarPlay() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
            val c = context(language, w, h, font)
            fun text(id: Int) = c.getString(id)
            val states = mapOf(
                "reaching" to CarLinkHomeLayout.Attempt(0, false, true),
                "linking" to CarLinkHomeLayout.Attempt(2, false, true, hint = text(com.shilapi.xcertplay.host.R.string.chain_hint_hotspot)),
                "silent" to CarLinkHomeLayout.Attempt(0, true, true),
                "failed" to CarLinkHomeLayout.Attempt(1, false, true, problem = text(com.shilapi.xcertplay.host.R.string.connection_interrupted_retrying),
                    technical = "[11/12] RFCOMM · 15.0s", action = text(com.shilapi.xcertplay.host.R.string.retry_carplay_connection)),
            )
            for ((state, attempt) in states) {
                val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
                home.render(CarLinkHomeLayout.State(phoneName = "iPhone", networkLabel = text(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct),
                    connecting = true, bluetoothOn = true, attempt = attempt))
                found += problems(home, w, h, "wait-$state-$language-${w}x$h-$font")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffWhileWaitingForAndroidAuto() {
        val found = ArrayList<String>()
        val states = com.andrerinas.openheadunit.aap.AapProjectionActivity.OverlayState.values().filter { it.name != "HIDDEN" }
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) for (state in states) for (self in listOf(false, true)) {
            val c = context(language, w, h, font)
            val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
            home.render(CarLinkHomeLayout.State(engineLabel = "Android Auto", engineChosen = true, connecting = true, bluetoothOn = true,
                networkLabel = if (self) "Android Auto" else c.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct),
                attempt = CarLinkAndroidAutoWaiting.attempt(state, if (state.name == "STARTING") 2 else 0, !self, self, c::getString)))
            found += problems(home, w, h, "aa-${state.name.lowercase()}-${if (self) "self" else "phone"}-$language-${w}x$h-$font")
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffInSettings() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
            val c = context(language, w, h, font)
            LegacySettingsPrefs.setShowAdvanced(c, true)
            val settings = CarLinkSettingsLayout(c, CarLinkPalette.Dark, noop())
            found += problems(settings, w, h, "settings-first-$language-${w}x$h-$font")
            for (tab in CarLinkSettingsLayout.Tab.values()) {
                settings.openTab(tab)
                found += problems(settings, w, h, "settings-${tab.name.lowercase()}-$language-${w}x$h-$font")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    /** "CarLink size" at its largest leaves these rooms on 800x480, 1024x600 and 360x640 screens. */
    @Test
    fun nothingIsCutOffAtTheLargestCarLinkSize() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h) in listOf(615 to 369, 788 to 462, 320 to 569)) {
            val c = context(language, w, h, 1f)
            val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
            home.render(CarLinkHomeLayout.State(phoneName = "iPhone", engineLabel = "CarPlay",
                networkLabel = c.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct), bluetoothOn = true))
            found += problems(home, w, h, "large-home-$language-${w}x$h")
            val settings = CarLinkSettingsLayout(c, CarLinkPalette.Dark, noop())
            for (tab in CarLinkSettingsLayout.Tab.values()) {
                settings.openTab(tab)
                found += problems(settings, w, h, "large-settings-${tab.name.lowercase()}-$language-${w}x$h")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffInDiagnostics() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) for (connected in listOf(false, true)) {
            val c = context(language, w, h, font)
            val view = CarLinkDiagnosticsLayout(c, CarLinkPalette.Dark, noop())
            view.setChecks(DiagnosticsSamples.checks(c, bad = !connected))
            if (connected) {
                view.setSession(DiagnosticsSamples.session(c))
                view.setPhones(DiagnosticsSamples.phones())
            } else view.setCallTest(c.getString(com.shilapi.xcertplay.host.R.string.carlink_diag_call_test_result, 42), running = false)
            view.setLog(DiagnosticsSamples.log())
            // Unrolled, for looking at: the scrolled part is only in this picture.
            if (language == "ar" && font == 1f && w in listOf(412, 1024)) problems(view, w, 2600, "diagnostics-long-$connected-$w")
            found += problems(view, w, h, "diagnostics-${if (connected) "connected" else "idle"}-$language-${w}x$h-$font")
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffInAbout() {
        val found = ArrayList<String>()
        for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
            val c = context(language, w, h, font)
            val view = CarLinkAboutLayout(c, CarLinkPalette.Dark) {}
            found += problems(view, w, h, "about-$language-${w}x$h-$font")
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun nothingIsCutOffInConnectionTypeSheet() {
        val found = ArrayList<String>()
        val app = RuntimeEnvironment.getApplication()
        for (supported in listOf(true, false)) {
            org.robolectric.Shadows.shadowOf(app.packageManager)
                .setSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT, supported)
            for (language in listOf("ar", "en")) for ((w, h, font) in screens) {
                val c = context(language, w, h, font)
                val panel = connectionTypeSheet(c, com.carlink.legacy.connection.LegacyWirelessPath.SAME_WIFI).buildPanel()
                found += problems(panel, minOf(w, 664), h, "connection-type-$supported-$language-" + w + "x" + h + "-" + font)
            }
            for (language in listOf("ar", "en")) for ((w, h) in listOf(800 to 480, 1024 to 600, 1280 to 480)) {
                val c = context(language, w, h, 1f, d = 1.0f)
                val panel = connectionTypeSheet(c, com.carlink.legacy.connection.LegacyWirelessPath.SAME_WIFI).buildPanel()
                found += problems(panel, minOf(w, 664), h, "connection-type-$supported-$language-" + w + "x" + h + "-mdpi")
            }
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }

    @Test
    fun screensStayClearOfTheSystemBars() {
        val c = context("ar", 412, 820, 1f)
        val bars = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 40, 0, 70)).build()
        for (view in listOf(CarLinkHomeLayout(c, CarLinkPalette.Dark, noop()), CarLinkSettingsLayout(c, CarLinkPalette.Dark, noop()),
            CarLinkAboutLayout(c, CarLinkPalette.Dark) {}, CarLinkDiagnosticsLayout(c, CarLinkPalette.Dark, noop()))) {
            repeat(2) { ViewCompat.dispatchApplyWindowInsets(view, bars) } // twice: the room is not added up
            assertEquals(40, view.paddingTop)
            assertEquals(70, view.paddingBottom)
        }
    }

    @Test
    fun latinValuesKeepTheirOrderInArabic() {
        assertEquals("\u202A30 FPS\u202C", ltrValue("30 FPS"))
        assertEquals("تلقائي", ltrValue("تلقائي"))
        assertEquals("›", ltrValue("›")) // left alone, so it still points the right way
    }

    @Test
    fun nothingIsCutOffInSheetsAndLowDpiHeadUnits() {
        val found = ArrayList<String>()
        val sheetScreens = listOf(
            Triple(360, 640, 1f), Triple(360, 700, 1.3f),
            Triple(800, 480, 1f), Triple(1024, 600, 1f), Triple(1280, 480, 1f),
        )
        for (language in listOf("ar", "en")) for ((w, h, font) in sheetScreens) {
            val c = context(language, w, h, font, d = 1.0f)
            val sheet = CarLinkSheet(c, c.getString(com.shilapi.xcertplay.host.R.string.carlink_repair_title),
                c.getString(com.shilapi.xcertplay.host.R.string.carlink_repair_body))
                .choice("iPhone", icon = com.shilapi.xcertplay.host.R.drawable.carlink_ic_phone_iphone, selected = true) {}
                .choice("Pixel", icon = com.shilapi.xcertplay.host.R.drawable.carlink_ic_android, selected = false) {}
                .button(c.getString(com.shilapi.xcertplay.host.R.string.carlink_settings_bluetooth)) { true }
                .button(c.getString(com.shilapi.xcertplay.host.R.string.carlink_home_cancel))
            val panel = sheet.buildPanel()
            val sheetW = minOf(w, 664)
            found += problems(panel, sheetW, h, "sheet-$language-${w}x$h-$font-mdpi")
            val app = RuntimeEnvironment.getApplication()
            com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:02", "Family iPhone")
            LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:04", "Galaxy S24 Ultra")
            val phones = phonesSheet(c, SavedPhones.list(c), {}, {}, {}).buildPanel()
            found += problems(phones, sheetW, h, "phones-$language-${w}x$h-$font-mdpi")
        }
        // Low-dpi (mdpi 1.0f) head unit check for Home, Settings Extra features, and About
        for (language in listOf("ar", "en")) for ((w, h) in listOf(800 to 480, 1024 to 600, 1280 to 480)) {
            val c = context(language, w, h, 1f, d = 1.0f)
            val home = CarLinkHomeLayout(c, CarLinkPalette.Dark, noop())
            home.render(CarLinkHomeLayout.State(phoneName = "iPhone", engineLabel = "CarPlay",
                networkLabel = c.getString(com.shilapi.xcertplay.host.R.string.carlink_home_net_direct), bluetoothOn = true))
            found += problems(home, w, h, "home-mdpi-$language-${w}x$h")

            val settings = CarLinkSettingsLayout(c, CarLinkPalette.Dark, noop())
            settings.openTab(CarLinkSettingsLayout.Tab.EXTRA_FEATURES)
            found += problems(settings, w, h, "settings-extra-mdpi-$language-${w}x$h")

            val about = CarLinkAboutLayout(c, CarLinkPalette.Dark) {}
            found += problems(about, w, h, "about-mdpi-$language-${w}x$h")
        }
        assertEquals(found.joinToString("\n"), 0, found.size)
    }
}

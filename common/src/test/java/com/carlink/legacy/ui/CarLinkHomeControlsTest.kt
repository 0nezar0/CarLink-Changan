package com.carlink.legacy.ui

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapService
import com.shilapi.xcertplay.host.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Home's controls do what the same controls do in modern CarLink. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = App::class, qualifiers = "w1024dp-h600dp-land-mdpi")
class CarLinkHomeControlsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var controller: ActivityController<CarLinkLegacyActivity>? = null
    private val activity get() = controller!!.get()

    @Before fun prepare() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_DIRECT, true)
        LegacySettingsPrefs.setConnectionMethod(app, LegacySettingsPrefs.METHOD_WIFI_DIRECT)
        // Home's ready states need the permissions granted and Bluetooth on, as on a set-up screen.
        grantPermissions()
        bluetooth(true)
        LegacySettingsPrefs.setSetupDone(app, true)
    }

    private fun grantPermissions() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.RECORD_AUDIO)
    }

    private fun bluetooth(on: Boolean) {
        val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        if (on) shadowOf(adapter).setEnabled(true) else shadowOf(adapter).setEnabled(false)
    }

    @After fun close() {
        controller?.let {
            val field = CarLinkLegacyActivity::class.java.getDeclaredField("connector").apply { isAccessible = true }
            (field.get(it.get()) as com.carlink.legacy.connection.CarLinkConnector).disconnect()
            if (ShadowDialog.getLatestDialog()?.isShowing == true) ShadowDialog.getLatestDialog().dismiss()
            it.pause().stop().destroy()
        }
        App.androidModeEnabled = false
    }

    private fun open() {
        controller = Robolectric.buildActivity(CarLinkLegacyActivity::class.java, Intent()).setup()
        settle()
        // Drain the permission question that opening the app asks.
        while (shadowOf(activity).nextStartedActivity != null) { /* discard */ }
    }

    private fun settle() {
        repeat(10) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun screen(): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    private fun s(id: Int) = activity.getString(id)

    private fun texts(view: View) = all(view).filterIsInstance<TextView>().map { it.text.toString() }

    private fun target(root: View, id: Int): View {
        val found = all(root).firstOrNull {
            it.isShown && ((it is TextView && it.text.toString() == s(id)) ||
                (it.contentDescription?.toString() == s(id)))
        } ?: throw AssertionError("No control '" + s(id) + "' in " + texts(root))
        if (found.isClickable) return found
        var v = found
        while (v.parent is View) {
            v = v.parent as View
            if (v.isClickable || !v.isEnabled) return v
        }
        return found
    }

    private fun tap(root: View, id: Int) {
        assertTrue(target(root, id).performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun dialog(): Dialog {
        val d = ShadowDialog.getLatestDialog()
        assertTrue("Expected an open sheet", d != null && d.isShowing)
        return d
    }

    private fun sheet() = dialog().window!!.decorView

    private fun assertSheet(title: Int) {
        assertTrue(screen() is CarLinkHomeLayout)
        assertTrue(texts(sheet()).contains(s(title)))
    }

    private fun assertNoSheet() {
        val d = ShadowDialog.getLatestDialog()
        assertTrue(d == null || !d.isShowing)
    }

    private fun saved() = app.getSharedPreferences("carlink_legacy_settings", Context.MODE_PRIVATE).getString("method", null)

    @Test fun connectionTypeOpensThePickerInTheSameOrderAsSettings() {
        open()
        tap(screen(), R.string.carlink_home_chip_network)
        assertSheet(R.string.carlink_home_network_sheet_title)
        val options = listOf(
            R.string.carlink_settings_method_auto,
            R.string.carlink_settings_method_same_wifi,
            R.string.carlink_settings_method_hotspot,
            R.string.carlink_settings_method_direct,
        ).map(::s)
        val shown = texts(sheet())
        assertEquals(s(R.string.carlink_home_network_sheet_title), shown[0])
        assertEquals(
            activity.getString(R.string.carlink_home_network_sheet_now, s(R.string.carlink_home_net_direct)),
            shown[1],
        )
        assertEquals(s(R.string.carlink_settings_applies_next), shown[2])
        assertEquals(options, shown.filter { it in options })
        // The explanatory text is not a separate option; the rest of the sheet is these four rows and their details.
        assertEquals(11, shown.size)
    }

    @Test fun selectingEachConnectionTypeSavesItAndUpdatesHomeAtOnce() {
        open()
        val home = screen()
        val choices = listOf(
            Triple(R.string.carlink_settings_method_same_wifi, LegacySettingsPrefs.METHOD_SAME_WIFI, R.string.carlink_settings_method_same_wifi),
            Triple(R.string.carlink_settings_method_hotspot, LegacySettingsPrefs.METHOD_CAR_HOTSPOT, R.string.carlink_home_net_hotspot),
            Triple(R.string.carlink_settings_method_direct, LegacySettingsPrefs.METHOD_WIFI_DIRECT, R.string.carlink_home_net_direct),
            Triple(R.string.carlink_settings_method_auto, LegacySettingsPrefs.METHOD_AUTOMATIC, R.string.carlink_home_net_direct),
        )
        for ((option, method, label) in choices) {
            tap(screen(), R.string.carlink_home_chip_network)
            val d = dialog()
            // Do not run the main queue: an explicit choice must already be visible when the click returns.
            assertTrue(target(sheet(), option).performClick())
            assertEquals(method, saved())
            assertEquals(method, LegacySettingsPrefs.connectionMethod(app))
            assertFalse(d.isShowing)
            assertSame(home, screen())
            val dock = dockValue(home, R.string.carlink_home_chip_network)
            if (method == LegacySettingsPrefs.METHOD_AUTOMATIC) {
                assertTrue(dock, dock == s(R.string.carlink_settings_method_auto) || dock == s(label))
            } else {
                assertEquals(s(label), dock)
            }
            settle()
            assertEquals(s(label), dockValue(home, R.string.carlink_home_chip_network))
        }
    }

    private fun dockValue(home: View, title: Int): String {
        val texts = all(home).filterIsInstance<TextView>()
        val index = texts.indexOfFirst { it.text.toString() == s(title) }
        return texts[index + 1].text.toString()
    }

    @Test fun settingsAndHomeShareTheChoice() {
        open()
        tap(screen(), R.string.carlink_home_chip_network)
        tap(sheet(), R.string.carlink_settings_method_hotspot)
        settle()
        val settings = CarLinkSettingsLayout(activity, CarLinkPalette.Dark, java.lang.reflect.Proxy.newProxyInstance(
            CarLinkSettingsLayout.Callbacks::class.java.classLoader,
            arrayOf(CarLinkSettingsLayout.Callbacks::class.java)) { _, _, _ -> null } as CarLinkSettingsLayout.Callbacks)
        settings.openTab(CarLinkSettingsLayout.Tab.CONNECTION)
        assertTrue(texts(settings).toString(), texts(settings).any { it.contains(s(R.string.carlink_settings_method_hotspot)) })

        LegacySettingsPrefs.setConnectionMethod(app, LegacySettingsPrefs.METHOD_SAME_WIFI)
        settle()
        controller!!.pause().resume()
        settle()
        tap(screen(), R.string.carlink_home_chip_network)
        assertEquals(
            activity.getString(R.string.carlink_home_network_sheet_now, s(R.string.carlink_home_net_same_wifi)),
            texts(sheet())[1],
        )
    }

    @Test fun wifiDirectIsDisabledWithAReasonOnAScreenWithoutIt() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_DIRECT, false)
        LegacySettingsPrefs.setConnectionMethod(app, LegacySettingsPrefs.METHOD_CAR_HOTSPOT)
        open()
        tap(screen(), R.string.carlink_home_chip_network)
        assertSheet(R.string.carlink_home_network_sheet_title)
        val direct = target(sheet(), R.string.carlink_settings_method_direct)
        assertFalse(direct.isEnabled)
        assertTrue(texts(direct).contains(s(R.string.carlink_diag_p2p_missing)))
        direct.performClick()
        assertEquals(LegacySettingsPrefs.METHOD_CAR_HOTSPOT, saved())
        assertTrue(dialog().isShowing)
    }

    @Test fun phoneTileOpensThePhonesSheet() {
        open()
        tap(screen(), R.string.carlink_home_chip_phone)
        assertSheet(R.string.carlink_home_phones_title)
    }

    @Test fun bluetoothTileOpensAndroidBluetoothSettings() {
        open()
        tap(screen(), R.string.carlink_home_chip_bluetooth)
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(activity).nextStartedActivity.action)
        assertTrue(screen() is CarLinkHomeLayout)
        assertNoSheet()
    }

    @Test fun settingsButtonOpensTheDefaultSettings() {
        open()
        tap(screen(), R.string.carlink_home_settings)
        val settings = screen()
        assertTrue(settings is CarLinkSettingsLayout)
        assertEquals(CarLinkSettingsLayout.Tab.CONNECTION, (settings as CarLinkSettingsLayout).selectedTab)
        assertNoSheet()
    }

    @Test fun connectButtonStartsTheChosenPhone() {
        LegacySettingsPrefs.setSelectedEngine(app, LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
        open()
        tap(screen(), R.string.carlink_home_connect)
        // First it looks which phone is connected over Bluetooth; none is, so the kind used last starts.
        var tries = 0
        while (shadowOf(app).peekNextStartedService() == null && tries++ < 30) settle()
        assertEquals(AapService.ACTION_START_WIRELESS, shadowOf(app).nextStartedService?.action)
        assertNoSheet()
    }

    @Test fun statusAndEngineLabelsOpenNothing() {
        open()
        val home = screen() as CarLinkHomeLayout
        for (label in listOf(s(R.string.carlink_home_eyebrow_ready))) {
            val text = all(home).filterIsInstance<TextView>().first { it.text.toString() == label }
            assertFalse(text.isClickable)
            assertFalse((text.parent as View).isClickable)
        }
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test fun pairButtonOpensPhonePairingInsteadOfStartingAConnection() {
        open()
        tap(screen(), R.string.carlink_home_pair_action)
        var tries = 0
        while (ShadowDialog.getLatestDialog()?.isShowing != true && tries++ < 30) settle()
        assertSheet(R.string.carlink_home_phones_title)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun phoneSheetListsSavedPhonesAndConnectsTheChosenAndroidPhone() {
        com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:01", "Nizar iPhone")
        com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:02", "Family iPhone")
        LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:03", "Pixel")
        LegacySettingsPrefs.setSelectedEngine(app, LegacySettingsPrefs.ENGINE_CARPLAY)
        open()
        tap(screen(), R.string.carlink_home_chip_phone)
        assertSheet(R.string.carlink_home_phones_title)
        val shown = texts(sheet())
        val order = listOf("Family iPhone", "Nizar iPhone", "Pixel", s(R.string.carlink_home_add_phone))
        assertEquals(shown.toString(), order, shown.filter { it in order })
        var pixel: View = all(sheet()).filterIsInstance<TextView>().first { it.text.toString() == "Pixel" }
        while (!pixel.isClickable) pixel = pixel.parent as View
        assertTrue(pixel.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(LegacySettingsPrefs.ENGINE_ANDROID_AUTO, LegacySettingsPrefs.selectedEngine(app))
        assertEquals(AapService.ACTION_START_WIRELESS, shadowOf(app).nextStartedService?.action)
        assertNoSheet()
    }

    @Test fun addPhoneFromThePhoneSheetOpensTheDeviceList() {
        open()
        tap(screen(), R.string.carlink_home_chip_phone)
        tap(sheet(), R.string.carlink_home_add_phone)
        var tries = 0
        while (ShadowDialog.getLatestDialog()?.isShowing != true && tries++ < 30) settle()
        assertSheet(R.string.carlink_home_phones_title)
        assertTrue(texts(sheet()).contains(s(R.string.carlink_home_bluetooth_settings)))
    }

    @Test fun aNewPhoneOfAnUnknownKindIsAskedAboutAndRemembered() {
        open()
        activity.useKnownPhone("AA:BB:CC:DD:EE:09", "Nezar", null)
        assertSheet(R.string.carlink_home_kind_title)
        tap(sheet(), R.string.carlink_home_kind_android)
        assertEquals("AA:BB:CC:DD:EE:09", LegacySettingsPrefs.androidPhoneAddress(app))
        assertNull(com.shilapi.xcertplay.DiPlayPreferences.phoneAddress(app))
        assertEquals(AapService.ACTION_START_WIRELESS, shadowOf(app).nextStartedService?.action)
    }


    @Test fun eachPhoneInThePhoneSheetSaysHowItCanConnect() {
        com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:01", "Nizar iPhone")
        LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:03", "Pixel")
        open()
        tap(screen(), R.string.carlink_home_chip_phone)
        // Nothing is plugged in or connected, so every phone connects wirelessly, as modern CarLink shows.
        assertEquals(2, texts(sheet()).count { it == s(R.string.carlink_transport_wireless) })

        val iphone = SavedPhone("Nizar iPhone", com.shilapi.xcertplay.mirroring.PhoneKind.IPHONE, "AA:BB:CC:DD:EE:01", false)
        val pixel = SavedPhone("Pixel", com.shilapi.xcertplay.mirroring.PhoneKind.ANDROID, "AA:BB:CC:DD:EE:03", false)
        val iphoneKind = com.shilapi.xcertplay.mirroring.PhoneKind.IPHONE
        val androidKind = com.shilapi.xcertplay.mirroring.PhoneKind.ANDROID
        assertEquals(PhoneLinkLine.WIRELESS, PhoneLinkLines.of(iphone, null, null, false, emptySet()))
        assertEquals(PhoneLinkLine.PLUGGED, PhoneLinkLines.of(iphone, null, null, false, setOf(iphoneKind)))
        assertEquals(PhoneLinkLine.WIRELESS, PhoneLinkLines.of(pixel, null, null, false, setOf(iphoneKind)))
        // The connected phone shows its session's way; during a cable session another phone of its kind is not
        // called plugged in, because the cable's phone is the connected one (as modern CarLink decides).
        assertEquals(PhoneLinkLine.CONNECTED_WIRELESS, PhoneLinkLines.of(iphone, iphoneKind, "nizar iphone", false, emptySet()))
        assertEquals(PhoneLinkLine.CONNECTED_CABLE, PhoneLinkLines.of(pixel, androidKind, "Pixel", true, setOf(androidKind)))
        assertEquals(PhoneLinkLine.WIRELESS, PhoneLinkLines.of(iphone, androidKind, "Pixel", false, emptySet()))
        val family = SavedPhone("Family iPhone", iphoneKind, "AA:BB:CC:DD:EE:02", false)
        assertEquals(PhoneLinkLine.WIRELESS, PhoneLinkLines.of(family, iphoneKind, "Nizar iPhone", true, setOf(iphoneKind)))
        assertEquals(PhoneLinkLine.PLUGGED, PhoneLinkLines.of(family, iphoneKind, "Nizar iPhone", false, setOf(iphoneKind)))
        assertEquals(PhoneLinkLine.PLUGGED, PhoneLinkLines.of(pixel, iphoneKind, "Nizar iPhone", true, setOf(androidKind)))
        // With no saved name, only a lone phone of the session's kind counts as the connected one.
        assertEquals(PhoneLinkLine.CONNECTED_WIRELESS, PhoneLinkLines.of(iphone, iphoneKind, null, false, emptySet(), 1))
        assertEquals(PhoneLinkLine.WIRELESS, PhoneLinkLines.of(iphone, iphoneKind, null, false, emptySet(), 2))
    }

    private fun forgetButton(name: String): View =
        all(sheet()).first { it.contentDescription?.toString() == activity.getString(R.string.carlink_home_forget_title, name) }

    @Test fun eachPhoneInThePhoneSheetHasItsOwnForgetButton() {
        com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:01", "Nizar iPhone")
        com.shilapi.xcertplay.DiPlayPreferences.savePhone(app, "AA:BB:CC:DD:EE:02", "Family iPhone")
        LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:03", "Pixel")
        LegacySettingsPrefs.setAndroidPhone(app, "AA:BB:CC:DD:EE:04", "Galaxy")
        open()
        tap(screen(), R.string.carlink_home_chip_phone)
        // Both Android phones are remembered, not only the last one.
        assertTrue(texts(sheet()).toString(), texts(sheet()).containsAll(listOf("Pixel", "Galaxy")))
        assertTrue(forgetButton("Pixel").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertSheet(R.string.carlink_home_forget_action)
        assertTrue(texts(sheet()).contains(activity.getString(R.string.carlink_home_forget_title, "Pixel")))
        tap(sheet(), R.string.carlink_home_forget_action)
        settle()
        assertEquals(listOf("Galaxy"), LegacySettingsPrefs.androidPhones(app).map { it.name })
        assertEquals("Galaxy", LegacySettingsPrefs.androidPhoneName(app))
        assertEquals(2, com.shilapi.xcertplay.DiPlayPreferences.knownPhones(app).size)

        tap(screen(), R.string.carlink_home_chip_phone)
        assertFalse(texts(sheet()).contains("Pixel"))
        assertTrue(forgetButton("Nizar iPhone").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        tap(sheet(), R.string.carlink_home_cancel)
        settle()
        assertEquals(2, com.shilapi.xcertplay.DiPlayPreferences.knownPhones(app).size)
        tap(screen(), R.string.carlink_home_chip_phone)
        assertTrue(forgetButton("Nizar iPhone").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        tap(sheet(), R.string.carlink_home_forget_action)
        settle()
        assertEquals(listOf("Family iPhone"), com.shilapi.xcertplay.DiPlayPreferences.knownPhones(app).map { it.displayName() })
    }

    @Test fun theDialOnlyShowsTheStateAndDoesNotConnect() {
        LegacySettingsPrefs.setSelectedEngine(app, LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
        open()
        val dial = (screen() as CarLinkHomeLayout).dialView
        assertFalse(dial.isClickable)
        dial.performClick()
        settle()
        assertNull(shadowOf(app).nextStartedService)
        assertNoSheet()
    }

    @Test fun mainButtonAsksForMissingPermissionsFirst() {
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        LegacySettingsPrefs.setSelectedEngine(app, LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
        open()
        val home = screen()
        assertTrue(texts(home).toString(), texts(home).contains(s(R.string.carlink_home_permission_title)))
        tap(home, R.string.carlink_home_permission_action)
        val request = shadowOf(activity).lastRequestedPermission
        assertTrue(request != null && request.requestedPermissions.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun mainButtonTurnsBluetoothOnWhenItIsOff() {
        bluetooth(false)
        LegacySettingsPrefs.setSelectedEngine(app, LegacySettingsPrefs.ENGINE_ANDROID_AUTO)
        open()
        val home = screen()
        assertTrue(texts(home).toString(), texts(home).contains(s(R.string.carlink_home_bt_off_title)))
        tap(home, R.string.carlink_home_bt_off_action)
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(activity).nextStartedActivity?.action)
        assertNull(shadowOf(app).nextStartedService)
    }


}

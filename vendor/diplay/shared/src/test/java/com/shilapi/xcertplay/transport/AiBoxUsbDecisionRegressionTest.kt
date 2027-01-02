package com.shilapi.xcertplay.transport

import android.content.Intent
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Parcelable
import com.shilapi.xcertplay.orchestration.WiredConfigurationAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * CarLink 10156: pins the AI Box trial's USB classification so the 10155 matcher change can be judged
 * against 10154. Descriptors are built in memory; nothing here proves how the customer's box behaves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class AiBoxUsbDecisionRegressionTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val apple = IphoneUsbMatcher.APPLE_VENDOR_ID
    private val trialPackage = "com.carlink.app.aiboxtest"

    // --- Classification ---------------------------------------------------------------------------

    @Test fun directIphoneInCarPlayModeIsAnIphoneNotTheAiBox() {
        val iphone = device("/dev/bus/usb/001/002", apple, 0x12a8, carPlayConfiguration())
        assertTrue(IphoneUsbMatcher.appleVendor().matchesDevice(iphone))
        assertTrue(IphoneCarPlayConfiguration.find(iphone)?.let(IphoneCarPlayConfiguration::isCarPlayMode) == true)
        assertFalse(IphoneUsbMatcher.isExperimentalAiBox(iphone))
    }

    @Test fun knownAiBoxIdentityWithTheCarPlaySignatureStaysTheAiBox() {
        val box = device("/dev/bus/usb/001/003", 0x18d1, 0x4ee1, carPlayConfiguration())
        assertTrue(IphoneUsbMatcher.isExperimentalAiBox(box))
        assertTrue(IphoneUsbMatcher.appleVendor().matchesDevice(box))
    }

    // --- CarLink 10158: the driver's AI Box switch --------------------------------------------------

    @Test fun aiBoxSwitchOffRejectsTheBoxButKeepsTheDirectIphone() {
        val off = IphoneUsbMatcher.appleVendor { false }
        val box = device("/dev/bus/usb/001/013", 0x18d1, 0x4ee1, carPlayConfiguration())
        val iphone = device("/dev/bus/usb/001/012", apple, 0x12a8, carPlayConfiguration())
        assertFalse(off.matchesDevice(box))
        assertTrue(off.matchesDevice(iphone))
        assertTrue(IphoneUsbMatcher.appleVendor { true }.matchesDevice(box))
    }

    @Test fun aiBoxAndAutoKitSwitchesAreOffOutsideTheTrialPackage() {
        // Robolectric's package is not the trial package, so both stay off whatever is stored.
        com.shilapi.xcertplay.airplay.AiBoxVideoProfile.setEnabled(context, autoKit = false, enabled = true)
        com.shilapi.xcertplay.airplay.AiBoxVideoProfile.setEnabled(context, autoKit = true, enabled = true)
        assertFalse(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context))
        assertFalse(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.autoKitEnabled(context))
        val box = device("/dev/bus/usb/001/014", 0x18d1, 0x4ee1, mtpConfiguration())
        assertFalse(AiBoxUsbAdbPermission.isInitialCandidate(context, box))
        assertEquals("DISABLED", AiBoxUsbAdbPermission.tryGrant(context, box))
    }

    @Test fun boxSupportAndTheAdbGrantCoverTheOfficialPackage() {
        fun app(name: String) = object : android.content.ContextWrapper(context) { override fun getPackageName() = name }
        assertTrue(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.boxSupport(app("com.carlink.app")))
        assertTrue(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.boxSupport(app("com.carlink.app.hudtest")))
        assertTrue(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.boxSupport(app(trialPackage)))
        assertFalse(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.boxSupport(app("com.example.other")))
        assertFalse(com.shilapi.xcertplay.airplay.AiBoxVideoProfile.privateTrial(app("com.carlink.app")))
        for (pid in listOf(0x4ee1, 0x2d00, 0x2d01)) {
            assertTrue(IphoneUsbAdbGrant.allowedIdentity("com.carlink.app", 0x18d1, pid))
            assertTrue(IphoneUsbAdbGrant.allowedIdentity("com.carlink.app.hudtest", 0x18d1, pid))
            assertFalse(IphoneUsbAdbGrant.allowedIdentity("com.example.other", 0x18d1, pid))
        }
    }

    @Test fun knownAiBoxIdentityWithoutTheSignatureKeepsTheAndroidPath() {
        // 18d1:4ee1 as MTP and 18d1:2d00/2d01 after AOA are not CarPlay devices, before or after 10155.
        for (pid in listOf(0x4ee1, 0x2d00, 0x2d01)) {
            val android = device("/dev/bus/usb/001/0$pid", 0x18d1, pid, mtpConfiguration())
            assertFalse(IphoneUsbMatcher.isExperimentalAiBox(android))
            assertFalse(IphoneUsbMatcher.appleVendor().matchesDevice(android))
        }
    }

    @Test fun anAppleVidBoxWithTheSignatureIsStillDiscoveredButNotTreatedAsAiBox() {
        // Unproven case: a box that presents 05ac. Discovery and permission are unchanged (matches() first);
        // only the AI Box decision and video profile no longer apply to it. Kept visible on purpose.
        val appleLike = device("/dev/bus/usb/001/004", apple, 0x12a8, carPlayConfiguration())
        assertTrue(IphoneUsbMatcher.appleVendor().matchesDevice(appleLike))
        assertFalse(IphoneUsbMatcher.isExperimentalAiBox(appleLike))
    }

    @Test fun autoKitDonglesAreNotCarPlayDevices() {
        for (pid in listOf(0x1520, 0x1521)) {
            val autoKit = device("/dev/bus/usb/001/0$pid", 0x1314, pid, bulkOnlyConfiguration())
            assertFalse(IphoneUsbMatcher.isExperimentalAiBox(autoKit))
            assertFalse(IphoneUsbMatcher.appleVendor().matchesDevice(autoKit))
        }
    }

    @Test fun reenumerationIsClassifiedFromEachEnumerationsOwnDescriptors() {
        // No state is carried across enumerations: the same box seen as MTP, then with the CarPlay signature.
        val beforeSwitch = device("/dev/bus/usb/001/005", 0x18d1, 0x4ee1, mtpConfiguration())
        val afterSwitch = device("/dev/bus/usb/001/006", 0x18d1, 0x4ee1, mtpConfiguration(), carPlayConfiguration())
        assertFalse(IphoneUsbMatcher.isExperimentalAiBox(beforeSwitch))
        assertTrue(IphoneUsbMatcher.isExperimentalAiBox(afterSwitch))
        // A switch that came back under Apple's VID would be an iPhone to this code (see the case above).
        val afterSwitchAsApple = device("/dev/bus/usb/001/007", apple, 0x12a8, carPlayConfiguration())
        assertFalse(IphoneUsbMatcher.isExperimentalAiBox(afterSwitchAsApple))
    }

    @Test fun carPlayBufferAppliesOnlyToSelectedPositivelyIdentifiedWiredBox() {
        val app = object : android.content.ContextWrapper(context) { override fun getPackageName() = "com.carlink.app.hudtest" }
        val delay = com.shilapi.xcertplay.airplay.AiBoxCarPlayMediaDelay
        val video = com.shilapi.xcertplay.airplay.AiBoxVideoProfile
        val box = device("/dev/bus/usb/001/030", 0x18d1, 0x4ee1, carPlayConfiguration())
        val apple = device("/dev/bus/usb/001/031", 0x05ac, 0x12a8, carPlayConfiguration())
        val kit = device("/dev/bus/usb/001/032", 0x1314, 0x1521, bulkOnlyConfiguration())
        val phone = device("/dev/bus/usb/001/033", 0x18d1, 0x4ee1, mtpConfiguration())
        video.setEnabled(app, autoKit = false, enabled = true)
        try {
            assertEquals(delay.INHERIT, delay.read(app))
            assertNull(delay.forSelectedDevice(app, box, wired = true))
            delay.write(app, 500)
            assertEquals(500, delay.read(app))
            assertEquals(500, delay.forSelectedDevice(app, box, wired = true))
            assertNull(delay.forSelectedDevice(app, box, wired = false))
            assertNull(delay.forSelectedDevice(app, apple, wired = true))
            assertNull(delay.forSelectedDevice(app, kit, wired = true))
            assertNull(delay.forSelectedDevice(app, phone, wired = true))
            delay.write(app, 999)
            assertEquals(500, delay.read(app))
            video.setEnabled(app, autoKit = false, enabled = false)
            assertNull(delay.forSelectedDevice(app, box, wired = true))
            video.setEnabled(app, autoKit = false, enabled = true)
            delay.write(app, delay.INHERIT)
            assertNull(delay.forSelectedDevice(app, box, wired = true))
        } finally {
            delay.write(app, delay.INHERIT)
            video.setEnabled(app, autoKit = false, enabled = true)
        }
    }

    @Test fun carPlaySettingsAreScopedToSelectedConfirmedWiredBox() {
        val app = object : android.content.ContextWrapper(context) { override fun getPackageName() = "com.carlink.app.hudtest" }
        val levels = com.shilapi.xcertplay.airplay.AiBoxSettings
        val video = com.shilapi.xcertplay.airplay.AiBoxVideoProfile
        val box = device("/dev/bus/usb/001/040", 0x18d1, 0x4ee1, carPlayConfiguration())
        val apple = device("/dev/bus/usb/001/041", 0x05ac, 0x12a8, carPlayConfiguration())
        val kit = device("/dev/bus/usb/001/042", 0x1314, 0x1521, bulkOnlyConfiguration())
        val phone = device("/dev/bus/usb/001/043", 0x18d1, 0x4ee1, mtpConfiguration())
        video.setEnabled(app, autoKit = false, enabled = true)
        try {
            levels.setCallLevelDb(app, null)
            levels.setMicGainDb(app, null)
            levels.setNightModeKey(app, null)
            val inherited = levels.forSelectedDevice(app, box, wired = true)!!
            assertNull(inherited.callDb)
            assertNull(inherited.micDb)
            assertNull(levels.nightModeKey(app))
            levels.setCallLevelDb(app, 0)
            levels.setMicGainDb(app, 6)
            levels.setNightModeKey(app, "night")
            val selected = levels.forSelectedDevice(app, box, wired = true)!!
            assertEquals(0, selected.callDb)
            assertEquals(6, selected.micDb)
            assertEquals("night", levels.nightModeKey(app))
            val direct = com.shilapi.xcertplay.airplay.AirPlayConfig(
                "car", "id", "bt", "version",
                com.shilapi.xcertplay.airplay.AirPlayDisplayConfig(1920, 720, 240, 90, 24),
                hevc = true, microphone = true,
            )
            val scoped = selected.applyTo(direct)
            assertEquals(0, scoped.aiBoxCallLevelDb)
            assertEquals(6, scoped.aiBoxMicGainDb)
            assertEquals(direct, scoped.copy(aiBoxCallLevelDb = null, aiBoxMicGainDb = null))
            assertNull(levels.forSelectedDevice(app, box, wired = false))
            assertNull(levels.forSelectedDevice(app, apple, wired = true))
            assertNull(levels.forSelectedDevice(app, kit, wired = true))
            assertNull(levels.forSelectedDevice(app, phone, wired = true))
            video.setEnabled(app, autoKit = false, enabled = false)
            assertNull(levels.forSelectedDevice(app, box, wired = true))
            levels.setCallLevelDb(app, 99)
            levels.setMicGainDb(app, 99)
            levels.setNightModeKey(app, "invalid")
            assertEquals(0, levels.callLevelDb(app))
            assertEquals(6, levels.micGainDb(app))
            assertEquals("night", levels.nightModeKey(app))
        } finally {
            levels.setCallLevelDb(app, null)
            levels.setMicGainDb(app, null)
            levels.setNightModeKey(app, null)
            video.setEnabled(app, autoKit = false, enabled = true)
        }
    }

    // --- Host behaviour with several devices, detach and denied permission -----------------------

    @Test fun discoveryWithSeveralDevicesFindsOnlyTheIphoneAndTheBox() {
        val usb = context.getSystemService(UsbManager::class.java)
        val iphone = device("/dev/bus/usb/001/010", apple, 0x12a8, carPlayConfiguration())
        val box = device("/dev/bus/usb/001/011", 0x18d1, 0x4ee1, carPlayConfiguration())
        val androidPhone = device("/dev/bus/usb/001/012", 0x18d1, 0x4ee7, mtpConfiguration())
        val autoKit = device("/dev/bus/usb/001/013", 0x1314, 0x1520, bulkOnlyConfiguration())
        listOf(iphone, box, androidPhone, autoKit).forEach { shadowOf(usb).addOrUpdateUsbDevice(it, false) }

        val host = IphoneUsbHost(context, usb, IphoneUsbMatcher.appleVendor())
        assertEquals(setOf(iphone.deviceName, box.deviceName), host.discover().map { it.deviceName }.toSet())
    }

    @Test fun detachOfTheBoxIsSeenAndAnAutoKitDetachIsNot() {
        val usb = context.getSystemService(UsbManager::class.java)
        val host = IphoneUsbHost(context, usb, IphoneUsbMatcher.appleVendor())
        val box = device("/dev/bus/usb/001/020", 0x18d1, 0x4ee1, carPlayConfiguration())
        val autoKit = device("/dev/bus/usb/001/021", 0x1314, 0x1521, bulkOnlyConfiguration())
        assertEquals(box.deviceName, host.parseDetachedDevice(usbIntent(UsbManager.ACTION_USB_DEVICE_DETACHED, box))?.deviceName)
        assertNull(host.parseDetachedDevice(usbIntent(UsbManager.ACTION_USB_DEVICE_DETACHED, autoKit)))
        // Plugged back in: the new enumeration is matched again.
        val back = device("/dev/bus/usb/001/022", 0x18d1, 0x4ee1, carPlayConfiguration())
        assertEquals(back.deviceName, host.parseAttachedDevice(usbIntent(UsbManager.ACTION_USB_DEVICE_ATTACHED, back))?.deviceName)
    }

    @Test fun deniedPermissionIsReportedAsDeniedForBoxAndIphone() {
        val usb = context.getSystemService(UsbManager::class.java)
        val host = IphoneUsbHost(context, usb, IphoneUsbMatcher.appleVendor())
        val action = "${context.packageName}.IPHONE_USB_PERMISSION"
        for (device in listOf(
            device("/dev/bus/usb/001/030", 0x18d1, 0x4ee1, carPlayConfiguration()),
            device("/dev/bus/usb/001/031", apple, 0x12a8, carPlayConfiguration()),
        )) {
            val denied = usbIntent(action, device).putExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            assertTrue(host.parsePermissionResult(denied) is IphoneUsbHost.PermissionResult.Denied)
        }
        val autoKit = device("/dev/bus/usb/001/032", 0x1314, 0x1520, bulkOnlyConfiguration())
        assertNull(host.parsePermissionResult(usbIntent(action, autoKit).putExtra(UsbManager.EXTRA_PERMISSION_GRANTED, true)))
    }

    // --- ADB grant scope (unchanged by 10155) ------------------------------------------------------

    @Test fun adbGrantScopeIsTheBoxIdentityOnly() {
        for (pid in listOf(0x4ee1, 0x2d00, 0x2d01)) {
            assertTrue(IphoneUsbAdbGrant.allowedIdentity(trialPackage, 0x18d1, pid))
            assertFalse(IphoneUsbAdbGrant.allowedIdentity("com.example.other", 0x18d1, pid))
        }
        assertTrue(IphoneUsbAdbGrant.allowedIdentity("com.carlink.app", apple, 0x12a8))
        assertFalse(IphoneUsbAdbGrant.allowedIdentity(trialPackage, 0x18d1, 0x4ee7))
        assertFalse(IphoneUsbAdbGrant.allowedIdentity(trialPackage, 0x1314, 0x1520))
    }

    // --- Configuration decision for a device that is not the AI Box -------------------------------

    @Test fun firstAttachInCarPlayModeUsesTheOfferedConfiguration() {
        assertEquals(WiredConfigurationAction.USE, choose(sessionAlreadyStarted = false, transitionsTried = 0))
    }

    @Test fun sameEnumerationAfterASessionAsksOnceThenFallsBack() {
        // #335 for a real iPhone; an Apple-VID box would get the same single request.
        assertEquals(WiredConfigurationAction.REQUEST_TRANSITION, choose(sessionAlreadyStarted = true, transitionsTried = 0))
        // Rejected request: the controller opens the configuration already offered.
        assertTrue(WiredConfigurationAction.fallbackAfterRejection(found = true, carPlayMode = true, sessionAlreadyStarted = true))
    }

    @Test fun acceptedRequestWithoutReturnUsesTheOfferedConfigurationOnTheNextLook() {
        // Still listed under its name after the wait: looked at again with one transition tried.
        assertEquals(WiredConfigurationAction.USE, choose(sessionAlreadyStarted = true, transitionsTried = 1))
    }

    @Test fun rememberedReuseSkipsTheRequest() {
        assertEquals(WiredConfigurationAction.USE, choose(sessionAlreadyStarted = true, transitionsTried = 0, reuseRemembered = true))
    }

    private fun choose(sessionAlreadyStarted: Boolean, transitionsTried: Int, reuseRemembered: Boolean = false) =
        WiredConfigurationAction.choose(
            found = true, carPlayMode = true, transitionsTried = transitionsTried, maximumTransitions = 2,
            sessionAlreadyStarted = sessionAlreadyStarted, reuseRemembered = reuseRemembered,
        )

    // --- Descriptor builders -----------------------------------------------------------------------

    private fun usbIntent(action: String, device: UsbDevice) = Intent(action).putExtra(UsbManager.EXTRA_DEVICE, device)

    private fun device(name: String, vendorId: Int, productId: Int, vararg configurations: UsbConfiguration): UsbDevice =
        ReflectionHelpers.newInstance(UsbDevice::class.java).apply {
            ReflectionHelpers.setField(this, "mName", name)
            ReflectionHelpers.setField(this, "mVendorId", vendorId)
            ReflectionHelpers.setField(this, "mProductId", productId)
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setConfigurations",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*configurations)))
        }

    private fun configuration(id: Int, vararg interfaces: UsbInterface): UsbConfiguration =
        ReflectionHelpers.callConstructor(UsbConfiguration::class.java,
            ClassParameter.from(Int::class.javaPrimitiveType, id),
            ClassParameter.from(String::class.java, null),
            ClassParameter.from(Int::class.javaPrimitiveType, 0),
            ClassParameter.from(Int::class.javaPrimitiveType, 250),
        ).apply {
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setInterfaces",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*interfaces)))
        }

    private fun usbInterface(id: Int, cls: Int, subclass: Int, protocol: Int, vararg endpoints: UsbEndpoint): UsbInterface =
        ReflectionHelpers.callConstructor(UsbInterface::class.java,
            ClassParameter.from(Int::class.javaPrimitiveType, id),
            ClassParameter.from(Int::class.javaPrimitiveType, 0),
            ClassParameter.from(String::class.java, null),
            ClassParameter.from(Int::class.javaPrimitiveType, cls),
            ClassParameter.from(Int::class.javaPrimitiveType, subclass),
            ClassParameter.from(Int::class.javaPrimitiveType, protocol),
        ).apply {
            ReflectionHelpers.callInstanceMethod<Any?>(this, "setEndpoints",
                ClassParameter.from(Array<Parcelable>::class.java, arrayOf<Parcelable>(*endpoints)))
        }

    private fun bulk(address: Int): UsbEndpoint =
        ReflectionHelpers.callConstructor(UsbEndpoint::class.java,
            ClassParameter.from(Int::class.javaPrimitiveType, address),
            ClassParameter.from(Int::class.javaPrimitiveType, 2), // bulk
            ClassParameter.from(Int::class.javaPrimitiveType, 512),
            ClassParameter.from(Int::class.javaPrimitiveType, 0),
        )

    /** USBMUX (bulk 0x04/0x85) + CDC NCM + Apple Ethernet: the iPhone's CarPlay-mode signature. */
    private fun carPlayConfiguration() = configuration(5,
        usbInterface(1, 0xff, 0xfe, 0x02, bulk(0x04), bulk(0x85)),
        usbInterface(2, 0x02, 0x0d, 0x00),
        usbInterface(3, 0xff, 0xfd, 0x01),
    )

    private fun mtpConfiguration() = configuration(1, usbInterface(0, 0x06, 0x01, 0x01, bulk(0x01), bulk(0x81)))

    private fun bulkOnlyConfiguration() = configuration(1, usbInterface(0, 0xff, 0x00, 0x00, bulk(0x01), bulk(0x81)))
}

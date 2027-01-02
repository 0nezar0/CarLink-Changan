package com.carlink.core.entry

import android.app.Application
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AiBoxIdentityConfirmationTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val identity = AiBoxIdentityConfirmation
    private fun hash(serial: String) = identity.fingerprint(serial, "maker", "product")!!
    private fun key(serial: String, attachment: String = "usb1") =
        AiBoxIdentityConfirmation.DeviceKey(hash(serial), attachment)

    @Before fun clear() {
        identity.forgetRemembered(app)
        identity.refreshPromptFor(app, null)
    }

    @After fun done() { clear() }

    @Test fun answersPersistAndNoPhoneIsEverConfirmed() {
        val first = key("box")
        identity.refreshPromptFor(app, first)
        val prompt = identity.pendingPrompt.value!!
        assertTrue(identity.answerPromptFor(app, prompt, first, true))
        assertEquals(1, identity.rememberedCount(app))
        identity.refreshPromptFor(app, first)
        assertNull(identity.pendingPrompt.value)

        val phone = key("phone", "usb2")
        identity.refreshPromptFor(app, phone)
        assertTrue(identity.answerPromptFor(app, identity.pendingPrompt.value!!, phone, false))
        assertEquals(2, identity.rememberedCount(app))
        val fresh = IdentityChoiceStore(File(app.filesDir, "aibox_identity_choices")) { error("must not migrate") }
        assertTrue(fresh.read().confirmed(first.descriptor))
        assertFalse(fresh.read().confirmed(phone.descriptor))
        identity.refreshPromptFor(app, phone)
        assertNull(identity.pendingPrompt.value)
    }

    @Test fun stalePromptCannotLabelAReplacementDevice() {
        val old = key("box", "usb1")
        val replacement = key("phone", "usb2")
        identity.refreshPromptFor(app, old)
        val prompt = identity.pendingPrompt.value!!
        assertFalse(identity.answerPromptFor(app, prompt, replacement, true))
        assertEquals(0, identity.rememberedCount(app))
        identity.refreshPromptFor(app, replacement)
        val current = identity.pendingPrompt.value!!
        assertFalse(identity.answerPromptFor(app, prompt, replacement, true))
        assertSame(current, identity.pendingPrompt.value)
    }

    @Test fun dismissalDoesNotLabelTheDeviceAndDetachingOffersAgain() {
        val box = key("box")
        identity.refreshPromptFor(app, box)
        identity.dismissPrompt(identity.pendingPrompt.value!!)
        identity.refreshPromptFor(app, box)
        assertNull(identity.pendingPrompt.value)
        assertEquals(0, identity.rememberedCount(app))
        identity.refreshPromptFor(app, null)
        identity.refreshPromptFor(app, box)
        assertNotNull(identity.pendingPrompt.value)
    }

    @Test fun legacyHashMigrationIsReadOnceAndForgetDoesNotResurrectIt() {
        val path = File(app.filesDir, "test_identity_migration")
        val oldBox = hash("box")
        val oldPhone = hash("phone")
        val legacy = { IdentityChoices(setOf(oldBox), setOf(oldPhone)) }
        val first = IdentityChoiceStore(path, legacy)
        assertTrue(first.read().confirmed(oldBox))
        assertFalse(first.read().confirmed(oldPhone))
        first.remember(oldBox, false)
        val second = IdentityChoiceStore(path, legacy)
        assertFalse(second.read().confirmed(oldBox))
        second.forget()
        assertEquals(0, IdentityChoiceStore(path, legacy).read().count)
    }

    @Test fun vidPidNeverConfirmsDeviceAndNullSerialCannotBeRemembered() {
        assertTrue(identity.candidate(0x18d1, 0x4ee1))
        assertTrue(identity.candidate(0x18d1, 0x2d00))
        assertFalse(identity.candidate(0x05ac, 0x12a8))
        assertFalse(identity.candidate(0x1314, 0x1521))
        assertNull(identity.fingerprint(null, "m", "p"))
        assertFalse(IdentityChoices().confirmed(hash("anything")))
    }
}

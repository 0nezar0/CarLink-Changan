package com.carlink.core.detect

import org.junit.Assert.assertEquals
import org.junit.Test

/** The pure decision table of [BluetoothProfileSupport.decide]. */
class BluetoothProfileSupportDecideTest {
    private fun decide(sdk: Int, control: Int, services: Int) =
        BluetoothProfileSupport.decide(sdk, control, services)

    private fun assertVerdict(support: ProfileSupport, reason: String, actual: ProfileVerdict) =
        assertEquals(ProfileVerdict(support, reason), actual)

    @Test fun lastPrecheckApiIs33() {
        assertEquals(33, BluetoothProfileSupport.LAST_PRECHECK_SDK)
    }

    @Test fun noServiceIsUnsupportedUpToApi33() {
        for (sdk in listOf(25, 28, 29, 30, 32, 33)) {
            assertVerdict(ProfileSupport.UNSUPPORTED, "no-service", decide(sdk, control = 1, services = 0))
        }
    }

    @Test fun oneSystemServiceIsSupported() {
        for (sdk in listOf(25, 28, 33)) {
            assertVerdict(ProfileSupport.SUPPORTED, "service-found", decide(sdk, control = 1, services = 1))
        }
    }

    @Test fun twoServicesAreUnknown() {
        assertVerdict(ProfileSupport.UNKNOWN, "multiple-services", decide(28, control = 1, services = 2))
    }

    @Test fun blindQueryIsUnknown() {
        assertVerdict(ProfileSupport.UNKNOWN, "precheck-blind", decide(28, control = 0, services = 0))
        assertVerdict(ProfileSupport.UNKNOWN, "precheck-blind", decide(28, control = 0, services = 1))
    }

    @Test fun failedQueryIsUnknown() {
        assertVerdict(ProfileSupport.UNKNOWN, "precheck-failed", decide(28, control = -1, services = 0))
        assertVerdict(ProfileSupport.UNKNOWN, "precheck-failed", decide(28, control = 1, services = -1))
    }

    /** API 34 binds in system_server and API 35+ has no profile service: never a verdict. */
    @Test fun api34AndAboveAreUnknownWhateverTheCounts() {
        for (sdk in listOf(34, 35, 36, 37)) {
            val expected = ProfileVerdict(ProfileSupport.UNKNOWN, "api$sdk-no-precheck")
            assertEquals(expected, decide(sdk, control = 1, services = 0))
            assertEquals(expected, decide(sdk, control = 1, services = 1))
            assertEquals(expected, decide(sdk, control = 0, services = 0))
            assertEquals(expected, decide(sdk, control = -1, services = -1))
        }
    }
}

package com.andrerinas.openheadunit.utils

import org.junit.Assert.*
import org.junit.Test

class DiagnosticReportRedactorTest {
    @Test fun removesCredentialsAndRetainsUsefulFailureDetails() {
        assertNull(DiagnosticReportRedactor.redact("SSID=car, password=secret", "car", "secret"))
        assertNull(DiagnosticReportRedactor.redact("payload=010203", "", ""))
        assertEquals("NativeAA: No usable BSSID; join failure status=-3", DiagnosticReportRedactor.redact(
            "NativeAA: No usable BSSID; join failure status=-3", "", ""))
        assertEquals("Network [saved value] at [address] [ip]", DiagnosticReportRedactor.redact(
            "Network My Car at 4e:b1:c7:94:48:3f 192.168.46.1", "My Car", "secret"))
    }

    // CarLink: the decoder stop reason after a disconnect stays readable in the diagnostic log.
    @Test fun keepsTheDisconnectReasonReadable() {
        assertEquals("Decoder stopped: AapService.onDisconnect", DiagnosticReportRedactor.redact(
            "Decoder stopped: AapService.onDisconnect", "", ""))
        // The old "::" form looked like an IPv6 address ("ce::") and was masked.
        assertEquals("Decoder stopped: AapServi[ip]onDisconnect", DiagnosticReportRedactor.redact(
            "Decoder stopped: AapService::onDisconnect", "", ""))
    }
}

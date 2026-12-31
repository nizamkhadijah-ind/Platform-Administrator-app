package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross-repository contract test: consumes the exact request fixture exported by POS
 * production CreateQrLicenseRequestUseCase + QrPayloadSerializer.
 */
class PosProductionRequestFixtureTest {
    @Test
    fun posProductionGoldenVector_isAcceptedByAdminProductionParser() {
        val wire = requireNotNull(javaClass.classLoader?.getResourceAsStream(
            "qr_interop/pos_qr_v2_request_golden_vector.txt"
        )).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }

        // Fixed test clock is after issuance and before expiry in the POS fixture.
        val outcome = PosV2QrParser(QrClock { 1_767_052_800_001L }).parse(wire)

        assertTrue("Admin production parser rejected POS production fixture: $outcome", outcome is QrParseOutcome.Valid)
        val request = (outcome as QrParseOutcome.Valid).request
        assertEquals("11111111-2222-4333-8444-555555555555", request.requestId)
        assertEquals("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee", request.tenantId)
        assertEquals(PlatformProductIds.POS_PARFUM, request.canonicalProductId)
        assertEquals("pos-parfum-refill", request.wireProductId)
        assertEquals("dev-interop-synthetic-0001", request.deviceId)
        assertEquals("58409925", request.pairingCode)
        assertEquals("2026.12.30-synthetic.1", request.catalogVersion)
    }
}

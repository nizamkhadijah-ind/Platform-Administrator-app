package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class PosQrResponseCodecUnitTest {

    private val responseId = "22222222-3333-4444-8555-666666666666"
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val tenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val licenseId = "33333333-4444-4555-8666-777777777777"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 7).toByte() })

    private fun samplePayload(
        entitlements: List<String> = listOf(" pos.sales ", "", "analytics.basic", "inventory.sync"),
        catalogVersion: String? = null,
        catalogAssetSha256: String? = null,
        catalogKeyB64: String? = null,
    ): PosQrResponsePayload = PosQrResponsePayload(
        responseId = responseId,
        requestId = requestId,
        challengeId = challengeB64,
        wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
        tenantId = tenantId,
        deviceId = "pos-dev-01",
        licenseId = licenseId,
        planCode = "PRO_ANNUAL",
        subscriptionStatus = "ACTIVE",
        entitlements = entitlements,
        issuedAtEpochMs = 1_735_000_100_000L,
        validFromEpochMs = 1_735_000_000_000L,
        validUntilEpochMs = 1_766_536_000_000L,
        sequenceNumber = 4L,
        keyId = "adm-pos-key-01",
        catalogVersion = catalogVersion,
        catalogAssetSha256 = catalogAssetSha256,
        catalogKeyB64 = catalogKeyB64,
    )

    private fun signWithFreshP256(canonicalBytes: ByteArray): ByteArray {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(kp.private)
        sig.update(canonicalBytes)
        return sig.sign()
    }

    @Test
    fun canonicalPayload_matchesExactPosLengthPrefixedUtf8Order_andNormalizesEntitlements() {
        val payload = samplePayload()
        val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
        val canonicalText = String(canonicalBytes, StandardCharsets.UTF_8)

        val expectedText =
            "14:schema_version=2:v1\n" +
                "11:response_id=${responseId.toByteArray().size}:$responseId\n" +
                "10:request_id=${requestId.toByteArray().size}:$requestId\n" +
                "12:challenge_id=${challengeB64.toByteArray().size}:$challengeB64\n" +
                "10:product_id=17:pos-parfum-refill\n" +
                "9:tenant_id=${tenantId.toByteArray().size}:$tenantId\n" +
                "9:device_id=10:pos-dev-01\n" +
                "10:license_id=${licenseId.toByteArray().size}:$licenseId\n" +
                "9:plan_code=10:PRO_ANNUAL\n" +
                "19:subscription_status=6:ACTIVE\n" +
                "12:entitlements=40:analytics.basic,inventory.sync,pos.sales\n" +
                "9:issued_at=13:1735000100000\n" +
                "10:valid_from=13:1735000000000\n" +
                "11:valid_until=13:1766536000000\n" +
                "15:sequence_number=1:4\n" +
                "6:key_id=14:adm-pos-key-01\n"

        assertEquals(expectedText, canonicalText)
        assertFalse(canonicalText.trimStart().startsWith("{"))
    }

    @Test
    fun canonicalPayload_usesUtf8ByteLength_forMultibyteValues_andOptionalCatalogFields() {
        val payload = samplePayload(
            entitlements = listOf("parfüm.ü", "a"),
            catalogVersion = "2026.01",
            catalogAssetSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            catalogKeyB64 = "AAECAwQFBgcICQoLDA0ODw",
        )
        val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
        val sigBytes = signWithFreshP256(canonicalBytes)
        val wire = PosQrResponseCodec.encodeWire(canonicalBytes, sigBytes)

        assertTrue(wire.startsWith("POSQR-RES|v1|"))
        assertFalse(wire.contains("="))

        val decoded = PosQrResponseCodec.decodeWire(wire)
        assertTrue(decoded is PosQrResponseDecodeOutcome.Valid)
        val valid = (decoded as PosQrResponseDecodeOutcome.Valid).decoded
        assertArrayEquals(canonicalBytes, valid.canonicalPayloadBytes)
        assertArrayEquals(sigBytes, valid.signatureDerBytes)
        assertEquals(listOf("a", "parfüm.ü"), valid.payload.entitlements)
        assertEquals("2026.01", valid.payload.catalogVersion)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", valid.payload.catalogAssetSha256)
        assertEquals("AAECAwQFBgcICQoLDA0ODw", valid.payload.catalogKeyB64)
    }

    @Test
    fun canonicalPayload_omitsEmptyOptionalCatalogFields() {
        val payload = samplePayload(
            catalogVersion = "  ",
            catalogAssetSha256 = "",
            catalogKeyB64 = null,
        )
        val fields = PosQrResponseCodec.buildOrderedFields(payload)
        assertEquals(16, fields.size)
        assertNull(fields.firstOrNull { it.first == PosQrResponseCodec.FIELD_CATALOG_VERSION })
    }

    @Test
    fun decodeWire_rejectsLaundryPrefix_wrongSegments_paddedBase64Url_duplicates_missing_andWrongOrder() {
        val payload = samplePayload()
        val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
        val sigBytes = signWithFreshP256(canonicalBytes)
        val validWire = PosQrResponseCodec.encodeWire(canonicalBytes, sigBytes)
        val sigB64 = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(sigBytes)

        // 1. Laundry prefix ditolak
        val laundryWire = validWire.replaceFirst("POSQR-RES|", "SBQR-RES|")
        assertTrue(PosQrResponseCodec.decodeWire(laundryWire) is PosQrResponseDecodeOutcome.Invalid)

        // 2. Base64URL dengan padding '=' ditolak
        val paddedWire = "$validWire="
        assertTrue(PosQrResponseCodec.decodeWire(paddedWire) is PosQrResponseDecodeOutcome.Invalid)

        // 3. Separator berlebih ditolak
        assertTrue(PosQrResponseCodec.decodeWire("$validWire|extra") is PosQrResponseDecodeOutcome.Invalid)

        // 4. Duplikat field ditolak
        val baseFields = PosQrResponseCodec.buildOrderedFields(payload)
        val dupWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields + ("key_id" to "adm-2")),
            ) + "|$sigB64"
        assertTrue(PosQrResponseCodec.decodeWire(dupWire) is PosQrResponseDecodeOutcome.Invalid)

        // 5. Urutan field tertukar ditolak
        val swapped = baseFields.toMutableList().apply {
            val f1 = this[1]
            this[1] = this[2]
            this[2] = f1
        }
        val swappedWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(swapped),
            ) + "|$sigB64"
        assertTrue(PosQrResponseCodec.decodeWire(swappedWire) is PosQrResponseDecodeOutcome.Invalid)

        // 6. Field wajib hilang ditolak
        val missingWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields.dropLast(1)),
            ) + "|$sigB64"
        assertTrue(PosQrResponseCodec.decodeWire(missingWire) is PosQrResponseDecodeOutcome.Invalid)

        // 7. Unknown trailing field ditolak
        val unknownWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields + ("unknown_field" to "x")),
            ) + "|$sigB64"
        assertTrue(PosQrResponseCodec.decodeWire(unknownWire) is PosQrResponseDecodeOutcome.Invalid)

        // 8. product_id selain pos-parfum-refill ditolak (mis. LAUNDRY_MANAGEMENT)
        val wrongProduct = baseFields.map {
            if (it.first == PosQrResponseCodec.FIELD_PRODUCT_ID) it.first to PlatformProductIds.LAUNDRY_MANAGEMENT else it
        }
        val wrongProductWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(wrongProduct),
            ) + "|$sigB64"
        val wrongProductOutcome = PosQrResponseCodec.decodeWire(wrongProductWire)
        assertTrue(wrongProductOutcome is PosQrResponseDecodeOutcome.Invalid)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, (wrongProductOutcome as PosQrResponseDecodeOutcome.Invalid).errorCode)

        // 9. Entitlement tidak terurut ditolak pada validasi ketat
        val unsortedEntitlements = baseFields.map {
            if (it.first == PosQrResponseCodec.FIELD_ENTITLEMENTS) it.first to "zeta,alpha" else it
        }
        val unsortedWire = "POSQR-RES|v1|" +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                LengthPrefixedUtf8Codec.encodeOrderedFields(unsortedEntitlements),
            ) + "|$sigB64"
        assertTrue(PosQrResponseCodec.decodeWire(unsortedWire) is PosQrResponseDecodeOutcome.Invalid)
    }
}

package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.usecase.product.ProductRegistryPolicy
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class MultiProductQrParserUnitTest {

    private val fixedNowMs = 1_735_000_100_000L
    private val validIssuedAtMs = 1_735_000_000_000L
    private val validExpiresAtMs = 1_735_000_600_000L // +10 menit tepat
    private val validRequestId = "11111111-2222-4333-8444-555555555555"
    private val validTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val validFingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val validDeviceId = "dev-0123456789abcdef"
    private val validChallengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { idx -> (idx + 1).toByte() })

    private fun createParser(nowMs: Long = fixedNowMs): MultiProductQrParser {
        val clock = QrClock { nowMs }
        return MultiProductQrParser(
            laundryParser = LaundryQrParser(clock),
            posLegacyParser = PosLegacyQrParser(clock),
        )
    }

    private fun validLaundryFields(): List<Pair<String, String>> = listOf(
        LaundryQrParser.FIELD_SCHEMA_VERSION to "v1",
        LaundryQrParser.FIELD_REQUEST_ID to validRequestId,
        LaundryQrParser.FIELD_CHALLENGE_ID to validChallengeB64,
        LaundryQrParser.FIELD_ISSUED_AT to validIssuedAtMs.toString(),
        LaundryQrParser.FIELD_EXPIRES_AT to validExpiresAtMs.toString(),
        LaundryQrParser.FIELD_PRODUCT_ID to PlatformProductIds.LAUNDRY_MANAGEMENT,
        LaundryQrParser.FIELD_TENANT_ID to validTenantId,
        LaundryQrParser.FIELD_DEVICE_ID to validDeviceId,
        LaundryQrParser.FIELD_DEVICE_FINGERPRINT to validFingerprint,
        LaundryQrParser.FIELD_REQUEST_TYPE to LaundryQrParser.EXPECTED_REQUEST_TYPE,
        LaundryQrParser.FIELD_CURRENT_SEQUENCE to "0",
    )

    // 1. Golden byte vector Laundry
    @Test
    fun scenario01_goldenByteVectorLaundry_parsesExactCanonicalFieldsAndRedactsSecretsInToString() {
        val canonicalBody = buildString {
            append("14:schema_version=2:v1\n")
            append("10:request_id=36:11111111-2222-4333-8444-555555555555\n")
            append("12:challenge_id=43:$validChallengeB64\n")
            append("9:issued_at=13:1735000000000\n")
            append("10:expires_at=13:1735000600000\n")
            append("10:product_id=18:LAUNDRY_MANAGEMENT\n")
            append("9:tenant_id=36:aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee\n")
            append("9:device_id=20:dev-0123456789abcdef\n")
            append("18:device_fingerprint=64:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\n")
            append("12:request_type=15:REGISTER_TENANT\n")
            append("16:current_sequence=1:0\n")
        }
        val goldenWire = "SBQR-REQ|v1|" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(canonicalBody.toByteArray(StandardCharsets.UTF_8))

        val outcome = createParser().parse(goldenWire)
        assertTrue(outcome is QrParseOutcome.Valid)
        val parsed = (outcome as QrParseOutcome.Valid).request
        assertEquals(QrProtocol.LAUNDRY_V1, parsed.protocol)
        assertEquals("v1", parsed.schemaVersion)
        assertEquals(validRequestId, parsed.requestId)
        assertEquals(validChallengeB64, parsed.challengeId)
        assertEquals(validIssuedAtMs, parsed.issuedAtEpochMs)
        assertEquals(validExpiresAtMs, parsed.expiresAtEpochMs)
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, parsed.canonicalProductId)
        assertEquals(validTenantId, parsed.tenantId)
        assertEquals(validDeviceId, parsed.deviceId)
        assertEquals(validFingerprint, parsed.deviceFingerprint)
        assertEquals("REGISTER_TENANT", parsed.requestType)
        assertEquals(0L, parsed.currentSequence)

        val logSafe = parsed.toString()
        assertFalse(logSafe.contains(validChallengeB64))
        assertFalse(logSafe.contains(validFingerprint))
        assertTrue(logSafe.contains("[REDACTED]"))
    }

    // 2. Round-trip encode/decode
    @Test
    fun scenario02_roundTripEncodeDecode_preservesAllFieldsLosslessly() {
        val wire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )

        val outcome = createParser().parse(wire)
        assertTrue(outcome is QrParseOutcome.Valid)
        val req = (outcome as QrParseOutcome.Valid).request

        val reencoded = LaundryQrParser.encodeToWire(
            schemaVersion = req.schemaVersion,
            requestId = req.requestId,
            challengeId = req.challengeId,
            issuedAtEpochMs = req.issuedAtEpochMs.toString(),
            expiresAtEpochMs = req.expiresAtEpochMs.toString(),
            productId = req.wireProductId,
            tenantId = req.tenantId,
            deviceId = req.deviceId,
            deviceFingerprint = req.deviceFingerprint,
            requestType = req.requestType,
            currentSequence = req.currentSequence.toString(),
        )
        assertEquals(wire, reencoded)
    }

    // 3. Multibyte UTF-8 byte length
    @Test
    fun scenario03_multibyteUtf8_usesByteLengthNotCharLength() {
        val key = "kunci_ü" // 7 chars, 8 UTF-8 bytes
        val value = "Toko Café ✨ — 日本語" // 17 chars, 27 UTF-8 bytes
        assertTrue(value.toByteArray(StandardCharsets.UTF_8).size > value.length)

        val encodedBytes = LengthPrefixedUtf8Codec.encodeOrderedFields(listOf(key to value))
        val decoded = LengthPrefixedUtf8Codec.decodeOrderedFields(encodedBytes)
        assertTrue(decoded is LengthPrefixedUtf8Codec.CodecResult.Success)
        val fields = (decoded as LengthPrefixedUtf8Codec.CodecResult.Success).value
        assertEquals(1, fields.size)
        assertEquals(key, fields[0].key)
        assertEquals(value, fields[0].value)

        // Jika encoder salah memakai panjang karakter (char.length), parser wajib menolak.
        val brokenPayload = "${key.length}:$key=${value.length}:$value\n"
            .toByteArray(StandardCharsets.UTF_8)
        val brokenDecoded = LengthPrefixedUtf8Codec.decodeOrderedFields(brokenPayload)
        assertTrue(brokenDecoded is LengthPrefixedUtf8Codec.CodecResult.Failure)

        // Verifikasi juga pada wire POS legacy dengan device_id multibyte UTF-8.
        val multibyteDeviceId = "kasir-cabang-ü-01"
        val posWire = PosLegacyQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = multibyteDeviceId,
            deviceFingerprint = "fp-toko-café-01",
            requestType = "RENEW_LICENSE",
            currentSequence = "2",
        )
        val posOutcome = createParser().parse(posWire)
        assertTrue(posOutcome is QrParseOutcome.Valid)
        assertEquals(multibyteDeviceId, (posOutcome as QrParseOutcome.Valid).request.deviceId)
    }

    // 4. Missing & duplicate fields
    @Test
    fun scenario04_missingDuplicateAndExtraFields_areRejected() {
        val missingSequence = validLaundryFields().dropLast(1)
        val missingOutcome = createParser().parse(
            LengthPrefixedUtf8Codec.encodeWire(QrProtocol.LAUNDRY_V1.wirePrefix, missingSequence),
        )
        assertInvalidStatus(missingOutcome, QrValidationStatus.INVALID_REQUEST, DomainErrorCode.VALIDATION_ERROR)

        val duplicateTenant = validLaundryFields().dropLast(1) +
            (LaundryQrParser.FIELD_TENANT_ID to validTenantId)
        val duplicateOutcome = createParser().parse(
            LengthPrefixedUtf8Codec.encodeWire(QrProtocol.LAUNDRY_V1.wirePrefix, duplicateTenant),
        )
        assertInvalidStatus(duplicateOutcome, QrValidationStatus.INVALID_REQUEST, DomainErrorCode.VALIDATION_ERROR)

        val extraField = validLaundryFields() + ("unexpected_field" to "1")
        val extraOutcome = createParser().parse(
            LengthPrefixedUtf8Codec.encodeWire(QrProtocol.LAUNDRY_V1.wirePrefix, extraField),
        )
        assertInvalidStatus(extraOutcome, QrValidationStatus.INVALID_REQUEST, DomainErrorCode.VALIDATION_ERROR)
    }

    // 5. Wrong field order
    @Test
    fun scenario05_wrongFieldOrder_isRejected() {
        val base = validLaundryFields().toMutableList()
        val issued = base[3]
        base[3] = base[4]
        base[4] = issued

        val swappedWire = LengthPrefixedUtf8Codec.encodeWire(QrProtocol.LAUNDRY_V1.wirePrefix, base)
        val outcome = createParser().parse(swappedWire)
        assertInvalidStatus(outcome, QrValidationStatus.INVALID_REQUEST, DomainErrorCode.VALIDATION_ERROR)
    }

    // 6. Malformed / padded / non-canonical Base64URL & malformed byte framing
    @Test
    fun scenario06_malformedPaddedOrNonCanonicalBase64Url_isRejected() {
        val validBody = LengthPrefixedUtf8Codec.encodeOrderedFields(validLaundryFields())
        val standardBase64WithPadding = QrProtocol.LAUNDRY_V1.wirePrefix +
            Base64.getEncoder().encodeToString(validBody)
        assertInvalidStatus(
            createParser().parse(standardBase64WithPadding),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        val paddedUrlBase64 = QrProtocol.LAUNDRY_V1.wirePrefix +
            Base64.getUrlEncoder().encodeToString(ByteArray(10) { 'a'.code.toByte() })
        assertInvalidStatus(
            createParser().parse(paddedUrlBase64),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        // Panjang % 4 == 1 tidak valid pada Base64URL.
        assertInvalidStatus(
            createParser().parse(QrProtocol.LAUNDRY_V1.wirePrefix + "ABCDE"),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        // Byte UTF-8 rusak (0xFF, 0xFE) di dalam payload terdekode.
        val invalidUtf8Payload = byteArrayOf(
            '3'.code.toByte(), ':'.code.toByte(), 'k'.code.toByte(), 'e'.code.toByte(), 'y'.code.toByte(),
            '='.code.toByte(), '2'.code.toByte(), ':'.code.toByte(), 0xFF.toByte(), 0xFE.toByte(), '\n'.code.toByte(),
        )
        val invalidUtf8Wire = QrProtocol.LAUNDRY_V1.wirePrefix +
            LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(invalidUtf8Payload)
        assertInvalidStatus(
            createParser().parse(invalidUtf8Wire),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        // Hilang newline penutup.
        val missingNewline = "14:schema_version=2:v1".toByteArray(StandardCharsets.UTF_8)
        assertInvalidStatus(
            createParser().parse(
                QrProtocol.LAUNDRY_V1.wirePrefix +
                    LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(missingNewline),
            ),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )
    }

    // 7. Unknown prefix & unknown version
    @Test
    fun scenario07_unknownPrefixAndUnsupportedVersion_returnUnknownFormat() {
        val encoded = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
            LengthPrefixedUtf8Codec.encodeOrderedFields(validLaundryFields()),
        )

        assertInvalidStatus(
            createParser().parse("OTHER-REQ|v1|$encoded"),
            QrValidationStatus.UNKNOWN_FORMAT,
            DomainErrorCode.VALIDATION_ERROR,
        )
        assertInvalidStatus(
            createParser().parse("SBQR-REQ|v2|$encoded"),
            QrValidationStatus.UNKNOWN_FORMAT,
            DomainErrorCode.VALIDATION_ERROR,
        )
        assertInvalidStatus(
            createParser().parse("POSQR-REQ|v2|$encoded"),
            QrValidationStatus.UNKNOWN_FORMAT,
            DomainErrorCode.VALIDATION_ERROR,
        )
        assertInvalidStatus(
            createParser().parse(
                LaundryQrParser.encodeToWire(
                    schemaVersion = "v2",
                    requestId = validRequestId,
                    challengeId = validChallengeB64,
                    issuedAtEpochMs = validIssuedAtMs.toString(),
                    expiresAtEpochMs = validExpiresAtMs.toString(),
                    tenantId = validTenantId,
                    deviceId = validDeviceId,
                    deviceFingerprint = validFingerprint,
                ),
            ),
            QrValidationStatus.UNKNOWN_FORMAT,
            DomainErrorCode.VALIDATION_ERROR,
        )
        assertInvalidStatus(
            createParser().parse("SBQR-REQ|v1|with whitespace"),
            QrValidationStatus.UNKNOWN_FORMAT,
            DomainErrorCode.VALIDATION_ERROR,
        )
    }

    // 8. Challenge not 32 bytes
    @Test
    fun scenario08_challengeNotExactly32Bytes_isRejected() {
        val shortChallenge = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(ByteArray(16) { 7 })
        val thirtyThreeByteChallenge = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(ByteArray(33) { 7 })

        for (badChallenge in listOf(shortChallenge, thirtyThreeByteChallenge, "not_base64=")) {
            val wire = LaundryQrParser.encodeToWire(
                requestId = validRequestId,
                challengeId = badChallenge,
                issuedAtEpochMs = validIssuedAtMs.toString(),
                expiresAtEpochMs = validExpiresAtMs.toString(),
                tenantId = validTenantId,
                deviceId = validDeviceId,
                deviceFingerprint = validFingerprint,
            )
            assertInvalidStatus(
                createParser().parse(wire),
                QrValidationStatus.INVALID_REQUEST,
                DomainErrorCode.VALIDATION_ERROR,
            )
        }
    }

    // 9. Invalid UUID
    @Test
    fun scenario09_invalidUuidInRequestOrTenantId_isRejected() {
        val badRequestUuidWire = LaundryQrParser.encodeToWire(
            requestId = "not-a-uuid",
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(badRequestUuidWire),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        val badTenantUuidWire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = "1-1-1-1-1",
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(badTenantUuidWire),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )
    }

    // 10. Invalid fingerprint
    @Test
    fun scenario10_invalidFingerprintFormat_returnsIdentityMismatch() {
        val badFingerprints = listOf(
            validFingerprint.uppercase(),
            validFingerprint.dropLast(1), // 63 hex
            validFingerprint + "a", // 65 hex
            validFingerprint.dropLast(1) + "g", // non-hex
        )

        for (badFp in badFingerprints) {
            val wire = LaundryQrParser.encodeToWire(
                requestId = validRequestId,
                challengeId = validChallengeB64,
                issuedAtEpochMs = validIssuedAtMs.toString(),
                expiresAtEpochMs = validExpiresAtMs.toString(),
                tenantId = validTenantId,
                deviceId = validDeviceId,
                deviceFingerprint = badFp,
            )
            assertInvalidStatus(
                createParser().parse(wire),
                QrValidationStatus.IDENTITY_MISMATCH,
                DomainErrorCode.BINDING_MISMATCH,
            )
        }
    }

    // 11. device_id mismatch with fingerprint
    @Test
    fun scenario11_deviceIdMismatchWithFingerprint_returnsIdentityMismatch() {
        val mismatchedWire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = "dev-ffffffffffffffff",
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(mismatchedWire),
            QrValidationStatus.IDENTITY_MISMATCH,
            DomainErrorCode.BINDING_MISMATCH,
        )

        val missingPrefixWire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validFingerprint.take(16),
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(missingPrefixWire),
            QrValidationStatus.IDENTITY_MISMATCH,
            DomainErrorCode.BINDING_MISMATCH,
        )
    }

    // 12. TTL > 10 minutes
    @Test
    fun scenario12_ttlExceeding10MinutesOrInvertedTimestamps_isRejected() {
        val overTtlWire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = (validIssuedAtMs + 600_001L).toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(overTtlWire),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )

        val invertedWire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validExpiresAtMs.toString(),
            expiresAtEpochMs = validIssuedAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(invertedWire),
            QrValidationStatus.INVALID_REQUEST,
            DomainErrorCode.VALIDATION_ERROR,
        )
    }

    // 13. Expired request via testable clock
    @Test
    fun scenario13_expiredRequest_returnsExpiredStatusWithSafeSummary() {
        val wire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )

        val justBeforeExpiry = createParser(nowMs = validExpiresAtMs - 1L).parse(wire)
        assertTrue(justBeforeExpiry is QrParseOutcome.Valid)

        val atExpiry = createParser(nowMs = validExpiresAtMs).parse(wire)
        assertInvalidStatus(atExpiry, QrValidationStatus.EXPIRED, DomainErrorCode.REQUEST_EXPIRED)
        val summary = (atExpiry as QrParseOutcome.Invalid).safeSummary
        assertNotNull(summary)
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, summary?.canonicalProductId)
        assertEquals(validTenantId, summary?.tenantId)
        assertEquals(validDeviceId, summary?.deviceId)
    }

    // 14. current_sequence != 0
    @Test
    fun scenario14_nonZeroOrMalformedCurrentSequenceInLaundry_isRejected() {
        for (badSeq in listOf("1", "00", "-1", "abc")) {
            val wire = LaundryQrParser.encodeToWire(
                requestId = validRequestId,
                challengeId = validChallengeB64,
                issuedAtEpochMs = validIssuedAtMs.toString(),
                expiresAtEpochMs = validExpiresAtMs.toString(),
                tenantId = validTenantId,
                deviceId = validDeviceId,
                deviceFingerprint = validFingerprint,
                currentSequence = badSeq,
            )
            assertInvalidStatus(
                createParser().parse(wire),
                QrValidationStatus.INVALID_REQUEST,
                DomainErrorCode.VALIDATION_ERROR,
            )
        }
    }

    // 15. POS legacy compatibility regression
    @Test
    fun scenario15_posLegacyProtocol_remainsCompatibleAndIsolatedFromLaundryRules() {
        val posWire = PosLegacyQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = validTenantId,
            deviceId = "pos-kasir-utama-01",
            deviceFingerprint = "legacy-pos-fp-not-64-hex",
            requestType = "RENEW_LICENSE",
            currentSequence = "5",
        )

        val outcome = createParser().parse(posWire)
        assertTrue(outcome is QrParseOutcome.Valid)
        val parsed = (outcome as QrParseOutcome.Valid).request
        assertEquals(QrProtocol.POS_LEGACY_V1, parsed.protocol)
        assertEquals(PosLegacyQrParser.POS_WIRE_PRODUCT_ID, parsed.wireProductId)
        assertEquals(PlatformProductIds.POS_PARFUM, parsed.canonicalProductId)
        assertEquals("pos-kasir-utama-01", parsed.deviceId)
        assertEquals("RENEW_LICENSE", parsed.requestType)
        assertEquals(5L, parsed.currentSequence)

        // Produk POS di prefix Laundry atau produk unknown ditolak sebagai UNKNOWN_PRODUCT.
        val wrongProductLaundry = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )
        assertInvalidStatus(
            createParser().parse(wrongProductLaundry),
            QrValidationStatus.UNKNOWN_PRODUCT,
            DomainErrorCode.NOT_FOUND,
        )
    }

    @Test
    fun parseUseCase_redactsSecretsAndPreservesDisabledAdapterAndSigningBoundaries() {
        val useCase = ParseQrRequestUseCase(createParser())
        val wire = LaundryQrParser.encodeToWire(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs.toString(),
            expiresAtEpochMs = validExpiresAtMs.toString(),
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
        )

        val preview = useCase(wire)
        assertEquals(QrValidationStatus.VALID, preview.status)
        assertNull(preview.errorCode)
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, preview.productDisplay)
        assertEquals(validTenantId, preview.tenantId)
        assertEquals(validDeviceId, preview.deviceId)
        assertEquals(validRequestId, preview.requestId)
        assertTrue(preview.adapterBoundaryNote.contains("DISABLED_PENDING_CONTRACT"))
        assertFalse(preview.toString().contains(validChallengeB64))
        assertFalse(preview.toString().contains(validFingerprint))

        // Kebijakan adapter Laundry tetap terkunci DISABLED_PENDING_CONTRACT.
        val policyCheck = ProductRegistryPolicy.validateIntegrationStatus(
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            requestedStatus = IntegrationStatus.ENABLED,
        )
        assertTrue(policyCheck is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, policyCheck.errorOrNull()?.code)
    }

    @Test
    fun parseUseCase_posV2ValidOmitsPreviewLabel_andRejectsTamperedPayload() {
        val clock = QrClock { fixedNowMs }
        val useCase = ParseQrRequestUseCase(
            MultiProductQrParser(
                laundryParser = LaundryQrParser(clock),
                posLegacyParser = PosLegacyQrParser(clock),
                posV2Parser = PosV2QrParser(clock),
            ),
        )
        val posWire = PosV2QrTestFactory.create(
            requestId = validRequestId,
            challengeId = validChallengeB64,
            issuedAtEpochMs = validIssuedAtMs,
            expiresAtEpochMs = validExpiresAtMs,
            tenantId = validTenantId,
            deviceId = validDeviceId,
            deviceFingerprint = validFingerprint,
            requestType = "INITIAL_ACTIVATION",
            currentSequence = 0L,
        )

        val preview = useCase(posWire)
        assertEquals(QrValidationStatus.VALID, preview.status)
        assertEquals(PlatformProductIds.POS_PARFUM, preview.canonicalProductId)
        assertFalse(preview.statusMessage.contains("mode pratinjau", ignoreCase = true))
        assertFalse(preview.adapterBoundaryNote.contains("mode pratinjau", ignoreCase = true))

        // Mutasi 1 byte pada payload/signature base64url wajib ditolak fail-closed.
        val lastChar = posWire.last()
        val replacementChar = if (lastChar == 'A') 'B' else 'A'
        val tamperedWire = posWire.dropLast(1) + replacementChar
        val tamperedOutcome = useCase(tamperedWire)
        assertFalse(tamperedOutcome.status == QrValidationStatus.VALID)
    }

    private fun assertInvalidStatus(
        outcome: QrParseOutcome,
        expectedStatus: QrValidationStatus,
        expectedErrorCode: DomainErrorCode,
    ) {
        assertTrue("Expected Invalid outcome but got $outcome", outcome is QrParseOutcome.Invalid)
        val invalid = outcome as QrParseOutcome.Invalid
        assertEquals(expectedStatus, invalid.status)
        assertEquals(expectedErrorCode, invalid.errorCode)
    }
}

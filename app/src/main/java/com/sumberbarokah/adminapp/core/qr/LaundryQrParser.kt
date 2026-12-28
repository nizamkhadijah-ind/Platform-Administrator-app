package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds

/**
 * Parser khusus protokol QR Request Laundry (`SBQR-REQ|v1|`).
 *
 * Seluruh validasi byte, urutan 11 field, Base64URL tanpa padding, UUID, challenge 32-byte,
 * fingerprint 64-hex lowercase, kecocokan `dev-<16>`, TTL <= 600.000 ms, expiry via `QrClock`,
 * `request_type = REGISTER_TENANT`, dan `current_sequence = 0` dijalankan ketat tanpa mengubah
 * payload sebelum validasi byte selesai.
 */
class LaundryQrParser(
    private val clock: QrClock,
) {

    fun parse(rawWire: String): QrParseOutcome {
        if (!rawWire.startsWith(QrProtocol.LAUNDRY_V1.wirePrefix)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Prefix atau versi protokol QR Laundry tidak dikenal.",
            )
        }

        val encodedPayload = rawWire.substring(QrProtocol.LAUNDRY_V1.wirePrefix.length)
        val payloadBytes = when (val b64 = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(encodedPayload)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> b64.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = b64.reason,
                )
            }
        }

        val rawFields = when (val decoded = LengthPrefixedUtf8Codec.decodeOrderedFields(payloadBytes)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = decoded.reason,
                )
            }
        }

        // Periksa duplikasi & kelengkapan sebelum urutan atau isi dievaluasi.
        val seenKeys = HashSet<String>(rawFields.size)
        for (field in rawFields) {
            if (!seenKeys.add(field.key)) {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "Field duplikat terdeteksi: ${field.key}.",
                )
            }
        }

        val missingKeys = EXPECTED_FIELD_ORDER.filterNot { it in seenKeys }
        if (missingKeys.isNotEmpty()) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Field wajib hilang: ${missingKeys.joinToString(", ")}.",
            )
        }

        val extraKeys = seenKeys.filterNot { it in EXPECTED_FIELD_SET }
        if (extraKeys.isNotEmpty()) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Field tambahan tidak dikenal: ${extraKeys.joinToString(", ")}.",
            )
        }

        if (rawFields.size != EXPECTED_FIELD_ORDER.size) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Jumlah field QR Laundry harus tepat ${EXPECTED_FIELD_ORDER.size}.",
            )
        }

        for (index in EXPECTED_FIELD_ORDER.indices) {
            if (rawFields[index].key != EXPECTED_FIELD_ORDER[index]) {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "Urutan field tidak valid pada indeks $index: diharapkan '${EXPECTED_FIELD_ORDER[index]}', ditemukan '${rawFields[index].key}'.",
                )
            }
        }

        val values = rawFields.associate { it.key to it.value }
        val schemaVersion = values.getValue(FIELD_SCHEMA_VERSION)
        val requestId = values.getValue(FIELD_REQUEST_ID)
        val challengeId = values.getValue(FIELD_CHALLENGE_ID)
        val issuedAtStr = values.getValue(FIELD_ISSUED_AT)
        val expiresAtStr = values.getValue(FIELD_EXPIRES_AT)
        val productId = values.getValue(FIELD_PRODUCT_ID)
        val tenantId = values.getValue(FIELD_TENANT_ID)
        val deviceId = values.getValue(FIELD_DEVICE_ID)
        val deviceFingerprint = values.getValue(FIELD_DEVICE_FINGERPRINT)
        val requestType = values.getValue(FIELD_REQUEST_TYPE)
        val currentSequenceStr = values.getValue(FIELD_CURRENT_SEQUENCE)

        val issuedAt = parseStrictNonNegativeEpochMs(issuedAtStr)
        val expiresAt = parseStrictNonNegativeEpochMs(expiresAtStr)
        val currentSequence = parseStrictNonNegativeLong(currentSequenceStr)

        val partialSummary = QrSafeSummary(
            protocol = QrProtocol.LAUNDRY_V1,
            schemaVersion = schemaVersion,
            wireProductId = productId,
            canonicalProductId = productId,
            tenantId = tenantId,
            deviceId = deviceId,
            requestId = requestId,
            requestType = requestType,
            currentSequence = currentSequence,
            issuedAtEpochMs = issuedAt,
            expiresAtEpochMs = expiresAt,
        )

        if (schemaVersion != EXPECTED_SCHEMA_VERSION) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Versi schema QR Laundry tidak didukung: $schemaVersion.",
                safeSummary = partialSummary,
            )
        }

        if (productId != PlatformProductIds.LAUNDRY_MANAGEMENT) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_PRODUCT,
                errorCode = DomainErrorCode.NOT_FOUND,
                message = "Produk '$productId' tidak dikenal atau tidak sesuai protokol SBQR-REQ.",
                safeSummary = partialSummary,
            )
        }

        if (!isStrictUuid(requestId)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "request_id harus berupa UUID kanonis yang valid.",
                safeSummary = partialSummary,
            )
        }

        if (!isStrictUuid(tenantId)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "tenant_id harus berupa UUID kanonis yang valid.",
                safeSummary = partialSummary,
            )
        }

        val challengeBytes = when (val cRes = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(challengeId, 64)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> cRes.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "challenge_id bukan Base64URL tanpa padding yang valid.",
                    safeSummary = partialSummary,
                )
            }
        }
        if (challengeBytes.size != CHALLENGE_BYTE_LENGTH) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "challenge_id harus merepresentasikan tepat $CHALLENGE_BYTE_LENGTH byte.",
                safeSummary = partialSummary,
            )
        }

        if (!FINGERPRINT_HEX_REGEX.matches(deviceFingerprint)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.IDENTITY_MISMATCH,
                errorCode = DomainErrorCode.BINDING_MISMATCH,
                message = "device_fingerprint harus berupa 64 karakter hexadecimal huruf kecil.",
                safeSummary = partialSummary,
            )
        }

        if (!DEVICE_ID_REGEX.matches(deviceId)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.IDENTITY_MISMATCH,
                errorCode = DomainErrorCode.BINDING_MISMATCH,
                message = "Format device_id tidak valid (wajib 'dev-' diikuti 16 karakter hex huruf kecil).",
                safeSummary = partialSummary,
            )
        }

        val expectedDeviceId = "dev-${deviceFingerprint.substring(0, 16)}"
        if (deviceId != expectedDeviceId) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.IDENTITY_MISMATCH,
                errorCode = DomainErrorCode.BINDING_MISMATCH,
                message = "device_id tidak cocok dengan 16 karakter pertama device_fingerprint.",
                safeSummary = partialSummary,
            )
        }

        if (issuedAt == null || expiresAt == null) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "issued_at dan expires_at harus berupa epoch milliseconds integer yang valid.",
                safeSummary = partialSummary,
            )
        }

        if (issuedAt > expiresAt) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "issued_at tidak boleh lebih besar daripada expires_at.",
                safeSummary = partialSummary,
            )
        }

        val ttl = expiresAt - issuedAt
        if (ttl > MAX_TTL_MS) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Masa berlaku request ($ttl ms) melebihi batas maksimum $MAX_TTL_MS ms (10 menit).",
                safeSummary = partialSummary,
            )
        }

        if (requestType != EXPECTED_REQUEST_TYPE) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "request_type tidak didukung pada tahap ini: $requestType.",
                safeSummary = partialSummary,
            )
        }

        if (currentSequence != 0L) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "current_sequence harus bernilai 0 untuk pendaftaran awal.",
                safeSummary = partialSummary,
            )
        }

        if (clock.nowEpochMs() >= expiresAt) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.EXPIRED,
                errorCode = DomainErrorCode.REQUEST_EXPIRED,
                message = "QR Request telah kedaluwarsa menurut waktu lokal administrator.",
                safeSummary = partialSummary,
            )
        }

        return QrParseOutcome.Valid(
            ParsedQrRequest(
                protocol = QrProtocol.LAUNDRY_V1,
                schemaVersion = schemaVersion,
                requestId = requestId,
                challengeId = challengeId,
                issuedAtEpochMs = issuedAt,
                expiresAtEpochMs = expiresAt,
                wireProductId = productId,
                canonicalProductId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = tenantId,
                deviceId = deviceId,
                deviceFingerprint = deviceFingerprint,
                requestType = requestType,
                currentSequence = currentSequence,
            ),
        )
    }

    companion object {
        const val EXPECTED_SCHEMA_VERSION = "v1"
        const val EXPECTED_REQUEST_TYPE = "REGISTER_TENANT"
        const val CHALLENGE_BYTE_LENGTH = 32
        const val MAX_TTL_MS = 600_000L

        const val FIELD_SCHEMA_VERSION = "schema_version"
        const val FIELD_REQUEST_ID = "request_id"
        const val FIELD_CHALLENGE_ID = "challenge_id"
        const val FIELD_ISSUED_AT = "issued_at"
        const val FIELD_EXPIRES_AT = "expires_at"
        const val FIELD_PRODUCT_ID = "product_id"
        const val FIELD_TENANT_ID = "tenant_id"
        const val FIELD_DEVICE_ID = "device_id"
        const val FIELD_DEVICE_FINGERPRINT = "device_fingerprint"
        const val FIELD_REQUEST_TYPE = "request_type"
        const val FIELD_CURRENT_SEQUENCE = "current_sequence"

        val EXPECTED_FIELD_ORDER: List<String> = listOf(
            FIELD_SCHEMA_VERSION,
            FIELD_REQUEST_ID,
            FIELD_CHALLENGE_ID,
            FIELD_ISSUED_AT,
            FIELD_EXPIRES_AT,
            FIELD_PRODUCT_ID,
            FIELD_TENANT_ID,
            FIELD_DEVICE_ID,
            FIELD_DEVICE_FINGERPRINT,
            FIELD_REQUEST_TYPE,
            FIELD_CURRENT_SEQUENCE,
        )
        private val EXPECTED_FIELD_SET = EXPECTED_FIELD_ORDER.toSet()

        private val UUID_CANONICAL_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        private val FINGERPRINT_HEX_REGEX = Regex("^[0-9a-f]{64}$")
        private val DEVICE_ID_REGEX = Regex("^dev-[0-9a-f]{16}$")

        fun isStrictUuid(raw: String): Boolean = UUID_CANONICAL_REGEX.matches(raw)

        fun parseStrictNonNegativeLong(raw: String): Long? {
            if (raw.isEmpty() || raw.length > 19) return null
            if (raw.length > 1 && raw[0] == '0') return null
            if (!raw.all { it in '0'..'9' }) return null
            return raw.toLongOrNull()
        }

        fun parseStrictNonNegativeEpochMs(raw: String): Long? = parseStrictNonNegativeLong(raw)

        fun encodeToWire(
            schemaVersion: String = EXPECTED_SCHEMA_VERSION,
            requestId: String,
            challengeId: String,
            issuedAtEpochMs: String,
            expiresAtEpochMs: String,
            productId: String = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId: String,
            deviceId: String,
            deviceFingerprint: String,
            requestType: String = EXPECTED_REQUEST_TYPE,
            currentSequence: String = "0",
        ): String = LengthPrefixedUtf8Codec.encodeWire(
            prefix = QrProtocol.LAUNDRY_V1.wirePrefix,
            fields = listOf(
                FIELD_SCHEMA_VERSION to schemaVersion,
                FIELD_REQUEST_ID to requestId,
                FIELD_CHALLENGE_ID to challengeId,
                FIELD_ISSUED_AT to issuedAtEpochMs,
                FIELD_EXPIRES_AT to expiresAtEpochMs,
                FIELD_PRODUCT_ID to productId,
                FIELD_TENANT_ID to tenantId,
                FIELD_DEVICE_ID to deviceId,
                FIELD_DEVICE_FINGERPRINT to deviceFingerprint,
                FIELD_REQUEST_TYPE to requestType,
                FIELD_CURRENT_SEQUENCE to currentSequence,
            ),
        )
    }
}

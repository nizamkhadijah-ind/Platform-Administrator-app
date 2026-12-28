package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds

/**
 * Parser protokol POS lama (`POSQR-REQ|v1|`) sesuai kontrak teraudit pada
 * `docs/05-API-CONTRACT.md` §4.2. Terpisah sepenuhnya dari `LaundryQrParser`.
 */
class PosLegacyQrParser(
    private val clock: QrClock,
) {

    fun parse(rawWire: String): QrParseOutcome {
        if (!rawWire.startsWith(QrProtocol.POS_LEGACY_V1.wirePrefix)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Prefix atau versi protokol POS QR tidak dikenal.",
            )
        }

        val encodedPayload = rawWire.substring(QrProtocol.POS_LEGACY_V1.wirePrefix.length)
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

        val seenKeys = HashSet<String>(rawFields.size)
        for (field in rawFields) {
            if (!seenKeys.add(field.key)) {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "Field duplikat pada payload POS: ${field.key}.",
                )
            }
        }

        if (rawFields.size != LaundryQrParser.EXPECTED_FIELD_ORDER.size) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Jumlah field payload POS tidak lengkap.",
            )
        }

        for (index in LaundryQrParser.EXPECTED_FIELD_ORDER.indices) {
            if (rawFields[index].key != LaundryQrParser.EXPECTED_FIELD_ORDER[index]) {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "Urutan field payload POS tidak valid pada indeks $index.",
                )
            }
        }

        val values = rawFields.associate { it.key to it.value }
        val schemaVersion = values.getValue(LaundryQrParser.FIELD_SCHEMA_VERSION)
        val requestId = values.getValue(LaundryQrParser.FIELD_REQUEST_ID)
        val challengeId = values.getValue(LaundryQrParser.FIELD_CHALLENGE_ID)
        val issuedAtStr = values.getValue(LaundryQrParser.FIELD_ISSUED_AT)
        val expiresAtStr = values.getValue(LaundryQrParser.FIELD_EXPIRES_AT)
        val wireProductId = values.getValue(LaundryQrParser.FIELD_PRODUCT_ID)
        val tenantId = values.getValue(LaundryQrParser.FIELD_TENANT_ID)
        val deviceId = values.getValue(LaundryQrParser.FIELD_DEVICE_ID)
        val deviceFingerprint = values.getValue(LaundryQrParser.FIELD_DEVICE_FINGERPRINT)
        val requestType = values.getValue(LaundryQrParser.FIELD_REQUEST_TYPE)
        val currentSequenceStr = values.getValue(LaundryQrParser.FIELD_CURRENT_SEQUENCE)

        val canonicalProductId = when (wireProductId) {
            POS_WIRE_PRODUCT_ID, PlatformProductIds.POS_PARFUM -> PlatformProductIds.POS_PARFUM
            else -> wireProductId
        }
        val issuedAt = LaundryQrParser.parseStrictNonNegativeEpochMs(issuedAtStr)
        val expiresAt = LaundryQrParser.parseStrictNonNegativeEpochMs(expiresAtStr)
        val currentSequence = LaundryQrParser.parseStrictNonNegativeLong(currentSequenceStr)

        val safeSummary = QrSafeSummary(
            protocol = QrProtocol.POS_LEGACY_V1,
            schemaVersion = schemaVersion,
            wireProductId = wireProductId,
            canonicalProductId = canonicalProductId,
            tenantId = tenantId,
            deviceId = deviceId,
            requestId = requestId,
            requestType = requestType,
            currentSequence = currentSequence,
            issuedAtEpochMs = issuedAt,
            expiresAtEpochMs = expiresAt,
        )

        if (schemaVersion != LaundryQrParser.EXPECTED_SCHEMA_VERSION) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Versi schema POS QR tidak didukung: $schemaVersion.",
                safeSummary = safeSummary,
            )
        }

        if (wireProductId != POS_WIRE_PRODUCT_ID && wireProductId != PlatformProductIds.POS_PARFUM) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_PRODUCT,
                errorCode = DomainErrorCode.NOT_FOUND,
                message = "Produk '$wireProductId' tidak dikenal pada protokol POS.",
                safeSummary = safeSummary,
            )
        }

        if (!LaundryQrParser.isStrictUuid(requestId) || !LaundryQrParser.isStrictUuid(tenantId)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "request_id dan tenant_id POS harus berupa UUID yang valid.",
                safeSummary = safeSummary,
            )
        }

        val challengeBytes = when (val cRes = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(challengeId, 64)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> cRes.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.INVALID_REQUEST,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "challenge_id POS tidak valid.",
                    safeSummary = safeSummary,
                )
            }
        }
        if (challengeBytes.size != LaundryQrParser.CHALLENGE_BYTE_LENGTH) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "challenge_id POS harus 32 byte.",
                safeSummary = safeSummary,
            )
        }

        if (deviceId.isBlank() || deviceId.any { it.isWhitespace() || it.isISOControl() } || deviceFingerprint.isBlank()) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.IDENTITY_MISMATCH,
                errorCode = DomainErrorCode.BINDING_MISMATCH,
                message = "Identitas perangkat POS tidak valid.",
                safeSummary = safeSummary,
            )
        }

        if (issuedAt == null || expiresAt == null || issuedAt > expiresAt) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Timestamp issued_at / expires_at POS tidak valid.",
                safeSummary = safeSummary,
            )
        }

        if (expiresAt - issuedAt > LaundryQrParser.MAX_TTL_MS) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Masa berlaku request POS melebihi 600.000 ms.",
                safeSummary = safeSummary,
            )
        }

        if (requestType.isBlank() || currentSequence == null) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "request_type atau current_sequence POS tidak valid.",
                safeSummary = safeSummary,
            )
        }

        if (clock.nowEpochMs() >= expiresAt) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.EXPIRED,
                errorCode = DomainErrorCode.REQUEST_EXPIRED,
                message = "QR Request POS telah kedaluwarsa.",
                safeSummary = safeSummary,
            )
        }

        return QrParseOutcome.Valid(
            ParsedQrRequest(
                protocol = QrProtocol.POS_LEGACY_V1,
                schemaVersion = schemaVersion,
                requestId = requestId,
                challengeId = challengeId,
                issuedAtEpochMs = issuedAt,
                expiresAtEpochMs = expiresAt,
                wireProductId = wireProductId,
                canonicalProductId = canonicalProductId,
                tenantId = tenantId,
                deviceId = deviceId,
                deviceFingerprint = deviceFingerprint,
                requestType = requestType,
                currentSequence = currentSequence,
            ),
        )
    }

    companion object {
        const val POS_WIRE_PRODUCT_ID = "pos-parfum-refill"

        fun encodeToWire(
            schemaVersion: String = LaundryQrParser.EXPECTED_SCHEMA_VERSION,
            requestId: String,
            challengeId: String,
            issuedAtEpochMs: String,
            expiresAtEpochMs: String,
            productId: String = POS_WIRE_PRODUCT_ID,
            tenantId: String,
            deviceId: String,
            deviceFingerprint: String,
            requestType: String,
            currentSequence: String,
        ): String = LengthPrefixedUtf8Codec.encodeWire(
            prefix = QrProtocol.POS_LEGACY_V1.wirePrefix,
            fields = listOf(
                LaundryQrParser.FIELD_SCHEMA_VERSION to schemaVersion,
                LaundryQrParser.FIELD_REQUEST_ID to requestId,
                LaundryQrParser.FIELD_CHALLENGE_ID to challengeId,
                LaundryQrParser.FIELD_ISSUED_AT to issuedAtEpochMs,
                LaundryQrParser.FIELD_EXPIRES_AT to expiresAtEpochMs,
                LaundryQrParser.FIELD_PRODUCT_ID to productId,
                LaundryQrParser.FIELD_TENANT_ID to tenantId,
                LaundryQrParser.FIELD_DEVICE_ID to deviceId,
                LaundryQrParser.FIELD_DEVICE_FINGERPRINT to deviceFingerprint,
                LaundryQrParser.FIELD_REQUEST_TYPE to requestType,
                LaundryQrParser.FIELD_CURRENT_SEQUENCE to currentSequence,
            ),
        )
    }
}

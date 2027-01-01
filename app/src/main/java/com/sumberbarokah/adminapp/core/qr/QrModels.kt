package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode

enum class QrProtocol(
    val prefixToken: String,
    val schemaVersion: String,
    val wirePrefix: String,
) {
    POS_LEGACY_V1(
        prefixToken = "POSQR-REQ",
        schemaVersion = "v1",
        wirePrefix = "POSQR-REQ|v1|",
    ),
    POS_V2(
        prefixToken = "POSQR-REQ",
        schemaVersion = "v2",
        wirePrefix = "POSQR-REQ|v2|",
    ),
    POS_V3(
        prefixToken = "POSQR3",
        schemaVersion = "v2",
        wirePrefix = "POSQR3:",
    ),
    LAUNDRY_V1(
        prefixToken = "SBQR-REQ",
        schemaVersion = "v1",
        wirePrefix = "SBQR-REQ|v1|",
    ),
}

fun interface QrClock {
    fun nowEpochMs(): Long
}

enum class QrValidationStatus {
    VALID,
    EXPIRED,
    UNKNOWN_FORMAT,
    IDENTITY_MISMATCH,
    UNKNOWN_PRODUCT,
    INVALID_REQUEST,
}

/**
 * Ringkasan aman untuk pratinjau UI bahkan ketika validasi bisnis gagal (misal kedaluwarsa atau
 * identitas tidak cocok). Tidak pernah menyimpan challenge mentah maupun device fingerprint mentah.
 */
data class QrSafeSummary(
    val protocol: QrProtocol,
    val schemaVersion: String,
    val wireProductId: String,
    val canonicalProductId: String,
    val tenantId: String,
    val deviceId: String,
    val requestId: String,
    val requestType: String,
    val currentSequence: Long?,
    val issuedAtEpochMs: Long?,
    val expiresAtEpochMs: Long?,
    val pairingCode: String? = null,
)

data class ParsedQrRequest(
    val protocol: QrProtocol,
    val schemaVersion: String,
    val requestId: String,
    val challengeId: String,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val wireProductId: String,
    val canonicalProductId: String,
    val tenantId: String,
    val deviceId: String,
    val deviceFingerprint: String,
    val requestType: String,
    val currentSequence: Long,
    val deviceSigningPublicKeySpkiB64: String? = null,
    val deviceSigningKeyFingerprintSha256: String? = null,
    val requestEcdhPublicKeySpkiB64: String? = null,
    val pairingCode: String? = null,
    val requestSignature: ByteArray? = null,
    val catalogVersion: String? = null,
    val catalogAssetSha256: String? = null,
) {
    fun toSafeSummary(): QrSafeSummary = QrSafeSummary(
        protocol = protocol,
        schemaVersion = schemaVersion,
        wireProductId = wireProductId,
        canonicalProductId = canonicalProductId,
        tenantId = tenantId,
        deviceId = deviceId,
        requestId = requestId,
        requestType = requestType,
        currentSequence = currentSequence,
        issuedAtEpochMs = issuedAtEpochMs,
        expiresAtEpochMs = expiresAtEpochMs,
        pairingCode = pairingCode,
    )

    override fun toString(): String =
        "ParsedQrRequest(protocol=$protocol, schemaVersion=$schemaVersion, product=$canonicalProductId, " +
            "requestId=$requestId, tenantId=$tenantId, deviceId=$deviceId, requestType=$requestType, " +
            "currentSequence=$currentSequence, pairingCode=$pairingCode, challengeId=[REDACTED], " +
            "deviceFingerprint=[REDACTED], requestSignature=[REDACTED])"
}

sealed interface QrParseOutcome {
    data class Valid(val request: ParsedQrRequest) : QrParseOutcome

    data class Invalid(
        val status: QrValidationStatus,
        val errorCode: DomainErrorCode,
        val message: String,
        val safeSummary: QrSafeSummary? = null,
    ) : QrParseOutcome
}

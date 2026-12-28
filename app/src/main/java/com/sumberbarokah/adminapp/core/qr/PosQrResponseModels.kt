package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode

/**
 * Metadata katalog opsional untuk QR Response POS Parfum (`POSQR-RES|v1|`).
 * Field dengan nilai kosong/blank tidak akan diserialisasi ke payload kanonis.
 */
data class PosCatalogMetadata(
    val catalogVersion: String? = null,
    val catalogAssetSha256: String? = null,
    val catalogKeyB64: String? = null,
)

/**
 * Model kanonis 16 field wajib + 3 field katalog opsional untuk `POSQR-RES|v1|` sesuai kontrak
 * repository `nizamkhadijah-ind/Pos-parfum-refil` (`QrPayloadSerializer`).
 */
data class PosQrResponsePayload(
    val schemaVersion: String = PosQrResponseCodec.SCHEMA_VERSION,
    val responseId: String,
    val requestId: String,
    val challengeId: String,
    val wireProductId: String = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
    val tenantId: String,
    val deviceId: String,
    val licenseId: String,
    val planCode: String,
    val subscriptionStatus: String,
    val entitlements: List<String>,
    val issuedAtEpochMs: Long,
    val validFromEpochMs: Long,
    val validUntilEpochMs: Long,
    val sequenceNumber: Long,
    val keyId: String,
    val catalogVersion: String? = null,
    val catalogAssetSha256: String? = null,
    val catalogKeyB64: String? = null,
) {
    val normalizedEntitlementsCsv: String
        get() = PosQrResponseCodec.formatEntitlementsCsv(entitlements)

    override fun toString(): String =
        "PosQrResponsePayload(schemaVersion=$schemaVersion, responseId=$responseId, requestId=$requestId, " +
            "wireProductId=$wireProductId, tenantId=$tenantId, deviceId=$deviceId, licenseId=$licenseId, " +
            "planCode=$planCode, subscriptionStatus=$subscriptionStatus, sequenceNumber=$sequenceNumber, " +
            "keyId=$keyId, challengeId=[REDACTED], catalogKeyB64=[REDACTED])"
}

/**
 * Hasil dekode ketat `POSQR-RES|v1|<payload>|<signature>` beserta byte mentah kanonis dan signature DER
 * untuk keperluan verifikasi ECDSA P-256 (`SHA256withECDSA`).
 */
data class DecodedPosQrResponse(
    val payload: PosQrResponsePayload,
    val canonicalPayloadBytes: ByteArray,
    val signatureDerBytes: ByteArray,
    val signatureBase64Url: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedPosQrResponse) return false
        return payload == other.payload &&
            canonicalPayloadBytes.contentEquals(other.canonicalPayloadBytes) &&
            signatureDerBytes.contentEquals(other.signatureDerBytes) &&
            signatureBase64Url == other.signatureBase64Url
    }

    override fun hashCode(): Int {
        var result = payload.hashCode()
        result = 31 * result + canonicalPayloadBytes.contentHashCode()
        result = 31 * result + signatureDerBytes.contentHashCode()
        result = 31 * result + signatureBase64Url.hashCode()
        return result
    }
}

sealed interface PosQrResponseDecodeOutcome {
    data class Valid(val decoded: DecodedPosQrResponse) : PosQrResponseDecodeOutcome

    data class Invalid(
        val errorCode: DomainErrorCode,
        val message: String,
    ) : PosQrResponseDecodeOutcome
}

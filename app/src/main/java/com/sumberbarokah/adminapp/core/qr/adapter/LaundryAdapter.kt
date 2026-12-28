package com.sumberbarokah.adminapp.core.qr.adapter

import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import java.nio.charset.StandardCharsets

/**
 * Stub nonaktif untuk adapter `LAUNDRY_MANAGEMENT` (`DISABLED_PENDING_CONTRACT`).
 *
 * Sesuai `docs/05-API-CONTRACT.md` & `docs/07-TASK-ROADMAP.md`, seluruh penerbitan lisensi,
 * encoding/signing QR Response, maupun rekonsiliasi bukti kredit Laundry harus selalu ditolak
 * dengan `DomainErrorCode.ADAPTER_UNAVAILABLE` hingga kontrak lintas aplikasi diverifikasi.
 */
class LaundryAdapter : ProductAdapter {

    override val productId: String = PlatformProductIds.LAUNDRY_MANAGEMENT
    override val adapterKey: String = ADAPTER_KEY
    override val protocol: QrProtocol = QrProtocol.LAUNDRY_V1
    override val integrationStatus: IntegrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT

    override fun validateProductBinding(product: Product, tenant: Tenant): DomainResult<Unit> =
        adapterUnavailable("Validasi penerbitan Laundry diblokir.")

    override fun verifyTrustedKeyProvisioning(signingKey: SigningKey): DomainResult<Unit> =
        adapterUnavailable("Key kepercayaan Laundry belum dikontrakkan.")

    override fun computeRequestDigest(request: ParsedQrRequest): String {
        val canonicalReqBytes = LengthPrefixedUtf8Codec.encodeOrderedFields(
            listOf(
                "schema_version" to request.schemaVersion,
                "request_id" to request.requestId,
                "challenge_id" to request.challengeId,
                "issued_at" to request.issuedAtEpochMs.toString(),
                "expires_at" to request.expiresAtEpochMs.toString(),
                "product_id" to request.wireProductId,
                "tenant_id" to request.tenantId,
                "device_id" to request.deviceId,
                "device_fingerprint" to request.deviceFingerprint,
                "request_type" to request.requestType,
                "current_sequence" to request.currentSequence.toString(),
            ),
        )
        return PosQrSignatureVerifier.sha256Hex(canonicalReqBytes)
    }

    override fun computeChallengeDigest(challengeId: String): String =
        PosQrSignatureVerifier.sha256Hex(challengeId.toByteArray(StandardCharsets.UTF_8))

    override fun buildCanonicalResponsePayload(context: AdapterIssuanceContext): DomainResult<AdapterCanonicalPayload> =
        adapterUnavailable("Canonical payload QR Response Laundry belum dikontrakkan.")

    override fun signCanonicalResponse(
        signingService: SigningService,
        keyId: String,
        keystoreAlias: String,
        canonicalPayloadBytes: ByteArray,
    ): DomainResult<SigningPayloadResult> =
        adapterUnavailable("Signing QR Response Laundry diblokir.")

    override fun encodeAndVerifyWireResponse(
        canonicalPayloadBytes: ByteArray,
        signatureBase64Url: String,
        publicKeyPem: String?,
    ): DomainResult<AdapterSignedWireResponse> =
        adapterUnavailable("Encoding QR Response Laundry diblokir.")

    override fun reconstructWireResponseFromStoredLicense(
        request: ParsedQrRequest,
        licenseRecord: LicenseRecord,
        deviceId: String,
    ): DomainResult<AdapterReconstructedWireResponse> =
        adapterUnavailable("Rekonstruksi QR Response Laundry diblokir.")

    fun reconcileCreditConsumptionStub(): DomainResult<Nothing> =
        adapterUnavailable("Rekonsiliasi bukti konsumsi kredit Laundry belum tersedia (DISABLED_PENDING_CONTRACT).")

    private fun adapterUnavailable(detail: String): DomainResult.Failure =
        DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                message = "$detail Adapter ${PlatformProductIds.LAUNDRY_MANAGEMENT} tetap DISABLED_PENDING_CONTRACT.",
                field = "productId",
            ),
        )

    companion object {
        const val ADAPTER_KEY = "laundry_management"
    }
}

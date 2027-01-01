package com.sumberbarokah.adminapp.domain.usecase.qr

import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogEnvelopeIssuanceParams
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelope
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
import com.sumberbarokah.adminapp.core.security.CatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.LicenseCore
import com.sumberbarokah.adminapp.domain.service.LicenseIssuanceCommand
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseAuditActions
import java.util.UUID

data class PosIssuanceReadiness(
    val isIdempotentRetry: Boolean,
    val tenantDisplayName: String,
    val deviceId: String,
    val planCode: String,
    val subscriptionStatus: SubscriptionStatus,
    val nextSequence: Long,
    val signingKeyId: String,
)

data class PosQrIssuanceResult(
    val payload: PosQrResponsePayload,
    val canonicalPayloadBytes: ByteArray,
    val wireResponse: String,
    val signatureBase64Url: String,
    val licenseRecord: LicenseRecord,
    val issuanceRequest: IssuanceRequest,
    val auditEvent: AuditEvent?,
    val isIdempotentRetry: Boolean,
    val catalogEnvelope: PosCatalogKeyEnvelope? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PosQrIssuanceResult) return false
        return payload == other.payload &&
            canonicalPayloadBytes.contentEquals(other.canonicalPayloadBytes) &&
            wireResponse == other.wireResponse &&
            signatureBase64Url == other.signatureBase64Url &&
            licenseRecord == other.licenseRecord &&
            issuanceRequest == other.issuanceRequest &&
            auditEvent == other.auditEvent &&
            isIdempotentRetry == other.isIdempotentRetry &&
            catalogEnvelope == other.catalogEnvelope
    }

    override fun hashCode(): Int {
        var result = payload.hashCode()
        result = 31 * result + canonicalPayloadBytes.contentHashCode()
        result = 31 * result + wireResponse.hashCode()
        result = 31 * result + signatureBase64Url.hashCode()
        result = 31 * result + licenseRecord.hashCode()
        result = 31 * result + issuanceRequest.hashCode()
        result = 31 * result + (auditEvent?.hashCode() ?: 0)
        result = 31 * result + isIdempotentRetry.hashCode()
        result = 31 * result + (catalogEnvelope?.hashCode() ?: 0)
        return result
    }
}

/**
 * Use case penerbitan dan penandatanganan QR Response POS Parfum (`POSQR-RES|v1|`) secara atomik
 * (M7-04B / T11) yang mendelegasikan seluruh orkestrasi kelayakan, sequence monotonik,
 * idempotency/anti-replay, signing fail-closed, dan audit ke `LicenseCore` + `PosParfumAdapter`.
 */
class IssuePosQrResponseUseCase(
    private val multiProductQrParser: MultiProductQrParser,
    productRepository: ProductRepository,
    tenantRepository: TenantRepository,
    deviceRepository: DeviceRepository,
    subscriptionRepository: SubscriptionRepository,
    planRepository: PlanRepository,
    licenseRepository: LicenseRepository,
    signingKeyRepository: SigningKeyRepository,
    adminSecurityStateRepository: AdminSecurityStateRepository,
    signingService: SigningService,
    posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
    auditService: AuditService,
    transactionRunner: TransactionRunner,
    qrClock: QrClock,
    reauthClockEpochMs: () -> Long = System::currentTimeMillis,
    uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    paymentRepository: PaymentRepository? = null,
    private val catalogKeyProvider: CatalogKeyProvider? = null,
) {
    private val licenseCore = LicenseCore(
        multiProductQrParser = multiProductQrParser,
        productAdapterRegistry = ProductAdapterRegistry(
            posParfumAdapter = PosParfumAdapter(
                posTrustedKeyProvisioningGate = posTrustedKeyProvisioningGate,
                catalogKeyProvider = catalogKeyProvider,
            ),
            laundryAdapter = LaundryAdapter(),
        ),
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        licenseRepository = licenseRepository,
        signingKeyRepository = signingKeyRepository,
        adminSecurityStateRepository = adminSecurityStateRepository,
        signingService = signingService,
        auditService = auditService,
        transactionRunner = transactionRunner,
        qrClock = qrClock,
        paymentRepository = paymentRepository,
        reauthClockEpochMs = reauthClockEpochMs,
        uuidGenerator = uuidGenerator,
    )

    suspend fun assessReadiness(
        rawQrString: String,
        verifiedPaymentId: String? = null,
    ): DomainResult<PosIssuanceReadiness> =
        when (val res = licenseCore.assessReadiness(rawQrString, verifiedPaymentId = verifiedPaymentId)) {
            is DomainResult.Failure -> res
            is DomainResult.Success -> {
                val r = res.value
                DomainResult.Success(
                    PosIssuanceReadiness(
                        isIdempotentRetry = r.isIdempotentRetry,
                        tenantDisplayName = r.tenantDisplayName,
                        deviceId = r.deviceId,
                        planCode = r.planCode,
                        subscriptionStatus = r.subscriptionStatus,
                        nextSequence = r.nextSequence,
                        signingKeyId = r.signingKeyId,
                    ),
                )
            }
        }

    suspend operator fun invoke(
        rawQrString: String,
        reauthProof: ReauthenticationProof?,
        catalogMetadata: PosCatalogMetadata? = null,
        verifiedPaymentId: String? = null,
    ): DomainResult<PosQrIssuanceResult> =
        when (
            val res = licenseCore.issueFromQr(
                LicenseIssuanceCommand(
                    rawQrString = rawQrString,
                    reauthProof = reauthProof,
                    catalogMetadata = catalogMetadata,
                    verifiedPaymentId = verifiedPaymentId,
                ),
            )
        ) {
            is DomainResult.Failure -> res
            is DomainResult.Success -> {
                val issued = res.value
                DomainResult.Success(
                    PosQrIssuanceResult(
                        payload = issued.payload,
                        canonicalPayloadBytes = issued.canonicalPayloadBytes,
                        wireResponse = issued.wireResponse,
                        signatureBase64Url = issued.signatureBase64Url,
                        licenseRecord = issued.licenseRecord,
                        issuanceRequest = issued.issuanceRequest,
                        auditEvent = issued.auditEvent,
                        isIdempotentRetry = issued.isIdempotentRetry,
                        catalogEnvelope = issued.catalogEnvelope,
                    ),
                )
            }
        }

    /**
     * Menerbitkan QR Response POS Parfum v2 (`POSQR-RES|v2|`) dengan envelope kunci katalog
     * terenkripsi (ECDH P-256 + HKDF-SHA256 + AES-256-GCM). Menolak plaintext `catalog_key_b64`.
     */
    suspend fun issueWithCatalogEnvelope(
        rawQrString: String,
        reauthProof: ReauthenticationProof?,
        envelopeParams: PosCatalogEnvelopeIssuanceParams,
        catalogMetadata: PosCatalogMetadata? = null,
        verifiedPaymentId: String? = null,
    ): DomainResult<PosQrIssuanceResult> =
        when (
            val res = licenseCore.issueFromQr(
                LicenseIssuanceCommand(
                    rawQrString = rawQrString,
                    reauthProof = reauthProof,
                    catalogMetadata = catalogMetadata,
                    verifiedPaymentId = verifiedPaymentId,
                    catalogEnvelopeParams = envelopeParams,
                ),
            )
        ) {
            is DomainResult.Failure -> res
            is DomainResult.Success -> {
                val issued = res.value
                DomainResult.Success(
                    PosQrIssuanceResult(
                        payload = issued.payload,
                        canonicalPayloadBytes = issued.canonicalPayloadBytes,
                        wireResponse = issued.wireResponse,
                        signatureBase64Url = issued.signatureBase64Url,
                        licenseRecord = issued.licenseRecord,
                        issuanceRequest = issued.issuanceRequest,
                        auditEvent = issued.auditEvent,
                        isIdempotentRetry = issued.isIdempotentRetry,
                        catalogEnvelope = issued.catalogEnvelope,
                    ),
                )
            }
        }

    /**
     * Jalur produksi POS v2: membentuk parameter envelope langsung dari request yang
     * sudah diverifikasi parser. Tidak menerima kunci atau metadata katalog dari UI.
     */
    suspend fun issueForPosV2(
        rawQrString: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<PosQrIssuanceResult> {
        val parsed = when (val outcome = multiProductQrParser.parse(rawQrString)) {
            is QrParseOutcome.Invalid -> return DomainResult.Failure(
                com.sumberbarokah.adminapp.domain.model.DomainError(
                    code = outcome.errorCode,
                    message = outcome.message,
                ),
            )
            is QrParseOutcome.Valid -> outcome.request
            else -> return DomainResult.Failure(
                com.sumberbarokah.adminapp.domain.model.DomainError(
                    code = com.sumberbarokah.adminapp.domain.model.DomainErrorCode.VALIDATION_ERROR,
                    message = "Hasil parser QR POS tidak dapat diproses.",
                ),
            )
        }
        if ((parsed.protocol != QrProtocol.POS_V2 && parsed.protocol != QrProtocol.POS_V3) ||
            parsed.deviceSigningKeyFingerprintSha256.isNullOrBlank() ||
            parsed.requestEcdhPublicKeySpkiB64.isNullOrBlank() ||
            parsed.catalogVersion.isNullOrBlank() ||
            parsed.catalogAssetSha256.isNullOrBlank()
        ) {
            return DomainResult.Failure(
                com.sumberbarokah.adminapp.domain.model.DomainError(
                    code = com.sumberbarokah.adminapp.domain.model.DomainErrorCode.VALIDATION_ERROR,
                    message = "QR Request POS v2/v3 tidak memuat metadata envelope yang lengkap.",
                ),
            )
        }
        val expectedKeyFingerprint = when (val metadata = catalogKeyProvider?.getMetadata()) {
            is DomainResult.Success -> metadata.value.fingerprintSha256
            else -> null
        }
        val params = PosCatalogEnvelopeIssuanceParams(
            recipientEcdhPublicKeySpkiB64Url = parsed.requestEcdhPublicKeySpkiB64,
            deviceSigningKeyFingerprintSha256 = parsed.deviceSigningKeyFingerprintSha256,
            catalogVersion = parsed.catalogVersion,
            catalogAssetSha256 = parsed.catalogAssetSha256,
            expectedCatalogKeyFingerprintSha256 = expectedKeyFingerprint,
        )
        return issueWithCatalogEnvelope(
            rawQrString = rawQrString,
            reauthProof = reauthProof,
            envelopeParams = params,
            catalogMetadata = null,
        )
    }

    companion object {
        const val AUDIT_ACTION_POS_QR_ISSUED = LicenseAuditActions.LICENSE_ISSUED

        private val laundryDigestAdapter = LaundryAdapter()
        private val posDigestAdapter = PosParfumAdapter(
            posTrustedKeyProvisioningGate = com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate(),
        )

        internal fun isSubscriptionEntitledAt(subscription: Subscription, nowEpochMs: Long): Boolean =
            LicenseCore.isSubscriptionEntitledAt(subscription, nowEpochMs)

        internal fun effectiveExpiry(subscription: Subscription): Long =
            LicenseCore.effectiveExpiry(subscription)

        internal fun extractEntitlementTokens(entitlements: List<PlanEntitlement>): List<String> =
            LicenseCore.extractEntitlementTokens(entitlements)

        internal fun computeRequestDigest(request: ParsedQrRequest): String =
            if (request.canonicalProductId == com.sumberbarokah.adminapp.domain.model.PlatformProductIds.POS_PARFUM) {
                posDigestAdapter.computeRequestDigest(request)
            } else {
                laundryDigestAdapter.computeRequestDigest(request)
            }

        internal fun computeChallengeDigest(challengeId: String): String =
            posDigestAdapter.computeChallengeDigest(challengeId)
    }
}

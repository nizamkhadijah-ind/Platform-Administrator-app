package com.sumberbarokah.adminapp.domain.usecase.qr

import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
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
            isIdempotentRetry == other.isIdempotentRetry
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
        return result
    }
}

/**
 * Use case penerbitan dan penandatanganan QR Response POS Parfum (`POSQR-RES|v1|`) secara atomik
 * (M7-04B / T11) yang mendelegasikan seluruh orkestrasi kelayakan, sequence monotonik,
 * idempotency/anti-replay, signing fail-closed, dan audit ke `LicenseCore` + `PosParfumAdapter`.
 */
class IssuePosQrResponseUseCase(
    multiProductQrParser: MultiProductQrParser,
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
) {
    private val licenseCore = LicenseCore(
        multiProductQrParser = multiProductQrParser,
        productAdapterRegistry = ProductAdapterRegistry(
            posParfumAdapter = PosParfumAdapter(posTrustedKeyProvisioningGate),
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
                    ),
                )
            }
        }

    companion object {
        const val AUDIT_ACTION_POS_QR_ISSUED = LicenseAuditActions.LICENSE_ISSUED

        private val digestAdapter = LaundryAdapter()

        internal fun isSubscriptionEntitledAt(subscription: Subscription, nowEpochMs: Long): Boolean =
            LicenseCore.isSubscriptionEntitledAt(subscription, nowEpochMs)

        internal fun effectiveExpiry(subscription: Subscription): Long =
            LicenseCore.effectiveExpiry(subscription)

        internal fun extractEntitlementTokens(entitlements: List<PlanEntitlement>): List<String> =
            LicenseCore.extractEntitlementTokens(entitlements)

        internal fun computeRequestDigest(request: ParsedQrRequest): String =
            digestAdapter.computeRequestDigest(request)

        internal fun computeChallengeDigest(challengeId: String): String =
            digestAdapter.computeChallengeDigest(challengeId)
    }
}

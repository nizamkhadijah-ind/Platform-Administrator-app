package com.sumberbarokah.adminapp.domain.service

import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogEnvelopeIssuanceParams
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelope
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.qr.adapter.AdapterIssuanceContext
import com.sumberbarokah.adminapp.core.qr.adapter.AdapterReconstructedWireResponse
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
import java.nio.charset.StandardCharsets
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceRegistryPolicy
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseAuditActions
import java.util.UUID

data class LicenseIssuanceCommand(
    val rawQrString: String,
    val reauthProof: ReauthenticationProof?,
    val catalogMetadata: PosCatalogMetadata? = null,
    val verifiedPaymentId: String? = null,
    val catalogEnvelopeParams: PosCatalogEnvelopeIssuanceParams? = null,
)

data class LicenseIssuanceReadiness(
    val isIdempotentRetry: Boolean,
    val productId: String,
    val tenantDisplayName: String,
    val deviceId: String,
    val planCode: String,
    val subscriptionStatus: SubscriptionStatus,
    val nextSequence: Long,
    val signingKeyId: String,
)

data class LicenseIssuanceResult(
    val productId: String,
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
        if (other !is LicenseIssuanceResult) return false
        return productId == other.productId &&
            payload == other.payload &&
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
        var result = productId.hashCode()
        result = 31 * result + payload.hashCode()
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
 * Shared License Core (T11) yang memusatkan orkestrasi penerbitan lisensi lintas adapter produk,
 * verifikasi kelayakan dalam transaksi, sequence monotonik per binding, idempotency/anti-replay,
 * delegasi signing fail-closed, snapshot entitlement immutable, dan pencatatan audit atomik.
 */
class LicenseCore(
    private val multiProductQrParser: MultiProductQrParser,
    private val productAdapterRegistry: ProductAdapterRegistry,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val licenseRepository: LicenseRepository,
    private val signingKeyRepository: SigningKeyRepository,
    private val adminSecurityStateRepository: AdminSecurityStateRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val qrClock: QrClock,
    private val paymentRepository: PaymentRepository? = null,
    private val reauthClockEpochMs: () -> Long = System::currentTimeMillis,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
) {

    /**
     * Evaluasi read-only kelayakan penerbitan sebelum administrator menekan aksi terbitkan.
     */
    suspend fun assessReadiness(
        rawQrString: String,
        verifiedPaymentId: String? = null,
    ): DomainResult<LicenseIssuanceReadiness> {
        val (parsed, adapter) = when (val resolved = parseAndResolveAdapter(rawQrString)) {
            is DomainResult.Success -> resolved.value
            is DomainResult.Failure -> return resolved
        }

        val existingCheck = when (
            val res = resolveExistingIssuanceOrCheckChallenge(adapter = adapter, parsed = parsed)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (existingCheck != null) {
            val tenantDisplay = when (
                val tRes = tenantRepository.getByProductAndTenantId(adapter.productId, parsed.tenantId)
            ) {
                is DomainResult.Success -> tRes.value?.displayName ?: existingCheck.licenseRecord.tenantId
                is DomainResult.Failure -> existingCheck.licenseRecord.tenantId
            }
            val posPayload = existingCheck.reconstructed.posPayload
                ?: return failure(
                    DomainErrorCode.ADAPTER_UNAVAILABLE,
                    "Payload response tersimpan untuk adapter ${adapter.productId} tidak tersedia.",
                )
            val subStatus = SubscriptionStatus.entries.firstOrNull {
                it.name == posPayload.subscriptionStatus
            } ?: SubscriptionStatus.ACTIVE
            return DomainResult.Success(
                LicenseIssuanceReadiness(
                    isIdempotentRetry = true,
                    productId = adapter.productId,
                    tenantDisplayName = tenantDisplay,
                    deviceId = existingCheck.device.deviceId,
                    planCode = posPayload.planCode,
                    subscriptionStatus = subStatus,
                    nextSequence = existingCheck.licenseRecord.licenseSequence,
                    signingKeyId = existingCheck.licenseRecord.keyId,
                ),
            )
        }

        val now = qrClock.nowEpochMs()
        if (now >= parsed.expiresAtEpochMs) {
            return failure(DomainErrorCode.REQUEST_EXPIRED, "QR Request telah kedaluwarsa.")
        }

        val context = when (
            val ctx = loadVerifiedContext(
                parsed = parsed,
                adapter = adapter,
                nowEpochMs = now,
                verifiedPaymentId = verifiedPaymentId,
            )
        ) {
            is DomainResult.Success -> ctx.value
            is DomainResult.Failure -> return ctx
        }

        val maxSeq = when (
            val seq = licenseRepository.getMaxSequenceForBinding(
                productId = adapter.productId,
                tenantId = context.tenant.tenantId,
                deviceIdRef = context.device.id,
            )
        ) {
            is DomainResult.Success -> seq.value
            is DomainResult.Failure -> return seq
        }
        val nextSequence = maxOf(parsed.currentSequence, maxSeq) + 1L

        return DomainResult.Success(
            LicenseIssuanceReadiness(
                isIdempotentRetry = false,
                productId = adapter.productId,
                tenantDisplayName = context.tenant.displayName,
                deviceId = context.device.deviceId,
                planCode = context.plan.planId,
                subscriptionStatus = context.subscription.status,
                nextSequence = nextSequence,
                signingKeyId = context.activeKey.keyId,
            ),
        )
    }

    /**
     * Eksekusi penerbitan lisensi atomik dalam transaksi tunggal:
     * cek ulang kelayakan -> cek idempotency/replay -> alokasi sequence -> bentuk canonical payload
     * -> sign -> simpan license_records & issuance_requests -> audit -> commit.
     * Kegagalan apa pun me-rollback seluruh mutasi DB dan tidak mengembalikan response sukses.
     */
    suspend fun issueFromQr(command: LicenseIssuanceCommand): DomainResult<LicenseIssuanceResult> {
        if (command.catalogEnvelopeParams != null && !command.catalogMetadata?.catalogKeyB64.isNullOrBlank()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Plaintext catalog_key_b64 dilarang pada jalur envelope terenkripsi P2-A/v2.",
                field = "catalogKeyB64",
            )
        }
        val (parsed, adapter, wasExpiredAtParse) = when (val resolved = parseAndResolveAdapter(command.rawQrString)) {
            is DomainResult.Success -> resolved.value
            is DomainResult.Failure -> return resolved
        }

        val reauthNow = reauthClockEpochMs()
        if (command.reauthProof == null || !command.reauthProof.isValidAt(reauthNow)) {
            if (wasExpiredAtParse) {
                return failure(
                    DomainErrorCode.REQUEST_EXPIRED,
                    "QR Request telah kedaluwarsa menurut waktu administrator.",
                )
            }
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Autentikasi ulang PIN administrator diperlukan sebelum menerbitkan lisensi.",
                field = "reauthentication",
            )
        }

        return transactionRunner.runInTransaction {
            val existingMatch = when (
                val res = resolveExistingIssuanceOrCheckChallenge(adapter = adapter, parsed = parsed)
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (existingMatch != null) {
                return@runInTransaction buildIdempotentResult(adapter = adapter, match = existingMatch)
            }

            val now = qrClock.nowEpochMs()
            if (now >= parsed.expiresAtEpochMs) {
                return@runInTransaction failure(
                    DomainErrorCode.REQUEST_EXPIRED,
                    "QR Request telah kedaluwarsa menurut waktu administrator.",
                )
            }

            val context = when (
                val ctx = loadVerifiedContext(
                    parsed = parsed,
                    adapter = adapter,
                    nowEpochMs = now,
                    verifiedPaymentId = command.verifiedPaymentId,
                )
            ) {
                is DomainResult.Success -> ctx.value
                is DomainResult.Failure -> return@runInTransaction ctx
            }

            val requestDigest = adapter.computeRequestDigest(parsed)
            val challengeDigest = adapter.computeChallengeDigest(parsed.challengeId)

            val maxRecordedSeq = when (
                val seq = licenseRepository.getMaxSequenceForBinding(
                    productId = adapter.productId,
                    tenantId = context.tenant.tenantId,
                    deviceIdRef = context.device.id,
                )
            ) {
                is DomainResult.Success -> seq.value
                is DomainResult.Failure -> return@runInTransaction seq
            }

            val nextSequence = maxOf(parsed.currentSequence, maxRecordedSeq) + 1L
            val validFrom = context.subscription.startedAt
            val validUntil = effectiveExpiry(context.subscription)
            if (validUntil < validFrom) {
                return@runInTransaction failure(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Rentang masa berlaku langganan tidak valid (valid_until < valid_from).",
                )
            }

            val responseId = uuidGenerator()
            val licenseId = uuidGenerator()
            val licenseInternalId = uuidGenerator()
            val issuanceInternalId = uuidGenerator()

            val adapterCanonical = when (
                val built = adapter.buildCanonicalResponsePayload(
                    AdapterIssuanceContext(
                        request = parsed,
                        responseId = responseId,
                        licenseId = licenseId,
                        product = context.product,
                        tenant = context.tenant,
                        device = context.device,
                        subscription = context.subscription,
                        plan = context.plan,
                        normalizedEntitlements = context.normalizedEntitlements,
                        issuedAtEpochMs = now,
                        validFromEpochMs = validFrom,
                        validUntilEpochMs = validUntil,
                        sequenceNumber = nextSequence,
                        keyId = context.activeKey.keyId,
                        catalogMetadata = command.catalogMetadata,
                        catalogEnvelopeParams = command.catalogEnvelopeParams,
                    ),
                )
            ) {
                is DomainResult.Success -> built.value
                is DomainResult.Failure -> return@runInTransaction built
            }

            val posPayload = adapterCanonical.posPayload
                ?: return@runInTransaction failure(
                    DomainErrorCode.ADAPTER_UNAVAILABLE,
                    "Payload terstruktur adapter ${adapter.productId} belum tersedia.",
                )

            val signed = when (
                val signingResult = adapter.signCanonicalResponse(
                    signingService = signingService,
                    keyId = context.activeKey.keyId,
                    keystoreAlias = context.activeKeyAlias,
                    canonicalPayloadBytes = adapterCanonical.canonicalPayloadBytes,
                )
            ) {
                is DomainResult.Success -> signingResult.value
                is DomainResult.Failure -> return@runInTransaction signingResult
            }

            val encodedWire = when (
                val encoded = adapter.encodeAndVerifyWireResponse(
                    canonicalPayloadBytes = adapterCanonical.canonicalPayloadBytes,
                    signatureBase64Url = signed.signatureBase64,
                    publicKeyPem = context.activeKey.publicKeyPem,
                )
            ) {
                is DomainResult.Success -> encoded.value
                is DomainResult.Failure -> return@runInTransaction encoded
            }

            val licenseRecord = LicenseRecord(
                id = licenseInternalId,
                licenseId = licenseId,
                productId = adapter.productId,
                tenantId = context.tenant.tenantId,
                deviceIdRef = context.device.id,
                subscriptionIdRef = context.subscription.id,
                planIdRef = context.plan.id,
                licenseSequence = nextSequence,
                status = LicenseStatus.ISSUED,
                issuedAt = now,
                validFrom = validFrom,
                validUntil = validUntil,
                entitlementSnapshotJson = adapterCanonical.entitlementSnapshotJson,
                contractVersion = adapterCanonical.contractVersion,
                schemaVersion = adapterCanonical.schemaVersion,
                keyId = context.activeKey.keyId,
                payloadDigest = adapterCanonical.payloadDigest,
                signature = encodedWire.signatureBase64Url,
                createdAt = now,
            )

            val recordLicResult = licenseRepository.recordLicense(licenseRecord)
            if (recordLicResult is DomainResult.Failure) {
                return@runInTransaction recordLicResult
            }

            val issuanceRequest = IssuanceRequest(
                id = issuanceInternalId,
                requestId = parsed.requestId,
                productId = adapter.productId,
                tenantId = context.tenant.tenantId,
                deviceId = context.device.deviceId,
                challengeDigest = challengeDigest,
                requestDigest = requestDigest,
                contractVersion = adapterCanonical.contractVersion,
                receivedAt = now,
                expiresAt = parsed.expiresAtEpochMs,
                status = IssuanceRequestStatus.ISSUED,
                rejectionCode = null,
                licenseRecordId = licenseRecord.id,
                responseDigest = encodedWire.responseDigest,
                createdAt = now,
                updatedAt = now,
            )

            val recordReqResult = licenseRepository.recordIssuanceRequest(issuanceRequest)
            if (recordReqResult is DomainResult.Failure) {
                return@runInTransaction recordReqResult
            }

            val auditMeta = LicenseAuditActions.issuanceMetadataJson(
                licenseId = licenseId,
                responseId = responseId,
                requestId = parsed.requestId,
                wireProductId = posPayload.wireProductId,
                tenantId = posPayload.tenantId,
                deviceId = posPayload.deviceId,
                planCode = posPayload.planCode,
                subscriptionStatus = posPayload.subscriptionStatus,
                sequenceNumber = nextSequence,
                keyId = posPayload.keyId,
                payloadDigest = adapterCanonical.payloadDigest,
                verifiedPaymentId = context.verifiedPaymentId,
            )

            val auditResult = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = context.activeKey.keyId,
                    action = LicenseAuditActions.LICENSE_ISSUED,
                    entityType = LicenseAuditActions.ENTITY_LICENSE_RECORD,
                    entityId = licenseRecord.id,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Penerbitan lisensi ${adapter.productId} (${posPayload.planCode}, seq=$nextSequence).",
                    metadataJson = auditMeta,
                ),
            )
            val auditEvent = when (auditResult) {
                is DomainResult.Success -> auditResult.value
                is DomainResult.Failure -> return@runInTransaction auditResult
            }

            DomainResult.Success(
                LicenseIssuanceResult(
                    productId = adapter.productId,
                    payload = posPayload,
                    canonicalPayloadBytes = adapterCanonical.canonicalPayloadBytes,
                    wireResponse = encodedWire.wireResponse,
                    signatureBase64Url = encodedWire.signatureBase64Url,
                    licenseRecord = licenseRecord,
                    issuanceRequest = issuanceRequest,
                    auditEvent = auditEvent,
                    isIdempotentRetry = false,
                    catalogEnvelope = adapterCanonical.catalogEnvelope,
                ),
            )
        }
    }

    private suspend fun resolveExistingIssuanceOrCheckChallenge(
        adapter: ProductAdapter,
        parsed: ParsedQrRequest,
    ): DomainResult<ExistingIssuanceMatch?> {
        val requestDigest = adapter.computeRequestDigest(parsed)
        val challengeDigest = adapter.computeChallengeDigest(parsed.challengeId)

        val existingReq = when (
            val existing = licenseRepository.getIssuanceRequest(adapter.productId, parsed.requestId)
        ) {
            is DomainResult.Success -> existing.value
            is DomainResult.Failure -> return existing
        }

        if (existingReq != null) {
            if (existingReq.productId != adapter.productId ||
                existingReq.requestId != parsed.requestId ||
                existingReq.requestDigest != requestDigest ||
                existingReq.challengeDigest != challengeDigest ||
                existingReq.tenantId != parsed.tenantId ||
                existingReq.deviceId != parsed.deviceId
            ) {
                return failure(
                    DomainErrorCode.REPLAY_DETECTED,
                    "Replay atau konflik request_id terdeteksi untuk ${parsed.requestId}.",
                )
            }
            if (existingReq.status != IssuanceRequestStatus.ISSUED || existingReq.licenseRecordId == null) {
                return failure(
                    DomainErrorCode.REPLAY_DETECTED,
                    "request_id ${parsed.requestId} sudah tercatat dengan status ${existingReq.status.name}.",
                )
            }

            val existingLicense = when (val res = licenseRepository.getLicenseById(existingReq.licenseRecordId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            } ?: return failure(DomainErrorCode.NOT_FOUND, "Record lisensi idempotent tidak ditemukan.")

            if (existingLicense.productId != adapter.productId ||
                existingLicense.tenantId != parsed.tenantId ||
                existingLicense.tenantId != existingReq.tenantId
            ) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Binding produk atau tenant pada record lisensi tidak cocok dengan request retry.",
                    field = "tenantId",
                )
            }

            val device = when (val dRes = deviceRepository.getById(existingLicense.deviceIdRef)) {
                is DomainResult.Success -> dRes.value
                is DomainResult.Failure -> return dRes
            } ?: return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Perangkat pada record lisensi idempotent tidak ditemukan.",
                field = "deviceId",
            )

            if (device.productId != adapter.productId ||
                device.tenantId != parsed.tenantId ||
                device.deviceId != parsed.deviceId ||
                device.deviceId != existingReq.deviceId
            ) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Binding device_id pada record lisensi tidak cocok dengan request retry.",
                    field = "deviceId",
                )
            }

            if (existingLicense.status != LicenseStatus.ISSUED && existingLicense.status != LicenseStatus.ACTIVE) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Lisensi berstatus ${existingLicense.status.name} tidak dapat dikembalikan sebagai lisensi aktif pada retry.",
                    field = "status",
                )
            }

            val product = when (val pRes = productRepository.getByProductId(adapter.productId)) {
                is DomainResult.Success -> pRes.value
                is DomainResult.Failure -> return pRes
            } ?: return failure(
                DomainErrorCode.NOT_FOUND,
                "Produk ${adapter.productId} belum terdaftar.",
                field = "productId",
            )
            val productUsable = ProductValidator.validateUsableForQrIssuance(product)
            if (productUsable is DomainResult.Failure) return productUsable

            val signingKey = when (val kRes = signingKeyRepository.getByKeyId(existingLicense.keyId)) {
                is DomainResult.Success -> kRes.value
                is DomainResult.Failure -> return kRes
            } ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Metadata signing key ${existingLicense.keyId} tidak ditemukan.",
                field = "keyId",
            )
            val trustedGate = adapter.verifyTrustedKeyProvisioning(signingKey)
            if (trustedGate is DomainResult.Failure) return trustedGate

            val reconstructed = when (
                val rec = adapter.reconstructWireResponseFromStoredLicense(
                    request = parsed,
                    licenseRecord = existingLicense,
                    deviceId = device.deviceId,
                )
            ) {
                is DomainResult.Success -> rec.value
                is DomainResult.Failure -> return rec
            }

            val reconstructedWireDigest = PosQrSignatureVerifier.sha256Hex(
                reconstructed.wireResponse.toByteArray(StandardCharsets.UTF_8),
            )
            if (existingReq.responseDigest != null && existingReq.responseDigest != reconstructedWireDigest) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Digest response tersimpan tidak cocok dengan payload lisensi untuk retry idempotent.",
                )
            }

            return DomainResult.Success(
                ExistingIssuanceMatch(
                    issuanceRequest = existingReq,
                    licenseRecord = existingLicense,
                    device = device,
                    reconstructed = reconstructed,
                ),
            )
        }

        val existingChallenge = when (
            val chal = licenseRepository.getIssuanceRequestByChallengeDigest(adapter.productId, challengeDigest)
        ) {
            is DomainResult.Success -> chal.value
            is DomainResult.Failure -> return chal
        }
        if (existingChallenge != null && existingChallenge.requestId != parsed.requestId) {
            return failure(
                DomainErrorCode.REPLAY_DETECTED,
                "Challenge QR sudah pernah digunakan pada request_id lain (replay terdeteksi).",
            )
        }

        return DomainResult.Success(null)
    }

    private fun buildIdempotentResult(
        adapter: ProductAdapter,
        match: ExistingIssuanceMatch,
    ): DomainResult<LicenseIssuanceResult> {
        val posPayload = match.reconstructed.posPayload
            ?: return failure(
                DomainErrorCode.ADAPTER_UNAVAILABLE,
                "Payload response tersimpan untuk adapter ${adapter.productId} tidak tersedia.",
            )

        return DomainResult.Success(
            LicenseIssuanceResult(
                productId = adapter.productId,
                payload = posPayload,
                canonicalPayloadBytes = match.reconstructed.canonicalPayloadBytes,
                wireResponse = match.reconstructed.wireResponse,
                signatureBase64Url = match.reconstructed.signatureBase64Url,
                licenseRecord = match.licenseRecord,
                issuanceRequest = match.issuanceRequest,
                auditEvent = null,
                isIdempotentRetry = true,
                catalogEnvelope = match.reconstructed.catalogEnvelope,
            ),
        )
    }

    private data class ResolvedQrRequest(
        val parsed: ParsedQrRequest,
        val adapter: ProductAdapter,
        val wasExpiredAtParse: Boolean,
    )

    private fun parseAndResolveAdapter(rawQrString: String): DomainResult<ResolvedQrRequest> {
        var wasExpiredAtParse = false
        val parsed = when (val outcome = multiProductQrParser.parse(rawQrString)) {
            is QrParseOutcome.Invalid -> {
                val reparsedExpiredPos = if (
                    outcome.status == QrValidationStatus.EXPIRED &&
                    outcome.errorCode == DomainErrorCode.REQUEST_EXPIRED &&
                    outcome.safeSummary?.protocol == QrProtocol.POS_LEGACY_V1
                ) {
                    parseExpiredPosStructurally(rawQrString)
                } else {
                    null
                }
                if (reparsedExpiredPos != null) {
                    wasExpiredAtParse = true
                    reparsedExpiredPos
                } else {
                    return DomainResult.Failure(
                        DomainError(
                            code = outcome.errorCode,
                            message = outcome.message,
                        ),
                    )
                }
            }
            is QrParseOutcome.Valid -> outcome.request
        }
        val adapter = when (val resolved = productAdapterRegistry.resolveForRequest(parsed)) {
            is DomainResult.Success -> resolved.value
            is DomainResult.Failure -> return resolved
        }
        return DomainResult.Success(ResolvedQrRequest(parsed, adapter, wasExpiredAtParse))
    }

    private fun parseExpiredPosStructurally(rawQrString: String): ParsedQrRequest? =
        when (val reparsed = PosLegacyQrParser(QrClock { Long.MIN_VALUE }).parse(rawQrString)) {
            is QrParseOutcome.Valid -> reparsed.request
            is QrParseOutcome.Invalid -> null
        }

    private suspend fun loadVerifiedContext(
        parsed: ParsedQrRequest,
        adapter: ProductAdapter,
        nowEpochMs: Long,
        verifiedPaymentId: String?,
    ): DomainResult<VerifiedIssuanceContext> {
        val product = when (val res = productRepository.getByProductId(adapter.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.NOT_FOUND,
            "Produk ${adapter.productId} belum terdaftar.",
            field = "productId",
        )

        val productUsable = ProductValidator.validateUsableForQrIssuance(product)
        if (productUsable is DomainResult.Failure) return productUsable

        val adminState = when (val res = adminSecurityStateRepository.getSingleton()) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.SIGNING_UNAVAILABLE,
            "Bootstrap administrator belum diselesaikan.",
            field = "keyId",
        )

        if (adminState.administratorDeviceStatus != AdministratorDeviceStatus.ACTIVE) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Status keamanan perangkat administrator (${adminState.administratorDeviceStatus.name}) tidak aktif.",
                field = "keyId",
            )
        }

        val activeKeyId = adminState.activeSigningKeyId
            ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Belum ada Administrator Signing Key aktif.",
                field = "keyId",
            )

        val activeKey = when (val res = signingKeyRepository.getByKeyId(activeKeyId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.SIGNING_UNAVAILABLE,
            "Metadata signing key $activeKeyId tidak ditemukan.",
            field = "keyId",
        )

        if (activeKey.keyRole != SigningKeyRole.ADMIN_SIGNING || activeKey.status != SigningKeyStatus.ACTIVE) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Signing key $activeKeyId tidak berstatus ACTIVE untuk ADMIN_SIGNING.",
                field = "keyId",
            )
        }

        val alias = activeKey.keystoreAlias
            ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Alias Android Keystore untuk key $activeKeyId tidak tersedia.",
                field = "keyId",
            )

        if (!signingService.isKeyAvailable(alias)) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Private key untuk alias $alias tidak tersedia di Android Keystore perangkat ini.",
                field = "keyId",
            )
        }

        val trustedGate = adapter.verifyTrustedKeyProvisioning(activeKey)
        if (trustedGate is DomainResult.Failure) return trustedGate

        val tenant = when (val res = tenantRepository.getByProductAndTenantId(adapter.productId, parsed.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.BINDING_MISMATCH,
            "Tenant dengan tenant_id ${parsed.tenantId} tidak terdaftar pada produk ${adapter.productId}.",
            field = "tenantId",
        )

        if (tenant.productId != adapter.productId || tenant.tenantId != parsed.tenantId) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Binding tenant_id/product_id tidak cocok.",
                field = "tenantId",
            )
        }

        if (tenant.status != TenantStatus.ACTIVE) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Tenant berstatus ${tenant.status.name}; penerbitan lisensi diblokir.",
                field = "tenantStatus",
            )
        }

        val bindingCheck = adapter.validateProductBinding(product, tenant)
        if (bindingCheck is DomainResult.Failure) return bindingCheck

        val device = when (
            val res = deviceRepository.getByBindingTuple(
                productId = adapter.productId,
                tenantId = tenant.tenantId,
                deviceId = parsed.deviceId,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            "Perangkat ${parsed.deviceId} belum terdaftar pada tenant tersebut.",
            field = "deviceId",
        )

        if (device.productId != adapter.productId ||
            device.tenantId != tenant.tenantId ||
            device.deviceId != parsed.deviceId
        ) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Binding perangkat tidak cocok dengan tenant/produk.",
                field = "deviceId",
            )
        }

        if (device.status != DeviceStatus.ACTIVE) {
            return failure(
                DomainErrorCode.DEVICE_NOT_AUTHORIZED,
                "Perangkat ${device.deviceId} berstatus ${device.status.name} (wajib ACTIVE sebelum penerbitan QR Response).",
                field = "deviceStatus",
            )
        }

        if (parsed.deviceFingerprint.isBlank()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "device_fingerprint QR Request wajib diisi.",
                field = "deviceFingerprint",
            )
        }

        val subscriptions = when (
            val res = subscriptionRepository.getByProductAndTenant(adapter.productId, tenant.tenantId)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val activeSub = subscriptions
            .filter { sub ->
                sub.productId == adapter.productId &&
                    sub.tenantId == tenant.tenantId &&
                    sub.status in ELIGIBLE_SUBSCRIPTION_STATUSES &&
                    isSubscriptionEntitledAt(sub, nowEpochMs)
            }
            .maxByOrNull { effectiveExpiry(it) }
            ?: return failure(
                DomainErrorCode.SUBSCRIPTION_INACTIVE,
                "Tenant ${tenant.displayName} tidak memiliki langganan aktif yang berhak saat ini.",
                field = "subscription",
            )

        val plan = when (val res = planRepository.getById(activeSub.planIdRef)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.NOT_FOUND,
            "Paket langganan (${activeSub.planIdRef}) tidak ditemukan.",
            field = "planIdRef",
        )

        if (plan.productId != adapter.productId) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Paket ${plan.planId} tidak terikat pada produk ${adapter.productId}.",
                field = "planIdRef",
            )
        }

        val rawEntitlements = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val activeDevicesCount = when (
            val countRes = deviceRepository.countActiveByBinding(adapter.productId, tenant.tenantId)
        ) {
            is DomainResult.Success -> countRes.value
            is DomainResult.Failure -> return countRes
        }
        val maxDevices = resolveMaxDevices(plan, rawEntitlements)
            ?: return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Batas max_devices belum dikonfigurasi pada paket '${plan.planId}' maupun entitlement (fail-closed).",
                field = "maxDevices",
            )
        if (activeDevicesCount > maxDevices) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Jumlah perangkat aktif ($activeDevicesCount) melebihi batas max_devices ($maxDevices).",
                field = "maxDevices",
            )
        }

        val verifiedRef = when (
            val paymentCheck = verifyPaymentEligibility(
                subscription = activeSub,
                product = product,
                tenant = tenant,
                explicitPaymentId = verifiedPaymentId,
            )
        ) {
            is DomainResult.Success -> paymentCheck.value
            is DomainResult.Failure -> return paymentCheck
        }

        val normalizedEntitlements = extractEntitlementTokens(rawEntitlements)

        return DomainResult.Success(
            VerifiedIssuanceContext(
                product = product,
                tenant = tenant,
                device = device,
                subscription = activeSub,
                plan = plan,
                normalizedEntitlements = normalizedEntitlements,
                activeKey = activeKey,
                activeKeyAlias = alias,
                verifiedPaymentId = verifiedRef,
            ),
        )
    }

    private suspend fun verifyPaymentEligibility(
        subscription: Subscription,
        product: Product,
        tenant: Tenant,
        explicitPaymentId: String?,
    ): DomainResult<String?> {
        val trimmedExplicit = explicitPaymentId?.trim()?.takeIf { it.isNotEmpty() }
        val repo = paymentRepository

        if (trimmedExplicit != null) {
            if (repo == null) {
                return failure(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Verifikator pembayaran tidak tersedia untuk memeriksa pembayaran '$trimmedExplicit'.",
                    field = "verifiedPaymentId",
                )
            }
            val payment = when (val byBusiness = repo.getByPaymentId(trimmedExplicit)) {
                is DomainResult.Success -> byBusiness.value
                    ?: when (val byInternal = repo.getById(trimmedExplicit)) {
                        is DomainResult.Success -> byInternal.value
                        is DomainResult.Failure -> return byInternal
                    }
                is DomainResult.Failure -> return byBusiness
            } ?: return failure(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Pembayaran '$trimmedExplicit' tidak ditemukan atau belum diverifikasi.",
                field = "verifiedPaymentId",
            )
            if (payment.productId != product.productId || payment.tenantId != tenant.tenantId) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Pembayaran '${payment.paymentId}' tidak cocok dengan produk atau tenant.",
                    field = "verifiedPaymentId",
                )
            }
            if (payment.status != PaymentStatus.VERIFIED) {
                return failure(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Pembayaran '${payment.paymentId}' berstatus ${payment.status.name}; lisensi berbayar wajib VERIFIED.",
                    field = "verifiedPaymentId",
                )
            }
            val paymentAllocations = when (val allocRes = repo.getAllocationsByPayment(payment.id)) {
                is DomainResult.Success -> allocRes.value
                is DomainResult.Failure -> return allocRes
            }
            if (paymentAllocations.isNotEmpty()) {
                val matchesTarget = paymentAllocations.any { alloc ->
                    alloc.targetType == PaymentAllocationTargetType.SUBSCRIPTION &&
                        alloc.targetId == subscription.id &&
                        alloc.allocatedAmount > 0L
                }
                if (!matchesTarget) {
                    return failure(
                        DomainErrorCode.BINDING_MISMATCH,
                        "Pembayaran '${payment.paymentId}' dialokasikan ke target lain, bukan subscription ${subscription.subscriptionId}.",
                        field = "verifiedPaymentId",
                    )
                }
            }
            val subAllocations = when (
                val subAllocRes = repo.getAllocationsByTarget(PaymentAllocationTargetType.SUBSCRIPTION, subscription.id)
            ) {
                is DomainResult.Success -> subAllocRes.value
                is DomainResult.Failure -> return subAllocRes
            }
            if (subAllocations.isNotEmpty() && subAllocations.none { it.paymentIdRef == payment.id }) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Pembayaran '${payment.paymentId}' tidak cocok dengan alokasi pada subscription ${subscription.subscriptionId}.",
                    field = "verifiedPaymentId",
                )
            }
            return DomainResult.Success(payment.paymentId)
        }

        if (subscription.source != SubscriptionSource.MANUAL_PAYMENT) {
            return DomainResult.Success(null)
        }

        if (repo == null) {
            return failure(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Repository pembayaran tidak tersedia untuk memverifikasi subscription berbayar manual.",
                field = "verifiedPaymentId",
            )
        }

        val allocations = when (
            val res = repo.getAllocationsByTarget(PaymentAllocationTargetType.SUBSCRIPTION, subscription.id)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (allocations.isEmpty()) {
            return failure(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Subscription berbayar manual belum memiliki alokasi pembayaran berstatus VERIFIED.",
                field = "verifiedPaymentId",
            )
        }

        var lastVerifiedPaymentId: String? = null
        for (alloc in allocations) {
            if (alloc.targetType != PaymentAllocationTargetType.SUBSCRIPTION ||
                alloc.targetId != subscription.id ||
                alloc.allocatedAmount <= 0L
            ) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Alokasi pembayaran tidak cocok dengan target subscription ${subscription.subscriptionId}.",
                    field = "targetId",
                )
            }
            val payment = when (val pRes = repo.getById(alloc.paymentIdRef)) {
                is DomainResult.Success -> pRes.value
                is DomainResult.Failure -> return pRes
            } ?: return failure(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Pembayaran yang dialokasikan ke subscription tidak ditemukan.",
                field = "paymentIdRef",
            )
            if (payment.productId != product.productId || payment.tenantId != tenant.tenantId) {
                return failure(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Pembayaran alokasi '${payment.paymentId}' tidak cocok dengan produk/tenant.",
                    field = "paymentIdRef",
                )
            }
            if (payment.status != PaymentStatus.VERIFIED) {
                return failure(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Pembayaran '${payment.paymentId}' berstatus ${payment.status.name}; wajib VERIFIED.",
                    field = "status",
                )
            }
            lastVerifiedPaymentId = payment.paymentId
        }
        return DomainResult.Success(lastVerifiedPaymentId)
    }

    private fun resolveMaxDevices(plan: Plan, entitlements: List<PlanEntitlement>): Int? {
        plan.maxDevices?.let { return if (it > 0) it else null }
        val entitlementVal = entitlements
            .firstOrNull { it.entitlementKey.equals(DeviceRegistryPolicy.ENTITLEMENT_KEY_MAX_DEVICES, ignoreCase = true) }
            ?.entitlementValue
            ?.trim()
            ?.toIntOrNull()
        return entitlementVal?.takeIf { it > 0 }
    }

    private data class ExistingIssuanceMatch(
        val issuanceRequest: IssuanceRequest,
        val licenseRecord: LicenseRecord,
        val device: Device,
        val reconstructed: AdapterReconstructedWireResponse,
    )

    private data class VerifiedIssuanceContext(
        val product: Product,
        val tenant: Tenant,
        val device: Device,
        val subscription: Subscription,
        val plan: Plan,
        val normalizedEntitlements: List<String>,
        val activeKey: SigningKey,
        val activeKeyAlias: String,
        val verifiedPaymentId: String?,
    )

    companion object {
        private val ELIGIBLE_SUBSCRIPTION_STATUSES = setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.TRIAL,
            SubscriptionStatus.GRACE,
        )

        fun isSubscriptionEntitledAt(subscription: Subscription, nowEpochMs: Long): Boolean =
            when (subscription.status) {
                SubscriptionStatus.GRACE -> (subscription.graceUntil ?: subscription.validUntil) >= nowEpochMs
                SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> subscription.validUntil >= nowEpochMs
                else -> false
            }

        fun effectiveExpiry(subscription: Subscription): Long =
            if (subscription.status == SubscriptionStatus.GRACE) {
                subscription.graceUntil ?: subscription.validUntil
            } else {
                subscription.validUntil
            }

        fun extractEntitlementTokens(entitlements: List<PlanEntitlement>): List<String> {
            val rawTokens = entitlements.mapNotNull { item ->
                val key = item.entitlementKey.trim()
                val value = item.entitlementValue.trim()
                if (key.isEmpty()) return@mapNotNull null
                when {
                    value.equals("false", ignoreCase = true) ||
                        value.equals("0", ignoreCase = true) ||
                        value.equals("disabled", ignoreCase = true) -> null
                    value.isEmpty() ||
                        value.equals("true", ignoreCase = true) ||
                        value.equals("1", ignoreCase = true) ||
                        value.equals("enabled", ignoreCase = true) ||
                        value.equals(key, ignoreCase = true) -> key
                    else -> "$key:$value"
                }
            }
            return PosQrResponseCodec.normalizeEntitlements(rawTokens)
        }

        private fun failure(
            code: DomainErrorCode,
            message: String,
            field: String? = null,
        ): DomainResult.Failure = DomainResult.Failure(DomainError(code = code, message = message, field = field))
    }
}

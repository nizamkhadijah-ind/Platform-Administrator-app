package com.sumberbarokah.adminapp.domain.usecase.qr

import com.sumberbarokah.adminapp.core.qr.DecodedPosQrResponse
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import java.nio.charset.StandardCharsets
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
 * (M7-04B) sesuai kontrak `nizamkhadijah-ind/Pos-parfum-refil`.
 *
 * Seluruh gerbang keamanan bersifat fail-closed:
 * 1. Menolak protokol selain `POSQR-REQ|v1|` (`LAUNDRY_MANAGEMENT` diblokir `ADAPTER_UNAVAILABLE`).
 * 2. Memvalidasi produk `POS_PARFUM` aktif dan adapter `IntegrationStatus.ENABLED`.
 * 3. Memvalidasi active `ADMIN_SIGNING` key di `signing_keys`, Keystore perangkat, dan
 *    `PosTrustedKeyProvisioningGate`.
 * 4. Memvalidasi autentikasi ulang PIN administrator (`ReauthenticationProof`).
 * 5. Menjamin idempotency + anti-replay pada `issuance_requests` dalam transaksi tunggal Room.
 * 6. Menandatangani `canonicalResponseBytes` UTF-8 memakai `SHA256withECDSA` DER tanpa menyentuh
 *    private key bytes, lalu mem-commit `license_records`, `issuance_requests`, dan `audit_events`.
 */
class IssuePosQrResponseUseCase(
    private val multiProductQrParser: MultiProductQrParser,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val licenseRepository: LicenseRepository,
    private val signingKeyRepository: SigningKeyRepository,
    private val adminSecurityStateRepository: AdminSecurityStateRepository,
    private val signingService: SigningService,
    private val posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val qrClock: QrClock,
    private val reauthClockEpochMs: () -> Long = System::currentTimeMillis,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
) {

    /**
     * Evaluasi read-only (tanpa mutasi DB dan tanpa signing) untuk menampilkan status kelayakan
     * penerbitan POS secara jujur di UI.
     */
    suspend fun assessReadiness(rawQrString: String): DomainResult<PosIssuanceReadiness> {
        val parsed = when (val outcome = parseAndCheckPosProtocol(rawQrString)) {
            is DomainResult.Success -> outcome.value
            is DomainResult.Failure -> return outcome
        }

        val now = qrClock.nowEpochMs()
        if (now >= parsed.expiresAtEpochMs) {
            return failure(DomainErrorCode.REQUEST_EXPIRED, "QR Request POS telah kedaluwarsa.")
        }

        val context = when (val ctx = loadVerifiedContext(parsed, now)) {
            is DomainResult.Success -> ctx.value
            is DomainResult.Failure -> return ctx
        }

        val existingReq = when (val existing = licenseRepository.getIssuanceRequest(PlatformProductIds.POS_PARFUM, parsed.requestId)) {
            is DomainResult.Success -> existing.value
            is DomainResult.Failure -> return existing
        }
        if (existingReq != null) {
            val digest = computeRequestDigest(parsed)
            if (existingReq.requestDigest != digest ||
                existingReq.challengeDigest != computeChallengeDigest(parsed.challengeId) ||
                existingReq.tenantId != parsed.tenantId ||
                existingReq.deviceId != parsed.deviceId
            ) {
                return failure(
                    DomainErrorCode.REPLAY_DETECTED,
                    "request_id ${parsed.requestId} sudah pernah tercatat dengan payload berbeda (replay terdeteksi).",
                )
            }
            if (existingReq.status == IssuanceRequestStatus.ISSUED && existingReq.licenseRecordId != null) {
                val existingLicense = when (val lic = licenseRepository.getLicenseById(existingReq.licenseRecordId)) {
                    is DomainResult.Success -> lic.value
                    is DomainResult.Failure -> return lic
                }
                if (existingLicense != null) {
                    return DomainResult.Success(
                        PosIssuanceReadiness(
                            isIdempotentRetry = true,
                            tenantDisplayName = context.tenant.displayName,
                            deviceId = context.device.deviceId,
                            planCode = context.plan.planId,
                            subscriptionStatus = context.subscription.status,
                            nextSequence = existingLicense.licenseSequence,
                            signingKeyId = existingLicense.keyId,
                        ),
                    )
                }
            }
            return failure(
                DomainErrorCode.REPLAY_DETECTED,
                "request_id ${parsed.requestId} sudah pernah diproses sebelumnya.",
            )
        }

        val maxSeq = when (
            val seq = licenseRepository.getMaxSequenceForBinding(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = context.tenant.tenantId,
                deviceIdRef = context.device.id,
            )
        ) {
            is DomainResult.Success -> seq.value
            is DomainResult.Failure -> return seq
        }
        val nextSequence = maxOf(parsed.currentSequence, maxSeq) + 1L

        return DomainResult.Success(
            PosIssuanceReadiness(
                isIdempotentRetry = false,
                tenantDisplayName = context.tenant.displayName,
                deviceId = context.device.deviceId,
                planCode = context.plan.planId,
                subscriptionStatus = context.subscription.status,
                nextSequence = nextSequence,
                signingKeyId = context.activeKey.keyId,
            ),
        )
    }

    suspend operator fun invoke(
        rawQrString: String,
        reauthProof: ReauthenticationProof?,
        catalogMetadata: PosCatalogMetadata? = null,
    ): DomainResult<PosQrIssuanceResult> {
        val parsed = when (val outcome = parseAndCheckPosProtocol(rawQrString)) {
            is DomainResult.Success -> outcome.value
            is DomainResult.Failure -> return outcome
        }

        val reauthNow = reauthClockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(reauthNow)) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Autentikasi ulang PIN administrator diperlukan sebelum menerbitkan QR Response POS.",
                field = "reauthentication",
            )
        }

        return transactionRunner.runInTransaction {
            val now = qrClock.nowEpochMs()
            if (now >= parsed.expiresAtEpochMs) {
                return@runInTransaction failure(
                    DomainErrorCode.REQUEST_EXPIRED,
                    "QR Request POS telah kedaluwarsa menurut waktu administrator.",
                )
            }

            val context = when (val ctx = loadVerifiedContext(parsed, now)) {
                is DomainResult.Success -> ctx.value
                is DomainResult.Failure -> return@runInTransaction ctx
            }

            val requestDigest = computeRequestDigest(parsed)
            val challengeDigest = computeChallengeDigest(parsed.challengeId)

            val existingReq = when (
                val existing = licenseRepository.getIssuanceRequest(PlatformProductIds.POS_PARFUM, parsed.requestId)
            ) {
                is DomainResult.Success -> existing.value
                is DomainResult.Failure -> return@runInTransaction existing
            }

            if (existingReq != null) {
                if (existingReq.requestDigest != requestDigest ||
                    existingReq.challengeDigest != challengeDigest ||
                    existingReq.tenantId != parsed.tenantId ||
                    existingReq.deviceId != parsed.deviceId
                ) {
                    return@runInTransaction failure(
                        DomainErrorCode.REPLAY_DETECTED,
                        "Replay atau konflik request_id terdeteksi untuk ${parsed.requestId}.",
                    )
                }
                if (existingReq.status != IssuanceRequestStatus.ISSUED || existingReq.licenseRecordId == null) {
                    return@runInTransaction failure(
                        DomainErrorCode.REPLAY_DETECTED,
                        "request_id ${parsed.requestId} sudah tercatat dengan status ${existingReq.status.name}.",
                    )
                }
                return@runInTransaction rebuildIdempotentResult(
                    parsed = parsed,
                    existingReq = existingReq,
                    context = context,
                )
            }

            val maxRecordedSeq = when (
                val seq = licenseRepository.getMaxSequenceForBinding(
                    productId = PlatformProductIds.POS_PARFUM,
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

            val payload = PosQrResponsePayload(
                schemaVersion = PosQrResponseCodec.SCHEMA_VERSION,
                responseId = responseId,
                requestId = parsed.requestId,
                challengeId = parsed.challengeId,
                wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
                // Kontrak wajib: selalu gunakan tenant_id POS asli, jangan centralBusinessId (tenants.id).
                tenantId = context.tenant.tenantId,
                deviceId = context.device.deviceId,
                licenseId = licenseId,
                planCode = context.plan.planId,
                subscriptionStatus = context.subscription.status.name,
                entitlements = context.normalizedEntitlements,
                issuedAtEpochMs = now,
                validFromEpochMs = validFrom,
                validUntilEpochMs = validUntil,
                sequenceNumber = nextSequence,
                keyId = context.activeKey.keyId,
                catalogVersion = catalogMetadata?.catalogVersion?.trim()?.takeIf { it.isNotEmpty() },
                catalogAssetSha256 = catalogMetadata?.catalogAssetSha256?.trim()?.takeIf { it.isNotEmpty() },
                catalogKeyB64 = catalogMetadata?.catalogKeyB64?.trim()?.takeIf { it.isNotEmpty() },
            )

            val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
            val payloadDigest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)

            val signingResult = signingService.signPosCanonicalResponse(
                keyId = context.activeKey.keyId,
                keystoreAlias = context.activeKeyAlias,
                canonicalPayload = canonicalBytes,
            )
            val signed = when (signingResult) {
                is DomainResult.Success -> signingResult.value
                is DomainResult.Failure -> return@runInTransaction signingResult
            }

            val wireResponse = try {
                PosQrResponseCodec.encodeWireFromBase64UrlSignature(
                    canonicalPayloadBytes = canonicalBytes,
                    signatureBase64Url = signed.signatureBase64,
                )
            } catch (_: Throwable) {
                return@runInTransaction failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Signature ECDSA P-256 tidak memenuhi format DER Base64URL yang valid.",
                )
            }

            val decodedVerify = PosQrResponseCodec.decodeWire(wireResponse)
            if (decodedVerify !is PosQrResponseDecodeOutcome.Valid) {
                return@runInTransaction failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Verifikasi struktur POSQR-RES gagal setelah penandatanganan.",
                )
            }

            val publicKeyPem = context.activeKey.publicKeyPem
            if (!publicKeyPem.isNullOrBlank()) {
                val signatureOk = PosQrSignatureVerifier.verifyDecodedResponse(decodedVerify.decoded, publicKeyPem)
                if (!signatureOk) {
                    return@runInTransaction failure(
                        DomainErrorCode.SIGNING_UNAVAILABLE,
                        "Verifikasi signature ECDSA P-256 terhadap public key X.509 SPKI aktif gagal.",
                    )
                }
            }

            val snapshotJson = SnapshotJsonCodec.encode(
                responseId = responseId,
                planCode = payload.planCode,
                subscriptionStatus = payload.subscriptionStatus,
                entitlements = payload.entitlements,
                catalogVersion = payload.catalogVersion,
                catalogAssetSha256 = payload.catalogAssetSha256,
                catalogKeyB64 = payload.catalogKeyB64,
            )

            val licenseRecord = LicenseRecord(
                id = licenseInternalId,
                licenseId = licenseId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = context.tenant.tenantId,
                deviceIdRef = context.device.id,
                subscriptionIdRef = context.subscription.id,
                planIdRef = context.plan.id,
                licenseSequence = nextSequence,
                status = LicenseStatus.ISSUED,
                issuedAt = now,
                validFrom = validFrom,
                validUntil = validUntil,
                entitlementSnapshotJson = snapshotJson,
                contractVersion = PosQrResponseCodec.SCHEMA_VERSION,
                schemaVersion = 1,
                keyId = context.activeKey.keyId,
                payloadDigest = payloadDigest,
                signature = signed.signatureBase64,
                createdAt = now,
            )

            val recordLicResult = licenseRepository.recordLicense(licenseRecord)
            if (recordLicResult is DomainResult.Failure) {
                return@runInTransaction recordLicResult
            }

            val responseDigest = PosQrSignatureVerifier.sha256Hex(wireResponse.toByteArray(StandardCharsets.UTF_8))
            val issuanceRequest = IssuanceRequest(
                id = issuanceInternalId,
                requestId = parsed.requestId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = context.tenant.tenantId,
                deviceId = context.device.deviceId,
                challengeDigest = challengeDigest,
                requestDigest = requestDigest,
                contractVersion = PosQrResponseCodec.SCHEMA_VERSION,
                receivedAt = now,
                expiresAt = parsed.expiresAtEpochMs,
                status = IssuanceRequestStatus.ISSUED,
                rejectionCode = null,
                licenseRecordId = licenseRecord.id,
                responseDigest = responseDigest,
                createdAt = now,
                updatedAt = now,
            )

            val recordReqResult = licenseRepository.recordIssuanceRequest(issuanceRequest)
            if (recordReqResult is DomainResult.Failure) {
                return@runInTransaction recordReqResult
            }

            val auditMeta = AuditSafeJsonCodec.buildIssuanceAuditMetadata(
                licenseId = licenseId,
                responseId = responseId,
                requestId = parsed.requestId,
                wireProductId = payload.wireProductId,
                tenantId = payload.tenantId,
                deviceId = payload.deviceId,
                planCode = payload.planCode,
                subscriptionStatus = payload.subscriptionStatus,
                sequenceNumber = nextSequence,
                keyId = payload.keyId,
                payloadDigest = payloadDigest,
            )
            val auditResult = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = context.activeKey.keyId,
                    action = AUDIT_ACTION_POS_QR_ISSUED,
                    entityType = "license_record",
                    entityId = licenseRecord.id,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Penerbitan QR Response POS (${payload.planCode}, seq=$nextSequence).",
                    metadataJson = auditMeta,
                ),
            )
            val auditEvent = when (auditResult) {
                is DomainResult.Success -> auditResult.value
                is DomainResult.Failure -> return@runInTransaction auditResult
            }

            DomainResult.Success(
                PosQrIssuanceResult(
                    payload = payload,
                    canonicalPayloadBytes = canonicalBytes,
                    wireResponse = wireResponse,
                    signatureBase64Url = signed.signatureBase64,
                    licenseRecord = licenseRecord,
                    issuanceRequest = issuanceRequest,
                    auditEvent = auditEvent,
                    isIdempotentRetry = false,
                ),
            )
        }
    }

    private suspend fun rebuildIdempotentResult(
        parsed: ParsedQrRequest,
        existingReq: IssuanceRequest,
        context: VerifiedIssuanceContext,
    ): DomainResult<PosQrIssuanceResult> {
        val existingLicenseId = existingReq.licenseRecordId
            ?: return failure(DomainErrorCode.CONFLICT, "Catatan lisensi untuk request idempotent tidak ditemukan.")
        val existingLicense = when (val res = licenseRepository.getLicenseById(existingLicenseId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(DomainErrorCode.NOT_FOUND, "Record lisensi idempotent tidak ditemukan.")

        val snapshot = SnapshotJsonCodec.decode(existingLicense.entitlementSnapshotJson)
            ?: return failure(DomainErrorCode.STORAGE_FAILURE, "Snapshot entitlement lisensi tersimpan rusak.")

        val payload = PosQrResponsePayload(
            schemaVersion = PosQrResponseCodec.SCHEMA_VERSION,
            responseId = snapshot.responseId,
            requestId = parsed.requestId,
            challengeId = parsed.challengeId,
            wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = existingLicense.tenantId,
            deviceId = context.device.deviceId,
            licenseId = existingLicense.licenseId,
            planCode = snapshot.planCode,
            subscriptionStatus = snapshot.subscriptionStatus,
            entitlements = snapshot.entitlements,
            issuedAtEpochMs = existingLicense.issuedAt,
            validFromEpochMs = existingLicense.validFrom,
            validUntilEpochMs = existingLicense.validUntil,
            sequenceNumber = existingLicense.licenseSequence,
            keyId = existingLicense.keyId,
            catalogVersion = snapshot.catalogVersion,
            catalogAssetSha256 = snapshot.catalogAssetSha256,
            catalogKeyB64 = snapshot.catalogKeyB64,
        )

        val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
        val digest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)
        if (digest != existingLicense.payloadDigest) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Digest payload tersimpan tidak cocok untuk retry idempotent request ${parsed.requestId}.",
            )
        }

        val wireResponse = try {
            PosQrResponseCodec.encodeWireFromBase64UrlSignature(
                canonicalPayloadBytes = canonicalBytes,
                signatureBase64Url = existingLicense.signature,
            )
        } catch (_: Throwable) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Signature tersimpan pada record lisensi tidak valid.",
            )
        }

        return DomainResult.Success(
            PosQrIssuanceResult(
                payload = payload,
                canonicalPayloadBytes = canonicalBytes,
                wireResponse = wireResponse,
                signatureBase64Url = existingLicense.signature,
                licenseRecord = existingLicense,
                issuanceRequest = existingReq,
                auditEvent = null,
                isIdempotentRetry = true,
            ),
        )
    }

    private fun parseAndCheckPosProtocol(rawQrString: String): DomainResult<ParsedQrRequest> {
        return when (val outcome = multiProductQrParser.parse(rawQrString)) {
            is QrParseOutcome.Invalid -> DomainResult.Failure(
                DomainError(
                    code = outcome.errorCode,
                    message = outcome.message,
                ),
            )
            is QrParseOutcome.Valid -> {
                val request = outcome.request
                if (request.protocol != QrProtocol.POS_LEGACY_V1 ||
                    request.canonicalProductId != PlatformProductIds.POS_PARFUM
                ) {
                    failure(
                        DomainErrorCode.ADAPTER_UNAVAILABLE,
                        "Penerbitan QR Response hanya mendukung POS_PARFUM (`POSQR-REQ|v1|`). Produk ${request.canonicalProductId} tetap nonaktif (`DISABLED_PENDING_CONTRACT`).",
                        field = "productId",
                    )
                } else {
                    DomainResult.Success(request)
                }
            }
        }
    }

    private suspend fun loadVerifiedContext(
        request: ParsedQrRequest,
        nowEpochMs: Long,
    ): DomainResult<VerifiedIssuanceContext> {
        val product = when (val res = productRepository.getByProductId(PlatformProductIds.POS_PARFUM)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.NOT_FOUND,
            "Produk ${PlatformProductIds.POS_PARFUM} belum terdaftar.",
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

        val trustedGate = posTrustedKeyProvisioningGate.verifyTrustedForPos(activeKey)
        if (trustedGate is DomainResult.Failure) return trustedGate

        val tenant = when (val res = tenantRepository.getByProductAndTenantId(PlatformProductIds.POS_PARFUM, request.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.BINDING_MISMATCH,
            "Tenant POS dengan tenant_id ${request.tenantId} tidak terdaftar pada produk POS_PARFUM.",
            field = "tenantId",
        )

        if (tenant.productId != PlatformProductIds.POS_PARFUM || tenant.tenantId != request.tenantId) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Binding tenant_id/product_id tidak cocok.",
                field = "tenantId",
            )
        }

        if (tenant.status != TenantStatus.ACTIVE) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Tenant berstatus ${tenant.status.name}; penerbitan lisensi POS diblokir.",
                field = "tenantStatus",
            )
        }

        val rightCheck = EntitlementBoundary.validateRightDomainUsage(
            customerModel = tenant.customerModel,
            targetDomain = RightDomain.SUBSCRIPTION,
        )
        if (rightCheck is DomainResult.Failure) return rightCheck
        if (tenant.customerModel != CustomerModel.STANDARD_SUBSCRIPTION) {
            return failure(
                DomainErrorCode.ADAPTER_UNAVAILABLE,
                "POS_PARFUM hanya mendukung model STANDARD_SUBSCRIPTION.",
                field = "customerModel",
            )
        }

        val device = when (
            val res = deviceRepository.getByBindingTuple(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenant.tenantId,
                deviceId = request.deviceId,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return failure(
            DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            "Perangkat ${request.deviceId} belum terdaftar pada tenant POS tersebut.",
            field = "deviceId",
        )

        if (device.productId != PlatformProductIds.POS_PARFUM ||
            device.tenantId != tenant.tenantId ||
            device.deviceId != request.deviceId
        ) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Binding perangkat POS tidak cocok dengan tenant/produk.",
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

        if (request.deviceFingerprint.isBlank()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "device_fingerprint QR Request wajib diisi.",
                field = "deviceFingerprint",
            )
        }

        val subscriptions = when (
            val res = subscriptionRepository.getByProductAndTenant(PlatformProductIds.POS_PARFUM, tenant.tenantId)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val activeSub = subscriptions
            .filter { sub ->
                sub.productId == PlatformProductIds.POS_PARFUM &&
                    sub.tenantId == tenant.tenantId &&
                    sub.status in ELIGIBLE_SUBSCRIPTION_STATUSES &&
                    isSubscriptionEntitledAt(sub, nowEpochMs)
            }
            .maxByOrNull { effectiveExpiry(it) }
            ?: return failure(
                DomainErrorCode.SUBSCRIPTION_INACTIVE,
                "Tenant ${tenant.displayName} tidak memiliki langganan POS yang aktif pada saat ini.",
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

        if (plan.productId != PlatformProductIds.POS_PARFUM) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Paket ${plan.planId} tidak terikat pada produk POS_PARFUM.",
                field = "planIdRef",
            )
        }

        val rawEntitlements = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val normalizedEntitlements = extractEntitlementTokens(rawEntitlements)

        return DomainResult.Success(
            VerifiedIssuanceContext(
                tenant = tenant,
                device = device,
                subscription = activeSub,
                plan = plan,
                normalizedEntitlements = normalizedEntitlements,
                activeKey = activeKey,
                activeKeyAlias = alias,
            ),
        )
    }

    private data class VerifiedIssuanceContext(
        val tenant: Tenant,
        val device: Device,
        val subscription: Subscription,
        val plan: Plan,
        val normalizedEntitlements: List<String>,
        val activeKey: SigningKey,
        val activeKeyAlias: String,
    )

    companion object {
        const val AUDIT_ACTION_POS_QR_ISSUED = "POS_QR_LICENSE_ISSUED"

        private val ELIGIBLE_SUBSCRIPTION_STATUSES = setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.TRIAL,
            SubscriptionStatus.GRACE,
        )

        internal fun isSubscriptionEntitledAt(subscription: Subscription, nowEpochMs: Long): Boolean =
            when (subscription.status) {
                SubscriptionStatus.GRACE -> (subscription.graceUntil ?: subscription.validUntil) >= nowEpochMs
                SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> subscription.validUntil >= nowEpochMs
                else -> false
            }

        internal fun effectiveExpiry(subscription: Subscription): Long =
            if (subscription.status == SubscriptionStatus.GRACE) {
                subscription.graceUntil ?: subscription.validUntil
            } else {
                subscription.validUntil
            }

        internal fun extractEntitlementTokens(entitlements: List<PlanEntitlement>): List<String> {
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

        internal fun computeRequestDigest(request: ParsedQrRequest): String {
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

        internal fun computeChallengeDigest(challengeId: String): String =
            PosQrSignatureVerifier.sha256Hex(challengeId.toByteArray(StandardCharsets.UTF_8))

        private fun failure(
            code: DomainErrorCode,
            message: String,
            field: String? = null,
        ): DomainResult.Failure = DomainResult.Failure(DomainError(code = code, message = message, field = field))
    }
}

private data class DecodedEntitlementSnapshot(
    val responseId: String,
    val planCode: String,
    val subscriptionStatus: String,
    val entitlements: List<String>,
    val catalogVersion: String?,
    val catalogAssetSha256: String?,
    val catalogKeyB64: String?,
)

private object SnapshotJsonCodec {

    fun encode(
        responseId: String,
        planCode: String,
        subscriptionStatus: String,
        entitlements: List<String>,
        catalogVersion: String?,
        catalogAssetSha256: String?,
        catalogKeyB64: String?,
    ): String {
        val sb = StringBuilder()
        sb.append('{')
        appendPair(sb, "responseId", responseId, first = true)
        appendPair(sb, "planCode", planCode, first = false)
        appendPair(sb, "subscriptionStatus", subscriptionStatus, first = false)
        sb.append(",\"entitlements\":[")
        entitlements.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, item)
        }
        sb.append(']')
        if (catalogVersion != null) appendPair(sb, "catalogVersion", catalogVersion, first = false)
        if (catalogAssetSha256 != null) appendPair(sb, "catalogAssetSha256", catalogAssetSha256, first = false)
        if (catalogKeyB64 != null) appendPair(sb, "catalogKeyB64", catalogKeyB64, first = false)
        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String): DecodedEntitlementSnapshot? {
        return try {
            val parser = SimpleJsonParser(json)
            val obj = parser.parseObject() ?: return null
            val responseId = obj["responseId"] as? String ?: return null
            val planCode = obj["planCode"] as? String ?: return null
            val subscriptionStatus = obj["subscriptionStatus"] as? String ?: return null
            @Suppress("UNCHECKED_CAST")
            val entitlements = obj["entitlements"] as? List<String> ?: return null
            DecodedEntitlementSnapshot(
                responseId = responseId,
                planCode = planCode,
                subscriptionStatus = subscriptionStatus,
                entitlements = entitlements,
                catalogVersion = obj["catalogVersion"] as? String,
                catalogAssetSha256 = obj["catalogAssetSha256"] as? String,
                catalogKeyB64 = obj["catalogKeyB64"] as? String,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun appendPair(sb: StringBuilder, key: String, value: String, first: Boolean) {
        if (!first) sb.append(',')
        appendJsonString(sb, key)
        sb.append(':')
        appendJsonString(sb, value)
    }

    fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any>? {
            skipWhitespace()
            if (peek() != '{') return null
            pos++
            val map = linkedMapOf<String, Any>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                skipWhitespace()
                return if (pos == src.length) map else null
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (peek() != ':') return null
                pos++
                skipWhitespace()
                val value: Any = when (peek()) {
                    '"' -> parseString() ?: return null
                    '[' -> parseStringArray() ?: return null
                    else -> return null
                }
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWhitespace()
                        return if (pos == src.length) map else null
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseStringArray(): List<String>? {
            if (peek() != '[') return null
            pos++
            val list = mutableListOf<String>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                skipWhitespace()
                val item = parseString() ?: return null
                list += item
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseString(): String? {
            if (peek() != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) return null
                                val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null
    }
}

private object AuditSafeJsonCodec {
    fun buildIssuanceAuditMetadata(
        licenseId: String,
        responseId: String,
        requestId: String,
        wireProductId: String,
        tenantId: String,
        deviceId: String,
        planCode: String,
        subscriptionStatus: String,
        sequenceNumber: Long,
        keyId: String,
        payloadDigest: String,
    ): String {
        val sb = StringBuilder()
        sb.append('{')
        val pairs = listOf(
            "licenseId" to licenseId,
            "responseId" to responseId,
            "requestId" to requestId,
            "wireProductId" to wireProductId,
            "tenantId" to tenantId,
            "deviceId" to deviceId,
            "planCode" to planCode,
            "subscriptionStatus" to subscriptionStatus,
            "keyId" to keyId,
            "payloadDigest" to payloadDigest,
        )
        pairs.forEachIndexed { idx, (k, v) ->
            if (idx > 0) sb.append(',')
            SnapshotJsonCodec.appendJsonString(sb, k)
            sb.append(':')
            SnapshotJsonCodec.appendJsonString(sb, v)
        }
        sb.append(",\"sequenceNumber\":")
        sb.append(sequenceNumber)
        sb.append('}')
        return sb.toString()
    }
}

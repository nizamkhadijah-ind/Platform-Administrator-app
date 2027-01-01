package com.sumberbarokah.adminapp.domain.usecase.qr

import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceAuditActions
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceQuotaDecision
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceRegistryPolicy
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantAuditActions
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantRegistryPolicy

data class BindPosTenantAndDeviceRequest(
    val rawQrString: String,
    val tenantDisplayName: String? = null,
    val deviceLabel: String? = null,
    val appVersion: String? = null,
)

data class PosQrBindingInspection(
    val productId: String,
    val tenantId: String,
    val deviceId: String,
    val requestId: String,
    val currentSequence: Long,
    val existingTenant: Tenant?,
    val existingDevice: Device?,
    val needsTenantRegistration: Boolean,
    val needsDeviceRegistration: Boolean,
    val isIdempotentIssuedRequest: Boolean,
    val activeDevicesForTenant: Int,
    val maxDevicesLimit: Int?,
    val canRegisterAndBind: Boolean,
    val bindingBlockerMessage: String?,
    val canAuthorizeDevice: Boolean,
    val authorizationBlockerMessage: String?,
)

data class PosQrBindingResult(
    val centralBusinessId: String,
    val tenantId: String,
    val productId: String,
    val customerModel: CustomerModel,
    val tenantStatus: TenantStatus,
    val tenantDisplayName: String,
    val tenantResolvedExisting: Boolean,
    val device: Device,
    val deviceResolvedExisting: Boolean,
    val isIdempotentIssuedRequest: Boolean,
    val activeDevicesForTenant: Int,
    val maxDevicesLimit: Int?,
    val canAuthorizeDevice: Boolean,
    val authorizationBlockerMessage: String?,
)

/**
 * Orkestrasi registrasi tenant dan binding perangkat POS Parfum (`POSQR-REQ|v1|`) secara atomik
 * untuk M7-04C.
 *
 * Aturan fail-closed:
 * 1. Hanya menerima QR Request `POS_PARFUM` (`POSQR-REQ|v1|`); `LAUNDRY_MANAGEMENT` ditolak
 *    dengan `ADAPTER_UNAVAILABLE` (`DISABLED_PENDING_CONTRACT`).
 * 2. Memvalidasi expiry, `device_fingerprint` non-kosong, `request_id`, serta anti-replay /
 *    challenge mismatch pada `issuance_requests`.
 * 3. Menggunakan `tenant_id` persis dari QR Request; Admin App membuat `centralBusinessId`
 *    internal terpisah melalui `CreateOrResolveTenantFromProductRequestUseCase`.
 * 4. Mendaftarkan/me-resolve perangkat (`PENDING` jika baru) melalui `RegisterOrResolveDeviceUseCase`,
 *    menolak perangkat `SUSPENDED` / `REVOKED` (`DEVICE_NOT_AUTHORIZED`, tanpa auto-aktivasi),
 *    menolak konflik binding lintas produk/tenant (`BINDING_MISMATCH`), dan menegakkan kuota
 *    `max_devices` bila kebijakan paket langganan tersedia.
 * 5. Seluruh mutasi berjalan atomik dalam satu transaksi Room dan mencatat audit kegagalan secara
 *    persisten bila ditolak oleh aturan domain.
 */
class BindPosTenantAndDeviceFromQrUseCase(
    private val multiProductQrParser: MultiProductQrParser,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val licenseRepository: LicenseRepository,
    private val createOrResolveTenantUseCase: CreateOrResolveTenantFromProductRequestUseCase,
    private val registerOrResolveDeviceUseCase: RegisterOrResolveDeviceUseCase,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val qrClock: QrClock,
) {

    /**
     * Evaluasi read-only status registrasi tenant dan binding perangkat POS setelah scan QR.
     */
    suspend fun inspectBinding(rawQrString: String): DomainResult<PosQrBindingInspection> {
        val parsed = when (val res = parseAndValidatePosRequest(rawQrString)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val product = when (val res = validateEligiblePosProduct()) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val replayCheck = checkReplayAndChallenge(parsed)
        val isIdempotentIssued = when (replayCheck) {
            is ReplayCheckOutcome.Clear -> false
            is ReplayCheckOutcome.IdempotentIssued -> true
            is ReplayCheckOutcome.Rejected -> return DomainResult.Failure(replayCheck.error)
        }

        val existingTenant = when (val res = tenantRepository.getByTenantId(parsed.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (existingTenant != null) {
            validateExistingTenantCompatibility(existingTenant, product)?.let { conflict ->
                return DomainResult.Failure(conflict.error)
            }
        }

        val sameDeviceBindings = when (val res = deviceRepository.getAllByDeviceId(parsed.deviceId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val foreignBinding = sameDeviceBindings.firstOrNull {
            it.productId != PlatformProductIds.POS_PARFUM || it.tenantId != parsed.tenantId
        }
        if (foreignBinding != null) {
            return DomainResult.Failure(buildDeviceBindingConflict(parsed, foreignBinding).error)
        }

        val existingDevice = sameDeviceBindings.firstOrNull {
            it.productId == PlatformProductIds.POS_PARFUM && it.tenantId == parsed.tenantId
        }
        if (existingDevice != null &&
            (existingDevice.status == DeviceStatus.SUSPENDED ||
                existingDevice.status == DeviceStatus.REVOKED ||
                existingDevice.status == DeviceStatus.REJECTED)
        ) {
            return DomainResult.Failure(buildRejectedDeviceStatus(parsed, existingDevice).error)
        }
        if (existingDevice?.signingPublicKeySpkiB64 != null &&
            existingDevice.signingPublicKeySpkiB64 != parsed.deviceSigningPublicKeySpkiB64
        ) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BINDING_MISMATCH,
                    "Kunci identitas perangkat tidak cocok dengan kunci yang sudah terikat.",
                    "deviceSigningKey",
                ),
            )
        }

        val now = qrClock.nowEpochMs()
        val quotaState = evaluateOptionalTenantQuotaState(
            tenant = existingTenant,
            targetDevice = existingDevice,
            nowEpochMs = now,
        ) ?: return DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal membaca status langganan/paket untuk validasi kuota."),
        )

        val registrationBlocker = if (existingDevice == null && quotaState.quotaExceededMessage != null) {
            quotaState.quotaExceededMessage
        } else {
            null
        }

        val canAuthorize = existingDevice != null &&
            existingDevice.status == DeviceStatus.PENDING &&
            quotaState.canAuthorizePendingDevice

        return DomainResult.Success(
            PosQrBindingInspection(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = parsed.tenantId,
                deviceId = parsed.deviceId,
                requestId = parsed.requestId,
                currentSequence = parsed.currentSequence,
                existingTenant = existingTenant,
                existingDevice = existingDevice,
                needsTenantRegistration = existingTenant == null,
                needsDeviceRegistration = existingDevice == null,
                isIdempotentIssuedRequest = isIdempotentIssued,
                activeDevicesForTenant = quotaState.activeDevicesForTenant,
                maxDevicesLimit = quotaState.maxDevicesLimit,
                canRegisterAndBind = registrationBlocker == null,
                bindingBlockerMessage = registrationBlocker,
                canAuthorizeDevice = canAuthorize,
                authorizationBlockerMessage = if (existingDevice?.status == DeviceStatus.PENDING) {
                    quotaState.authorizationBlockerMessage
                } else {
                    null
                },
            ),
        )
    }

    suspend operator fun invoke(
        request: BindPosTenantAndDeviceRequest,
    ): DomainResult<PosQrBindingResult> {
        val parsed = when (val res = parseAndValidatePosRequest(request.rawQrString)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val requestedDisplayName = request.tenantDisplayName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (requestedDisplayName != null && requestedDisplayName.length > TenantRegistryPolicy.MAX_DISPLAY_NAME_LENGTH) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Nama usaha/tenant maksimal ${TenantRegistryPolicy.MAX_DISPLAY_NAME_LENGTH} karakter.",
                    field = "displayName",
                ),
            )
        }

        var pendingFailureAudit: AuditRecordRequest? = null

        val txResult = transactionRunner.runInTransaction<PosQrBindingResult> {
            val product = when (val res = validateEligiblePosProduct()) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val isIdempotentIssued = when (val replayCheck = checkReplayAndChallenge(parsed)) {
                is ReplayCheckOutcome.Clear -> false
                is ReplayCheckOutcome.IdempotentIssued -> true
                is ReplayCheckOutcome.Rejected -> {
                    pendingFailureAudit = replayCheck.auditRequest
                    return@runInTransaction DomainResult.Failure(replayCheck.error)
                }
            }

            val existingTenant = when (val res = tenantRepository.getByTenantId(parsed.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (existingTenant != null) {
                validateExistingTenantCompatibility(existingTenant, product, parsed.requestId)?.let { conflict ->
                    pendingFailureAudit = conflict.auditRequest
                    return@runInTransaction DomainResult.Failure(conflict.error)
                }
            }

            val sameDeviceBindings = when (val res = deviceRepository.getAllByDeviceId(parsed.deviceId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val foreignBinding = sameDeviceBindings.firstOrNull {
                it.productId != PlatformProductIds.POS_PARFUM || it.tenantId != parsed.tenantId
            }
            if (foreignBinding != null) {
                val conflict = buildDeviceBindingConflict(parsed, foreignBinding)
                pendingFailureAudit = conflict.auditRequest
                return@runInTransaction DomainResult.Failure(conflict.error)
            }

            val existingDevice = sameDeviceBindings.firstOrNull {
                it.productId == PlatformProductIds.POS_PARFUM && it.tenantId == parsed.tenantId
            }
            if (existingDevice != null &&
                (existingDevice.status == DeviceStatus.SUSPENDED ||
                    existingDevice.status == DeviceStatus.REVOKED ||
                    existingDevice.status == DeviceStatus.REJECTED)
            ) {
                val rejected = buildRejectedDeviceStatus(parsed, existingDevice)
                pendingFailureAudit = rejected.auditRequest
                return@runInTransaction DomainResult.Failure(rejected.error)
            }

            val now = qrClock.nowEpochMs()
            if (existingTenant != null && existingDevice == null) {
                val preQuota = evaluateOptionalTenantQuotaState(
                    tenant = existingTenant,
                    targetDevice = null,
                    nowEpochMs = now,
                ) ?: return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal membaca kebijakan kuota perangkat tenant."),
                )
                preQuota.quotaExceededMessage?.let { exceededMessage ->
                    val quotaError = DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = exceededMessage,
                        field = "maxDevices",
                    )
                    pendingFailureAudit = AuditRecordRequest(
                        actorType = AuditActorType.SYSTEM,
                        actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
                        action = AUDIT_ACTION_POS_QR_BINDING_REJECTED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = parsed.deviceId,
                        outcome = AuditOutcome.FAILURE,
                        reason = exceededMessage,
                        metadataJson = "{\"productId\":\"POS_PARFUM\",\"tenantId\":\"${parsed.tenantId}\",\"requestId\":\"${parsed.requestId}\",\"reason\":\"MAX_DEVICES_EXCEEDED\"}",
                    )
                    return@runInTransaction DomainResult.Failure(quotaError)
                }
            }

            val resolvedDisplayName = existingTenant?.displayName
                ?: requestedDisplayName
                ?: defaultTenantDisplayName(parsed.tenantId)

            val tenantResponse = when (
                val res = createOrResolveTenantUseCase(
                    CreateOrResolveTenantFromProductRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = parsed.tenantId,
                        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                        displayName = resolvedDisplayName,
                        validatedRequestId = parsed.requestId,
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val deviceResponse = when (
                val res = registerOrResolveDeviceUseCase(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = tenantResponse.tenantId,
                        deviceId = parsed.deviceId,
                        deviceLabel = request.deviceLabel,
                        appVersion = request.appVersion,
                        contractVersion = parsed.schemaVersion,
                        validatedRequestId = parsed.requestId,
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val resolvedDevice = deviceResponse.device
            val requestedSigningKey = parsed.deviceSigningPublicKeySpkiB64
            if (requestedSigningKey != null &&
                resolvedDevice.signingPublicKeySpkiB64 != null &&
                resolvedDevice.signingPublicKeySpkiB64 != requestedSigningKey
            ) {
                val mismatchMessage = "Kunci identitas perangkat berbeda dari kunci yang sudah terikat. Lakukan pemindahan perangkat resmi."
                pendingFailureAudit = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
                    action = AUDIT_ACTION_POS_QR_BINDING_REJECTED,
                    entityType = DeviceAuditActions.ENTITY_DEVICES,
                    entityId = resolvedDevice.id,
                    outcome = AuditOutcome.FAILURE,
                    reason = mismatchMessage,
                    metadataJson = "{\"productId\":\"POS_PARFUM\",\"tenantId\":\"${parsed.tenantId}\",\"deviceId\":\"${resolvedDevice.deviceId}\",\"requestId\":\"${parsed.requestId}\",\"reason\":\"DEVICE_SIGNING_KEY_MISMATCH\"}",
                )
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BINDING_MISMATCH,
                        mismatchMessage,
                        "deviceSigningKey",
                    ),
                )
            }
            val boundDevice = if (requestedSigningKey != null && resolvedDevice.signingPublicKeySpkiB64 == null) {
                val pinned = resolvedDevice.copy(signingPublicKeySpkiB64 = requestedSigningKey, updatedAt = now)
                when (val pinResult = deviceRepository.update(pinned)) {
                    is DomainResult.Success -> pinned
                    is DomainResult.Failure -> return@runInTransaction pinResult
                }
            } else {
                resolvedDevice
            }
            if (boundDevice.status == DeviceStatus.SUSPENDED ||
                boundDevice.status == DeviceStatus.REVOKED ||
                boundDevice.status == DeviceStatus.REJECTED
            ) {
                val rejected = buildRejectedDeviceStatus(parsed, boundDevice)
                pendingFailureAudit = rejected.auditRequest
                return@runInTransaction DomainResult.Failure(rejected.error)
            }

            val committedTenant = when (val res = tenantRepository.getById(tenantResponse.centralBusinessId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val postQuota = evaluateOptionalTenantQuotaState(
                tenant = committedTenant,
                targetDevice = boundDevice,
                nowEpochMs = now,
            ) ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal memverifikasi kuota perangkat setelah binding."),
            )

            DomainResult.Success(
                PosQrBindingResult(
                    centralBusinessId = tenantResponse.centralBusinessId,
                    tenantId = tenantResponse.tenantId,
                    productId = tenantResponse.productId,
                    customerModel = tenantResponse.customerModel,
                    tenantStatus = tenantResponse.status,
                    tenantDisplayName = committedTenant?.displayName ?: resolvedDisplayName,
                    tenantResolvedExisting = tenantResponse.resolvedExisting,
                    device = boundDevice,
                    deviceResolvedExisting = deviceResponse.resolvedExisting,
                    isIdempotentIssuedRequest = isIdempotentIssued,
                    activeDevicesForTenant = postQuota.activeDevicesForTenant,
                    maxDevicesLimit = postQuota.maxDevicesLimit,
                    canAuthorizeDevice = boundDevice.status == DeviceStatus.PENDING && postQuota.canAuthorizePendingDevice,
                    authorizationBlockerMessage = if (boundDevice.status == DeviceStatus.PENDING) {
                        postQuota.authorizationBlockerMessage
                    } else {
                        null
                    },
                ),
            )
        }

        if (txResult is DomainResult.Failure) {
            pendingFailureAudit?.let { auditRequest ->
                auditService.record(auditRequest)
            }
        }
        return txResult
    }

    private fun parseAndValidatePosRequest(rawQrString: String): DomainResult<ParsedQrRequest> {
        val parsed = when (val outcome = multiProductQrParser.parse(rawQrString)) {
            is QrParseOutcome.Invalid -> return DomainResult.Failure(
                DomainError(
                    code = outcome.errorCode,
                    message = outcome.message,
                ),
            )
            is QrParseOutcome.Valid -> outcome.request
        }

        if ((parsed.protocol != QrProtocol.POS_V2 && parsed.protocol != QrProtocol.POS_V3) ||
            parsed.canonicalProductId != PlatformProductIds.POS_PARFUM ||
            parsed.deviceSigningPublicKeySpkiB64.isNullOrBlank() ||
            parsed.deviceSigningKeyFingerprintSha256.isNullOrBlank() ||
            parsed.requestEcdhPublicKeySpkiB64.isNullOrBlank() ||
            parsed.pairingCode.isNullOrBlank() ||
            parsed.requestSignature?.isEmpty() != false
        ) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Registrasi perangkat hanya menerima QR POS v2/v3 dengan identitas perangkat terverifikasi.",
                    field = "deviceSigningKey",
                ),
            )
        }

        if (qrClock.nowEpochMs() >= parsed.expiresAtEpochMs) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.REQUEST_EXPIRED,
                    message = "QR Request POS telah kedaluwarsa.",
                    field = "expiresAt",
                ),
            )
        }

        if (parsed.deviceFingerprint.isBlank()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "device_fingerprint QR Request wajib diisi.",
                    field = "deviceFingerprint",
                ),
            )
        }

        return DomainResult.Success(parsed)
    }

    private suspend fun validateEligiblePosProduct(): DomainResult<Product> {
        val product = when (val res = productRepository.getByProductId(PlatformProductIds.POS_PARFUM)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        return TenantRegistryPolicy.validateProductEligibleForQrRegistration(product)
    }

    private sealed interface ReplayCheckOutcome {
        data object Clear : ReplayCheckOutcome
        data object IdempotentIssued : ReplayCheckOutcome
        data class Rejected(
            val error: DomainError,
            val auditRequest: AuditRecordRequest,
        ) : ReplayCheckOutcome
    }

    private suspend fun checkReplayAndChallenge(parsed: ParsedQrRequest): ReplayCheckOutcome {
        val existingReq = when (
            val res = licenseRepository.getIssuanceRequest(PlatformProductIds.POS_PARFUM, parsed.requestId)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return ReplayCheckOutcome.Rejected(
                error = res.error,
                auditRequest = buildReplayAudit(parsed, "LOOKUP_FAILURE"),
            )
        } ?: return ReplayCheckOutcome.Clear

        val requestDigest = IssuePosQrResponseUseCase.computeRequestDigest(parsed)
        val challengeDigest = IssuePosQrResponseUseCase.computeChallengeDigest(parsed.challengeId)

        if (existingReq.challengeDigest != challengeDigest) {
            return ReplayCheckOutcome.Rejected(
                error = DomainError(
                    code = DomainErrorCode.REPLAY_DETECTED,
                    message = "Challenge QR Request tidak cocok dengan request_id ${parsed.requestId} yang sudah tercatat (replay terdeteksi).",
                    field = "challengeId",
                ),
                auditRequest = buildReplayAudit(parsed, "CHALLENGE_MISMATCH"),
            )
        }

        if (existingReq.requestDigest != requestDigest ||
            existingReq.tenantId != parsed.tenantId ||
            existingReq.deviceId != parsed.deviceId
        ) {
            return ReplayCheckOutcome.Rejected(
                error = DomainError(
                    code = DomainErrorCode.REPLAY_DETECTED,
                    message = "Replay atau konflik payload terdeteksi untuk request_id ${parsed.requestId}.",
                    field = "requestId",
                ),
                auditRequest = buildReplayAudit(parsed, "REQUEST_DIGEST_OR_TUPLE_MISMATCH"),
            )
        }

        if (existingReq.status != IssuanceRequestStatus.ISSUED) {
            return ReplayCheckOutcome.Rejected(
                error = DomainError(
                    code = DomainErrorCode.REPLAY_DETECTED,
                    message = "request_id ${parsed.requestId} sudah tercatat sebelumnya dengan status ${existingReq.status.name}.",
                    field = "requestId",
                ),
                auditRequest = buildReplayAudit(parsed, "NON_ISSUED_EXISTING_REQUEST"),
            )
        }

        return ReplayCheckOutcome.IdempotentIssued
    }

    private data class ConflictOutcome(
        val error: DomainError,
        val auditRequest: AuditRecordRequest,
    )

    private fun validateExistingTenantCompatibility(
        existing: Tenant,
        product: Product,
        validatedRequestId: String = "",
    ): ConflictOutcome? {
        if (existing.productId != product.productId) {
            return ConflictOutcome(
                error = DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "tenant_id sudah terdaftar pada produk ${existing.productId}, tidak dapat digabung ke ${product.productId}.",
                    field = "productId",
                ),
                auditRequest = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = TenantAuditActions.TENANT_IDENTITY_CONFLICT,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = existing.tenantId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Konflik product_id pada registrasi POS QR.",
                    metadataJson = TenantAuditActions.conflictMetadataJson(
                        tenantId = existing.tenantId,
                        requestedProductId = product.productId,
                        requestedCustomerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                        existing = existing,
                        validatedRequestId = validatedRequestId,
                        conflictType = "PRODUCT_MISMATCH",
                    ),
                ),
            )
        }

        if (existing.customerModel != CustomerModel.STANDARD_SUBSCRIPTION) {
            return ConflictOutcome(
                error = DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "tenant_id sudah terdaftar dengan model ${existing.customerModel.name}, tidak cocok dengan STANDARD_SUBSCRIPTION.",
                    field = "customerModel",
                ),
                auditRequest = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = TenantAuditActions.TENANT_IDENTITY_CONFLICT,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = existing.tenantId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Konflik customer_model pada registrasi POS QR.",
                    metadataJson = TenantAuditActions.conflictMetadataJson(
                        tenantId = existing.tenantId,
                        requestedProductId = product.productId,
                        requestedCustomerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                        existing = existing,
                        validatedRequestId = validatedRequestId,
                        conflictType = "CUSTOMER_MODEL_MISMATCH",
                    ),
                ),
            )
        }

        if (existing.status != TenantStatus.ACTIVE) {
            return ConflictOutcome(
                error = DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Tenant berstatus ${existing.status.name}; binding perangkat POS ditolak.",
                    field = "tenantStatus",
                ),
                auditRequest = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = AUDIT_ACTION_POS_QR_BINDING_REJECTED,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = existing.tenantId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Tenant tidak aktif (${existing.status.name}) saat binding POS QR.",
                    metadataJson = "{\"tenantId\":\"${existing.tenantId}\",\"tenantStatus\":\"${existing.status.name}\"}",
                ),
            )
        }

        return null
    }

    private fun buildDeviceBindingConflict(
        parsed: ParsedQrRequest,
        existing: Device,
    ): ConflictOutcome {
        val conflictType = if (existing.productId != PlatformProductIds.POS_PARFUM) {
            "PRODUCT_MISMATCH"
        } else {
            "TENANT_MISMATCH"
        }
        val message = if (conflictType == "PRODUCT_MISMATCH") {
            "device_id sudah terikat pada produk ${existing.productId}, tidak dapat digunakan untuk ${PlatformProductIds.POS_PARFUM}."
        } else {
            "device_id sudah terikat pada tenant lain (${existing.tenantId})."
        }
        return ConflictOutcome(
            error = DomainError(DomainErrorCode.BINDING_MISMATCH, message, "deviceId"),
            auditRequest = AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
                action = DeviceAuditActions.DEVICE_BINDING_CONFLICT,
                entityType = DeviceAuditActions.ENTITY_DEVICES,
                entityId = parsed.deviceId,
                outcome = AuditOutcome.FAILURE,
                reason = "Konflik binding perangkat POS QR ($conflictType).",
                metadataJson = DeviceAuditActions.bindingConflictMetadataJson(
                    requestedProductId = PlatformProductIds.POS_PARFUM,
                    requestedTenantId = parsed.tenantId,
                    requestedDeviceId = parsed.deviceId,
                    existing = existing,
                    validatedRequestId = parsed.requestId,
                    conflictType = conflictType,
                ),
            ),
        )
    }

    private fun buildRejectedDeviceStatus(
        parsed: ParsedQrRequest,
        device: Device,
    ): ConflictOutcome = ConflictOutcome(
        error = DomainError(
            code = DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            message = "Perangkat ${device.deviceId} berstatus ${device.status.name} dan ditolak (tidak dapat diaktifkan otomatis).",
            field = "deviceStatus",
        ),
        auditRequest = AuditRecordRequest(
            actorType = AuditActorType.SYSTEM,
            actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
            action = AUDIT_ACTION_POS_QR_BINDING_REJECTED,
            entityType = DeviceAuditActions.ENTITY_DEVICES,
            entityId = device.id,
            outcome = AuditOutcome.FAILURE,
            reason = "Binding QR Request ditolak karena perangkat berstatus ${device.status.name}.",
            metadataJson = "{\"productId\":\"POS_PARFUM\",\"tenantId\":\"${parsed.tenantId}\",\"deviceId\":\"${device.deviceId}\",\"deviceStatus\":\"${device.status.name}\",\"requestId\":\"${parsed.requestId}\"}",
        ),
    )

    private data class QuotaEvaluationState(
        val activeDevicesForTenant: Int,
        val maxDevicesLimit: Int?,
        val quotaExceededMessage: String?,
        val canAuthorizePendingDevice: Boolean,
        val authorizationBlockerMessage: String?,
    )

    private suspend fun evaluateOptionalTenantQuotaState(
        tenant: Tenant?,
        targetDevice: Device?,
        nowEpochMs: Long,
    ): QuotaEvaluationState? {
        if (tenant == null) {
            return QuotaEvaluationState(
                activeDevicesForTenant = 0,
                maxDevicesLimit = null,
                quotaExceededMessage = null,
                canAuthorizePendingDevice = false,
                authorizationBlockerMessage = "Tenant dan langganan belum terdaftar.",
            )
        }

        val activeCount = when (val res = deviceRepository.countActiveByBinding(tenant.productId, tenant.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return null
        }

        val subs = when (val res = subscriptionRepository.getByProductAndTenant(tenant.productId, tenant.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return null
        }
        val activeSubs = subs.filter {
            it.status == SubscriptionStatus.ACTIVE ||
                it.status == SubscriptionStatus.TRIAL ||
                it.status == SubscriptionStatus.GRACE
        }

        if (activeSubs.isEmpty()) {
            return QuotaEvaluationState(
                activeDevicesForTenant = activeCount,
                maxDevicesLimit = null,
                quotaExceededMessage = null,
                canAuthorizePendingDevice = false,
                authorizationBlockerMessage = "Tenant belum memiliki langganan POS aktif untuk mengotorisasi perangkat.",
            )
        }

        val plansById = mutableMapOf<String, Plan>()
        val entitlementsByPlanId = mutableMapOf<String, List<PlanEntitlement>>()
        for (sub in subs) {
            if (!plansById.containsKey(sub.planIdRef)) {
                val plan = when (val res = planRepository.getById(sub.planIdRef)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return null
                }
                if (plan != null) {
                    plansById[plan.id] = plan
                    val ents = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return null
                    }
                    entitlementsByPlanId[plan.id] = ents
                }
            }
        }

        val projected = if (targetDevice?.status == DeviceStatus.ACTIVE) activeCount else activeCount + 1
        val decision = DeviceRegistryPolicy.evaluateDeviceQuota(
            tenant = tenant,
            subscriptions = subs,
            plansById = plansById,
            entitlementsByPlanId = entitlementsByPlanId,
            currentActiveDevices = activeCount,
            projectedActiveCount = projected,
            nowEpochMs = nowEpochMs,
        )

        return when (decision) {
            is DeviceQuotaDecision.Allowed -> QuotaEvaluationState(
                activeDevicesForTenant = activeCount,
                maxDevicesLimit = decision.maxDevices,
                quotaExceededMessage = null,
                canAuthorizePendingDevice = true,
                authorizationBlockerMessage = null,
            )
            is DeviceQuotaDecision.Exceeded -> QuotaEvaluationState(
                activeDevicesForTenant = activeCount,
                maxDevicesLimit = decision.maxDevices,
                quotaExceededMessage = decision.error.message,
                canAuthorizePendingDevice = false,
                authorizationBlockerMessage = decision.error.message,
            )
            is DeviceQuotaDecision.Unavailable -> QuotaEvaluationState(
                activeDevicesForTenant = activeCount,
                maxDevicesLimit = null,
                quotaExceededMessage = null,
                canAuthorizePendingDevice = false,
                authorizationBlockerMessage = decision.error.message,
            )
        }
    }

    private fun buildReplayAudit(
        parsed: ParsedQrRequest,
        reasonCode: String,
    ): AuditRecordRequest = AuditRecordRequest(
        actorType = AuditActorType.SYSTEM,
        actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
        action = AUDIT_ACTION_POS_QR_REPLAY_REJECTED,
        entityType = "issuance_requests",
        entityId = parsed.requestId,
        outcome = AuditOutcome.FAILURE,
        reason = "QR Request POS ditolak ($reasonCode).",
        metadataJson = "{\"productId\":\"POS_PARFUM\",\"tenantId\":\"${parsed.tenantId}\",\"deviceId\":\"${parsed.deviceId}\",\"reason\":\"$reasonCode\"}",
    )

    companion object {
        const val AUDIT_ACTION_POS_QR_BINDING_REJECTED = "POS_QR_BINDING_REJECTED"
        const val AUDIT_ACTION_POS_QR_REPLAY_REJECTED = "POS_QR_REPLAY_REJECTED"

        fun defaultTenantDisplayName(tenantId: String): String =
            "Outlet POS ${tenantId.trim().take(8)}"
    }
}

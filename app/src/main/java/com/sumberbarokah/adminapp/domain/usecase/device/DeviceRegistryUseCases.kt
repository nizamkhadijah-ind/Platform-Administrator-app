package com.sumberbarokah.adminapp.domain.usecase.device

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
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
import com.sumberbarokah.adminapp.domain.usecase.common.DeviceValidator
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class RegisterOrResolveDeviceRequest(
    val productId: String,
    val tenantId: String,
    val deviceId: String,
    val deviceLabel: String? = null,
    val appVersion: String? = null,
    val contractVersion: String? = null,
    val validatedRequestId: String,
    val signingPublicKeySpkiB64: String? = null,
)

data class RegisterOrResolveDeviceResponse(
    val device: Device,
    val resolvedExisting: Boolean,
)

data class TransferDeviceRequest(
    val sourceDeviceInternalId: String,
    val targetDeviceId: String,
    val targetDeviceLabel: String? = null,
    val targetAppVersion: String? = null,
    val targetContractVersion: String? = null,
    val reason: String,
)

data class TransferDeviceResult(
    val sourceDevice: Device,
    val targetDevice: Device,
    val sourceHistory: DeviceBindingHistory,
    val targetHistory: DeviceBindingHistory,
    val auditEventId: String,
)

data class DeviceDetail(
    val device: Device,
    val product: Product?,
    val tenant: Tenant?,
    val bindingHistory: List<DeviceBindingHistory>,
    val activeDevicesForTenant: Int,
    val maxDevicesLimit: Int?,
    val quotaStatusMessage: String?,
    val eligibleTransferTargets: List<Device>,
    val canAuthorize: Boolean,
    val canSuspend: Boolean,
    val canReject: Boolean = false,
    val canRevoke: Boolean,
    val canRecover: Boolean = false,
    val canDelete: Boolean = false,
    val canTransfer: Boolean,
    val recoveryBlockerMessage: String? = null,
    val deleteBlockerMessage: String? = null,
)

class ObserveDevicesUseCase(
    private val deviceRepository: DeviceRepository,
) {
    operator fun invoke(): Flow<List<Device>> = deviceRepository.observeAll()
}

class GetDeviceDetailUseCase(
    private val deviceRepository: DeviceRepository,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val licenseRepository: LicenseRepository? = null,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(deviceInternalId: String): DomainResult<DeviceDetail> {
        val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return DomainResult.Failure(
            DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
        )

        val product = when (val res = productRepository.getByProductId(device.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val history = when (val res = deviceRepository.getBindingHistoryForDevice(device.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val tenantDevices = when (val res = deviceRepository.getByTenant(device.productId, device.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val activeCount = tenantDevices.count { it.status == DeviceStatus.ACTIVE }

        var maxDevices: Int? = null
        var quotaMessage: String? = null
        var quotaAllowsAuthorize = false
        var quotaAllowsTransfer = false

        if (tenant != null) {
            val authQuota = evaluateTenantQuota(
                tenant = tenant,
                subscriptionRepository = subscriptionRepository,
                planRepository = planRepository,
                currentActiveCount = activeCount,
                projectedActiveCount = if (device.status == DeviceStatus.ACTIVE) activeCount else activeCount + 1,
                nowEpochMs = clockEpochMs(),
            )
            when (authQuota) {
                is DeviceQuotaDecision.Allowed -> {
                    maxDevices = authQuota.maxDevices
                    quotaAllowsAuthorize = true
                }
                is DeviceQuotaDecision.Exceeded -> {
                    maxDevices = authQuota.maxDevices
                    quotaMessage = authQuota.error.message
                }
                is DeviceQuotaDecision.Unavailable -> {
                    quotaMessage = authQuota.error.message
                }
                null -> Unit
            }

            val transferProjected = if (device.status == DeviceStatus.ACTIVE) activeCount else activeCount + 1
            val transferQuota = evaluateTenantQuota(
                tenant = tenant,
                subscriptionRepository = subscriptionRepository,
                planRepository = planRepository,
                currentActiveCount = activeCount,
                projectedActiveCount = transferProjected,
                nowEpochMs = clockEpochMs(),
            )
            quotaAllowsTransfer = transferQuota is DeviceQuotaDecision.Allowed
            if (maxDevices == null && transferQuota is DeviceQuotaDecision.Exceeded) {
                maxDevices = transferQuota.maxDevices
            }
        }

        val eligibleTransferTargets = if (
            device.status != DeviceStatus.REVOKED &&
            device.status != DeviceStatus.REJECTED
        ) {
            tenantDevices.filter { it.id != device.id && it.status == DeviceStatus.PENDING }
        } else {
            emptyList()
        }

        val recoveryBlockerMessage = if (device.status == DeviceStatus.REVOKED) {
            val bindingCheck = DeviceRegistryPolicy.validateActiveBindingContext(
                product = product,
                tenant = tenant,
                expectedProductId = device.productId,
                expectedTenantId = device.tenantId,
            )
            if (bindingCheck is DomainResult.Failure) {
                bindingCheck.error.message
            } else {
                val sameDeviceBindings = when (val res = deviceRepository.getAllByDeviceId(device.deviceId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                }
                val conflict = sameDeviceBindings.firstOrNull { other ->
                    other.id != device.id && (
                        other.productId != device.productId ||
                            other.tenantId != device.tenantId ||
                            other.status == DeviceStatus.ACTIVE
                        )
                }
                if (conflict != null) {
                    "Terdapat konflik binding aktif/lain untuk device_id ${device.deviceId}; pemulihan akan ditolak."
                } else {
                    quotaMessage
                }
            }
        } else {
            null
        }

        val deleteBlockerMessage = if (device.status == DeviceStatus.REJECTED) {
            val licenseCount = when (val res = licenseRepository?.countLicensesForDevice(device.id)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
                null -> 0
            }
            val incomingRefs = when (val res = deviceRepository.countIncomingBindingHistoryReferences(device.id)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            when {
                licenseCount > 0 ->
                    "Perangkat memiliki $licenseCount rekaman lisensi terikat sehingga tidak dapat dihapus."
                incomingRefs > 0 ->
                    "Perangkat masih dirujuk histori transfer perangkat lain sehingga tidak dapat dihapus."
                else -> null
            }
        } else {
            null
        }

        return DomainResult.Success(
            DeviceDetail(
                device = device,
                product = product,
                tenant = tenant,
                bindingHistory = history,
                activeDevicesForTenant = activeCount,
                maxDevicesLimit = maxDevices,
                quotaStatusMessage = quotaMessage,
                eligibleTransferTargets = eligibleTransferTargets,
                canAuthorize = device.status == DeviceStatus.PENDING &&
                    quotaAllowsAuthorize &&
                    product?.status == ProductStatus.ACTIVE &&
                    tenant?.status == TenantStatus.ACTIVE,
                canSuspend = device.status == DeviceStatus.ACTIVE || device.status == DeviceStatus.PENDING,
                canReject = device.status == DeviceStatus.PENDING,
                canRevoke = device.status != DeviceStatus.REVOKED && device.status != DeviceStatus.REJECTED,
                canRecover = device.status == DeviceStatus.REVOKED && recoveryBlockerMessage == null,
                canDelete = device.status == DeviceStatus.REJECTED && deleteBlockerMessage == null,
                canTransfer = device.status != DeviceStatus.REVOKED &&
                    device.status != DeviceStatus.REJECTED &&
                    quotaAllowsTransfer &&
                    eligibleTransferTargets.isNotEmpty(),
                recoveryBlockerMessage = recoveryBlockerMessage,
                deleteBlockerMessage = deleteBlockerMessage,
            ),
        )
    }
}

/**
 * Kontrak internal registrasi/resolve perangkat dari QR Request tervalidasi (T12).
 *
 * Sengaja TIDAK diekspos sebagai form input `device_id` bebas di UI.
 * Menggunakan tuple `(product_id, tenant_id, device_id)` secara idempotent.
 * Perangkat baru selalu dibuat berstatus `PENDING` (tidak otomatis `ACTIVE`).
 */
class RegisterOrResolveDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private sealed interface Outcome {
        data class Resolved(val response: RegisterOrResolveDeviceResponse) : Outcome
        data class Conflict(
            val error: DomainError,
            val auditRequest: AuditRecordRequest,
        ) : Outcome
    }

    suspend operator fun invoke(
        request: RegisterOrResolveDeviceRequest,
    ): DomainResult<RegisterOrResolveDeviceResponse> {
        val productId = request.productId.trim().uppercase()
        val tenantId = request.tenantId.trim().lowercase()
        val deviceId = when (val res = DeviceRegistryPolicy.normalizeAndValidateDeviceId(request.deviceId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val validatedRequestId = when (val res = DeviceRegistryPolicy.validateValidatedRequestId(request.validatedRequestId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val label = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.deviceLabel, DeviceRegistryPolicy.MAX_LABEL_LENGTH, "deviceLabel")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val appVersion = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.appVersion, DeviceRegistryPolicy.MAX_VERSION_LENGTH, "appVersion")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val contractVersion = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.contractVersion, DeviceRegistryPolicy.MAX_VERSION_LENGTH, "contractVersion")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val txResult = transactionRunner.runInTransaction<Outcome> {
            val product = when (val res = productRepository.getByProductId(productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val bindingCheck = DeviceRegistryPolicy.validateActiveBindingContext(product, tenant, productId, tenantId)
            if (bindingCheck is DomainResult.Failure) return@runInTransaction bindingCheck

            // Cek apakah device_id sudah terdaftar pada tuple yang sama atau tenant/produk lain.
            val sameDeviceBindings = when (val res = deviceRepository.getAllByDeviceId(deviceId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val exactMatch = sameDeviceBindings.firstOrNull {
                it.productId == productId && it.tenantId == tenantId
            }
            if (exactMatch != null) {
                // Idempotent: kembalikan record eksisting tanpa mengubah status (REVOKED/SUSPENDED tidak otomatis aktif!).
                return@runInTransaction DomainResult.Success(
                    Outcome.Resolved(RegisterOrResolveDeviceResponse(exactMatch, resolvedExisting = true)),
                )
            }

            val conflicting = sameDeviceBindings.firstOrNull()
            if (conflicting != null) {
                val conflictType = when {
                    conflicting.productId != productId -> "PRODUCT_MISMATCH"
                    else -> "TENANT_MISMATCH"
                }
                val message = if (conflictType == "PRODUCT_MISMATCH") {
                    "device_id sudah terikat pada produk ${conflicting.productId}, tidak dapat digunakan untuk $productId."
                } else {
                    "device_id sudah terikat pada tenant lain (${conflicting.tenantId})."
                }
                return@runInTransaction DomainResult.Success(
                    Outcome.Conflict(
                        error = DomainError(DomainErrorCode.BINDING_MISMATCH, message, "deviceId"),
                        auditRequest = AuditRecordRequest(
                            actorType = AuditActorType.SYSTEM,
                            actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
                            action = DeviceAuditActions.DEVICE_BINDING_CONFLICT,
                            entityType = DeviceAuditActions.ENTITY_DEVICES,
                            entityId = deviceId,
                            outcome = AuditOutcome.FAILURE,
                            reason = "Konflik binding perangkat ($conflictType).",
                            metadataJson = DeviceAuditActions.bindingConflictMetadataJson(
                                requestedProductId = productId,
                                requestedTenantId = tenantId,
                                requestedDeviceId = deviceId,
                                existing = conflicting,
                                validatedRequestId = validatedRequestId,
                                conflictType = conflictType,
                            ),
                        ),
                    ),
                )
            }

            val now = clockEpochMs()
            val newDevice = Device(
                id = idGenerator(),
                deviceId = deviceId,
                productId = productId,
                tenantId = tenantId,
                deviceLabel = label,
                appVersion = appVersion,
                contractVersion = contractVersion,
                status = DeviceStatus.PENDING,
                firstSeenAt = now,
                authorizedAt = null,
                revokedAt = null,
                createdAt = now,
                updatedAt = now,
                signingPublicKeySpkiB64 = request.signingPublicKeySpkiB64,
            )

            val inserted = when (val res = deviceRepository.insertIgnore(newDevice)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (!inserted) {
                val existing = when (val res = deviceRepository.getByBindingTuple(productId, tenantId, deviceId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@runInTransaction res
                } ?: return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Konflik registrasi perangkat; silakan ulangi resolve."),
                )
                val requestedSigningKey = request.signingPublicKeySpkiB64
                if (requestedSigningKey != null &&
                    existing.signingPublicKeySpkiB64 != null &&
                    existing.signingPublicKeySpkiB64 != requestedSigningKey
                ) {
                    return@runInTransaction DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BINDING_MISMATCH,
                            "Kunci identitas perangkat berbeda dari kunci yang sudah terikat. Lakukan pemindahan perangkat resmi.",
                            "deviceSigningKey",
                        ),
                    )
                }
                val pinnedExisting = if (requestedSigningKey != null && existing.signingPublicKeySpkiB64 == null) {
                    existing.copy(signingPublicKeySpkiB64 = requestedSigningKey, updatedAt = clockEpochMs()).also {
                        val updateResult = deviceRepository.update(it)
                        if (updateResult is DomainResult.Failure) return@runInTransaction updateResult
                    }
                } else {
                    existing
                }
                return@runInTransaction DomainResult.Success(
                    Outcome.Resolved(RegisterOrResolveDeviceResponse(pinnedExisting, resolvedExisting = true)),
                )
            }

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.SYSTEM,
                        actorId = DeviceAuditActions.SYSTEM_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_REGISTERED_FROM_PRODUCT_REQUEST,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = newDevice.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Perangkat didaftarkan dari QR Request produk tervalidasi (status awal PENDING).",
                        metadataJson = DeviceAuditActions.registerMetadataJson(newDevice, validatedRequestId),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = newDevice.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.REGISTERED,
                    previousStatus = null,
                    newStatus = DeviceStatus.PENDING,
                    reason = "Registrasi perangkat dari QR Request tervalidasi ($validatedRequestId).",
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(
                Outcome.Resolved(RegisterOrResolveDeviceResponse(newDevice, resolvedExisting = false)),
            )
        }

        return when (txResult) {
            is DomainResult.Failure -> txResult
            is DomainResult.Success -> when (val outcome = txResult.value) {
                is Outcome.Resolved -> DomainResult.Success(outcome.response)
                is Outcome.Conflict -> {
                    // Catat audit konflik di luar transaksi yang selesai agar FAILURE tetap ter-commit.
                    auditService.record(outcome.auditRequest)
                    DomainResult.Failure(outcome.error)
                }
            }
        }
    }
}

class AuthorizeDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "otorisasi perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "otorisasi perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            val eligible = DeviceValidator.validateEligibleForAuthorization(device)
            if (eligible is DomainResult.Failure) return@runInTransaction eligible

            if (device.status == DeviceStatus.ACTIVE) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat sudah berstatus ACTIVE."),
                )
            }

            val product = when (val res = productRepository.getByProductId(device.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val (_, activeTenant) = when (
                val res = DeviceRegistryPolicy.validateActiveBindingContext(product, tenant, device.productId, device.tenantId)
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val activeCount = when (val res = deviceRepository.countActiveByBinding(device.productId, device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val quota = evaluateTenantQuota(
                tenant = activeTenant,
                subscriptionRepository = subscriptionRepository,
                planRepository = planRepository,
                currentActiveCount = activeCount,
                projectedActiveCount = activeCount + 1,
                nowEpochMs = now,
            ) ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal membaca data langganan/paket untuk validasi kuota."),
            )

            val allowedQuota = when (quota) {
                is DeviceQuotaDecision.Allowed -> quota
                is DeviceQuotaDecision.Exceeded -> return@runInTransaction DomainResult.Failure(quota.error)
                is DeviceQuotaDecision.Unavailable -> return@runInTransaction DomainResult.Failure(quota.error)
            }

            val updated = device.copy(
                status = DeviceStatus.ACTIVE,
                authorizedAt = now,
                updatedAt = now,
            )
            val updateRes = deviceRepository.update(updated)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_AUTHORIZED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = updated.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.statusChangeMetadataJson(
                            before = device,
                            after = updated,
                            reauthenticated = true,
                            activeCount = allowedQuota.projectedActiveCount,
                            maxDevices = allowedQuota.maxDevices,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = updated.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.AUTHORIZED,
                    previousStatus = device.status,
                    newStatus = DeviceStatus.ACTIVE,
                    reason = trimmedReason,
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(updated)
        }
    }
}

class SuspendDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "menangguhkan perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "penangguhan perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            if (device.status == DeviceStatus.REVOKED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat REVOKED tidak dapat ditangguhkan."),
                )
            }
            if (device.status == DeviceStatus.REJECTED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat REJECTED tidak dapat ditangguhkan."),
                )
            }
            if (device.status == DeviceStatus.SUSPENDED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat sudah berstatus SUSPENDED."),
                )
            }

            val product = when (val res = productRepository.getByProductId(device.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (product == null || tenant == null || tenant.productId != product.productId) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.BINDING_MISMATCH, "Binding produk/tenant perangkat tidak valid."),
                )
            }

            val updated = device.copy(
                status = DeviceStatus.SUSPENDED,
                updatedAt = now,
            )
            val updateRes = deviceRepository.update(updated)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_SUSPENDED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = updated.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.statusChangeMetadataJson(
                            before = device,
                            after = updated,
                            reauthenticated = true,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = updated.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.SUSPENDED,
                    previousStatus = device.status,
                    newStatus = DeviceStatus.SUSPENDED,
                    reason = trimmedReason,
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(updated)
        }
    }
}

class RevokeDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "mencabut otorisasi perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "pencabutan perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            if (device.status == DeviceStatus.REVOKED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat sudah berstatus REVOKED."),
                )
            }
            if (device.status == DeviceStatus.REJECTED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Perangkat berstatus REJECTED tidak dapat dicabut; gunakan hapus perangkat bila diperlukan."),
                )
            }

            val product = when (val res = productRepository.getByProductId(device.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (product == null || tenant == null || tenant.productId != product.productId) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.BINDING_MISMATCH, "Binding produk/tenant perangkat tidak valid."),
                )
            }

            val updated = device.copy(
                status = DeviceStatus.REVOKED,
                revokedAt = now,
                updatedAt = now,
            )
            val updateRes = deviceRepository.update(updated)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_REVOKED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = updated.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.statusChangeMetadataJson(
                            before = device,
                            after = updated,
                            reauthenticated = true,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = updated.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.REVOKED,
                    previousStatus = device.status,
                    newStatus = DeviceStatus.REVOKED,
                    reason = trimmedReason,
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(updated)
        }
    }
}

/**
 * Memindahkan otorisasi dari source device ke target device dalam SATU transaksi atomik:
 * 1. Validasi source device.
 * 2. Validasi target device (tidak boleh terikat tenant/produk lain atau REVOKED/SUSPENDED).
 * 3. Validasi product & tenant aktif dengan binding cocok.
 * 4. Validasi kuota `max_devices` dan entitlement aktual (fail-closed).
 * 5. Cabut otorisasi source (`REVOKED`, `revokedAt`).
 * 6. Daftarkan atau otorisasi target (`ACTIVE`, `authorizedAt`).
 * 7. Catat audit transfer (`DEVICE_TRANSFERRED`).
 * 8. Catat histori source (`TRANSFERRED`, `related_device_id_ref = target.id`, `audit_id`).
 * 9. Catat histori target (`TRANSFERRED`, `related_device_id_ref = source.id`, `audit_id`).
 * 10. Commit — kegagalan pada langkah mana pun me-rollback seluruh perubahan.
 */
class TransferDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        request: TransferDeviceRequest,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<TransferDeviceResult> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "transfer perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(request.reason, "transfer perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val targetDeviceId = when (val res = DeviceRegistryPolicy.normalizeAndValidateDeviceId(request.targetDeviceId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val targetLabel = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.targetDeviceLabel, DeviceRegistryPolicy.MAX_LABEL_LENGTH, "targetDeviceLabel")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val targetAppVersion = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.targetAppVersion, DeviceRegistryPolicy.MAX_VERSION_LENGTH, "targetAppVersion")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val targetContractVersion = when (
            val res = DeviceRegistryPolicy.normalizeOptionalField(request.targetContractVersion, DeviceRegistryPolicy.MAX_VERSION_LENGTH, "targetContractVersion")
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            // 1. Validasi source device.
            val source = when (val res = deviceRepository.getById(request.sourceDeviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat asal tidak ditemukan.", "sourceDeviceInternalId"),
            )

            if (source.status == DeviceStatus.REVOKED || source.status == DeviceStatus.REJECTED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.DEVICE_NOT_AUTHORIZED,
                        "Perangkat asal berstatus ${source.status.name} dan tidak dapat ditransfer.",
                        "sourceDeviceInternalId",
                    ),
                )
            }
            if (source.deviceId == targetDeviceId) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Perangkat tujuan harus berbeda dari perangkat asal.",
                        "targetDeviceId",
                    ),
                )
            }

            // 2. Validasi target device tidak terikat pada tenant/produk lain dan layak diotorisasi.
            val allTargetBindings = when (val res = deviceRepository.getAllByDeviceId(targetDeviceId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val foreignBinding = allTargetBindings.firstOrNull {
                it.productId != source.productId || it.tenantId != source.tenantId
            }
            if (foreignBinding != null) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BINDING_MISMATCH,
                        "Perangkat tujuan sudah terikat pada produk/tenant lain (${foreignBinding.productId}/${foreignBinding.tenantId}).",
                        "targetDeviceId",
                    ),
                )
            }
            val existingTarget = allTargetBindings.firstOrNull {
                it.productId == source.productId && it.tenantId == source.tenantId
            }
            if (existingTarget != null) {
                val eligibleTarget = DeviceValidator.validateEligibleForAuthorization(existingTarget)
                if (eligibleTarget is DomainResult.Failure) return@runInTransaction eligibleTarget
                if (existingTarget.status == DeviceStatus.ACTIVE) {
                    return@runInTransaction DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Perangkat tujuan sudah berstatus ACTIVE.",
                            "targetDeviceId",
                        ),
                    )
                }
            }

            // 3. Validasi product & tenant aktif dengan binding cocok.
            val product = when (val res = productRepository.getByProductId(source.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(source.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val (_, activeTenant) = when (
                val res = DeviceRegistryPolicy.validateActiveBindingContext(product, tenant, source.productId, source.tenantId)
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            // 4. Validasi batas perangkat aktif (max_devices) dan entitlement.
            val activeCount = when (val res = deviceRepository.countActiveByBinding(source.productId, source.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val sourceWasActive = source.status == DeviceStatus.ACTIVE
            val projectedActiveCount = if (sourceWasActive) activeCount else activeCount + 1
            val quota = evaluateTenantQuota(
                tenant = activeTenant,
                subscriptionRepository = subscriptionRepository,
                planRepository = planRepository,
                currentActiveCount = activeCount,
                projectedActiveCount = projectedActiveCount,
                nowEpochMs = now,
            ) ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal membaca data langganan/paket untuk validasi kuota."),
            )
            val allowedQuota = when (quota) {
                is DeviceQuotaDecision.Allowed -> quota
                is DeviceQuotaDecision.Exceeded -> return@runInTransaction DomainResult.Failure(quota.error)
                is DeviceQuotaDecision.Unavailable -> return@runInTransaction DomainResult.Failure(quota.error)
            }

            // 5. Cabut otorisasi source.
            val revokedSource = source.copy(
                status = DeviceStatus.REVOKED,
                revokedAt = now,
                updatedAt = now,
            )
            val sourceUpdateRes = deviceRepository.update(revokedSource)
            if (sourceUpdateRes is DomainResult.Failure) return@runInTransaction sourceUpdateRes

            // 6. Daftarkan atau otorisasi target.
            val targetPreviousStatus = existingTarget?.status
            val authorizedTarget = if (existingTarget == null) {
                val createdTarget = Device(
                    id = idGenerator(),
                    deviceId = targetDeviceId,
                    productId = source.productId,
                    tenantId = source.tenantId,
                    deviceLabel = targetLabel,
                    appVersion = targetAppVersion,
                    contractVersion = targetContractVersion,
                    status = DeviceStatus.ACTIVE,
                    firstSeenAt = now,
                    authorizedAt = now,
                    revokedAt = null,
                    createdAt = now,
                    updatedAt = now,
                )
                val insertRes = deviceRepository.create(createdTarget)
                if (insertRes is DomainResult.Failure) return@runInTransaction insertRes
                createdTarget
            } else {
                val updatedTarget = existingTarget.copy(
                    deviceLabel = targetLabel ?: existingTarget.deviceLabel,
                    appVersion = targetAppVersion ?: existingTarget.appVersion,
                    contractVersion = targetContractVersion ?: existingTarget.contractVersion,
                    status = DeviceStatus.ACTIVE,
                    authorizedAt = now,
                    updatedAt = now,
                )
                val updateRes = deviceRepository.update(updatedTarget)
                if (updateRes is DomainResult.Failure) return@runInTransaction updateRes
                updatedTarget
            }

            // 7. Catat audit transfer di dalam transaksi yang sama agar audit_id FK valid dan atomik.
            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_TRANSFERRED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = revokedSource.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.transferMetadataJson(
                            sourceBefore = source,
                            sourceAfter = revokedSource,
                            targetBeforeStatus = targetPreviousStatus,
                            targetAfter = authorizedTarget,
                            activeCountAfter = allowedQuota.projectedActiveCount,
                            maxDevices = allowedQuota.maxDevices,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            // 8. Catat histori source dengan action TRANSFERRED dan related_device_id_ref = target.id.
            val sourceHistory = DeviceBindingHistory(
                id = idGenerator(),
                deviceIdRef = revokedSource.id,
                relatedDeviceIdRef = authorizedTarget.id,
                action = DeviceBindingAction.TRANSFERRED,
                previousStatus = source.status,
                newStatus = DeviceStatus.REVOKED,
                reason = trimmedReason,
                occurredAt = now,
                auditId = auditEvent.id,
            )
            val sourceHistRes = deviceRepository.recordBindingHistory(sourceHistory)
            if (sourceHistRes is DomainResult.Failure) return@runInTransaction sourceHistRes

            // 9. Catat histori target yang saling terhubung dengan source.
            val targetHistory = DeviceBindingHistory(
                id = idGenerator(),
                deviceIdRef = authorizedTarget.id,
                relatedDeviceIdRef = revokedSource.id,
                action = DeviceBindingAction.TRANSFERRED,
                previousStatus = targetPreviousStatus,
                newStatus = DeviceStatus.ACTIVE,
                reason = trimmedReason,
                occurredAt = now,
                auditId = auditEvent.id,
            )
            val targetHistRes = deviceRepository.recordBindingHistory(targetHistory)
            if (targetHistRes is DomainResult.Failure) return@runInTransaction targetHistRes

            // 10. Sukses atomik.
            DomainResult.Success(
                TransferDeviceResult(
                    sourceDevice = revokedSource,
                    targetDevice = authorizedTarget,
                    sourceHistory = sourceHistory,
                    targetHistory = targetHistory,
                    auditEventId = auditEvent.eventId,
                ),
            )
        }
    }
}

/**
 * Memulihkan perangkat berstatus `REVOKED` menjadi `ACTIVE` tanpa QR Request/Response baru (T07-A).
 *
 * Mempertahankan seluruh identitas perangkat (`id`, `deviceId`, `productId`, `tenantId`,
 * `signingPublicKeySpkiB64`) serta riwayat revoke dan `revokedAt` sebelumnya.
 */
class RecoverRevokedDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "pemulihan perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "pemulihan perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            if (device.status != DeviceStatus.REVOKED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Hanya perangkat berstatus REVOKED yang dapat dipulihkan (status saat ini: ${device.status.name}).",
                        "status",
                    ),
                )
            }

            val product = when (val res = productRepository.getByProductId(device.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val (_, activeTenant) = when (
                val res = DeviceRegistryPolicy.validateActiveBindingContext(
                    product = product,
                    tenant = tenant,
                    expectedProductId = device.productId,
                    expectedTenantId = device.tenantId,
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val sameDeviceBindings = when (val res = deviceRepository.getAllByDeviceId(device.deviceId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val bindingConflict = sameDeviceBindings.firstOrNull { other ->
                other.id != device.id && (
                    other.productId != device.productId ||
                        other.tenantId != device.tenantId ||
                        other.status == DeviceStatus.ACTIVE
                    )
            }
            if (bindingConflict != null) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BINDING_MISMATCH,
                        message = "Terdapat konflik binding untuk device_id ${device.deviceId} (${bindingConflict.productId}/${bindingConflict.tenantId}); pemulihan ditolak.",
                        field = "deviceId",
                    ),
                )
            }

            val activeCount = when (val res = deviceRepository.countActiveByBinding(device.productId, device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val quota = evaluateTenantQuota(
                tenant = activeTenant,
                subscriptionRepository = subscriptionRepository,
                planRepository = planRepository,
                currentActiveCount = activeCount,
                projectedActiveCount = activeCount + 1,
                nowEpochMs = now,
            ) ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Gagal membaca data langganan/paket untuk validasi kuota."),
            )

            val allowedQuota = when (quota) {
                is DeviceQuotaDecision.Allowed -> quota
                is DeviceQuotaDecision.Exceeded -> return@runInTransaction DomainResult.Failure(quota.error)
                is DeviceQuotaDecision.Unavailable -> return@runInTransaction DomainResult.Failure(quota.error)
            }

            // Pertahankan id, deviceId, productId, tenantId, signingPublicKeySpkiB64, dan revokedAt historis.
            val recovered = device.copy(
                status = DeviceStatus.ACTIVE,
                authorizedAt = now,
                updatedAt = now,
            )
            val updateRes = deviceRepository.update(recovered)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_RECOVERED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = recovered.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.statusChangeMetadataJson(
                            before = device,
                            after = recovered,
                            reauthenticated = true,
                            activeCount = allowedQuota.projectedActiveCount,
                            maxDevices = allowedQuota.maxDevices,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = recovered.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.REACTIVATED,
                    previousStatus = DeviceStatus.REVOKED,
                    newStatus = DeviceStatus.ACTIVE,
                    reason = trimmedReason,
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(recovered)
        }
    }
}

/**
 * Menolak pendaftaran perangkat berstatus `PENDING` menjadi `REJECTED` (T07-A).
 */
class RejectDeviceUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val deviceRepository: DeviceRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "penolakan perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "penolakan perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            if (device.status != DeviceStatus.PENDING) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Hanya perangkat berstatus PENDING yang dapat ditolak (status saat ini: ${device.status.name}).",
                        "status",
                    ),
                )
            }

            val product = when (val res = productRepository.getByProductId(device.productId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            val tenant = when (val res = tenantRepository.getByTenantId(device.tenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (product == null ||
                tenant == null ||
                tenant.productId != product.productId ||
                device.tenantId != tenant.tenantId
            ) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.BINDING_MISMATCH, "Binding produk/tenant perangkat tidak valid."),
                )
            }

            val rejected = device.copy(
                status = DeviceStatus.REJECTED,
                updatedAt = now,
            )
            val updateRes = deviceRepository.update(rejected)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditEvent = when (
                val res = auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                        action = DeviceAuditActions.DEVICE_REJECTED,
                        entityType = DeviceAuditActions.ENTITY_DEVICES,
                        entityId = rejected.id,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = DeviceAuditActions.statusChangeMetadataJson(
                            before = device,
                            after = rejected,
                            reauthenticated = true,
                        ),
                    ),
                )
            ) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }

            val historyRes = deviceRepository.recordBindingHistory(
                DeviceBindingHistory(
                    id = idGenerator(),
                    deviceIdRef = rejected.id,
                    relatedDeviceIdRef = null,
                    action = DeviceBindingAction.REJECTED,
                    previousStatus = DeviceStatus.PENDING,
                    newStatus = DeviceStatus.REJECTED,
                    reason = trimmedReason,
                    occurredAt = now,
                    auditId = auditEvent.id,
                ),
            )
            if (historyRes is DomainResult.Failure) return@runInTransaction historyRes

            DomainResult.Success(rejected)
        }
    }
}

/**
 * Menghapus rekaman perangkat berstatus `REJECTED` beserta histori binding miliknya sendiri
 * secara terkontrol dalam satu transaksi Room, sambil mempertahankan `audit_events` dan entitas lain (T07-A).
 */
class DeleteRejectedDeviceUseCase(
    private val deviceRepository: DeviceRepository,
    private val licenseRepository: LicenseRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        deviceInternalId: String,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<Device> {
        val now = clockEpochMs()
        val reauthCheck = DeviceRegistryPolicy.requireReauthentication(reauthProof, now, "penghapusan perangkat")
        if (reauthCheck is DomainResult.Failure) return reauthCheck

        val trimmedReason = when (val res = DeviceRegistryPolicy.requireReason(reason, "penghapusan perangkat")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        return transactionRunner.runInTransaction {
            val device = when (val res = deviceRepository.getById(deviceInternalId.trim())) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            } ?: return@runInTransaction DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan."),
            )

            if (device.status != DeviceStatus.REJECTED) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Hanya perangkat berstatus REJECTED yang dapat dihapus (status saat ini: ${device.status.name}).",
                        "status",
                    ),
                )
            }

            val licenseCount = when (val res = licenseRepository.countLicensesForDevice(device.id)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (licenseCount > 0) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Perangkat memiliki $licenseCount rekaman lisensi terikat sehingga tidak dapat dihapus.",
                        "licenseRecords",
                    ),
                )
            }

            val incomingRefs = when (val res = deviceRepository.countIncomingBindingHistoryReferences(device.id)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (incomingRefs > 0) {
                return@runInTransaction DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Perangkat masih dirujuk pada $incomingRefs histori transfer perangkat lain sehingga tidak dapat dihapus.",
                        "bindingHistory",
                    ),
                )
            }

            val auditRes = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = DeviceAuditActions.ADMIN_ACTOR_ID,
                    action = DeviceAuditActions.DEVICE_DELETED,
                    entityType = DeviceAuditActions.ENTITY_DEVICES,
                    entityId = device.id,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = DeviceAuditActions.deletedMetadataJson(
                        device = device,
                        reason = trimmedReason,
                    ),
                ),
            )
            if (auditRes is DomainResult.Failure) return@runInTransaction auditRes

            val deleteHistoryRes = deviceRepository.deleteOwnBindingHistory(device.id)
            if (deleteHistoryRes is DomainResult.Failure) return@runInTransaction deleteHistoryRes

            val deleteDeviceRes = deviceRepository.deleteById(device.id)
            if (deleteDeviceRes is DomainResult.Failure) return@runInTransaction deleteDeviceRes

            DomainResult.Success(device)
        }
    }
}

private suspend fun evaluateTenantQuota(
    tenant: Tenant,
    subscriptionRepository: SubscriptionRepository,
    planRepository: PlanRepository,
    currentActiveCount: Int,
    projectedActiveCount: Int,
    nowEpochMs: Long,
): DeviceQuotaDecision? {
    val subs = when (val res = subscriptionRepository.getByProductAndTenant(tenant.productId, tenant.tenantId)) {
        is DomainResult.Success -> res.value
        is DomainResult.Failure -> return null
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
                val entitlements = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return null
                }
                entitlementsByPlanId[plan.id] = entitlements
            }
        }
    }
    return DeviceRegistryPolicy.evaluateDeviceQuota(
        tenant = tenant,
        subscriptions = subs,
        plansById = plansById,
        entitlementsByPlanId = entitlementsByPlanId,
        currentActiveDevices = currentActiveCount,
        projectedActiveCount = projectedActiveCount,
        nowEpochMs = nowEpochMs,
    )
}

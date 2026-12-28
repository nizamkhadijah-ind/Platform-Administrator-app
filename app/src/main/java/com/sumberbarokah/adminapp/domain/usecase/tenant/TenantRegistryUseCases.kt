package com.sumberbarokah.adminapp.domain.usecase.tenant

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import com.sumberbarokah.adminapp.domain.usecase.common.TenantValidator
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class CreateOrResolveTenantFromProductRequest(
    val productId: String,
    val tenantId: String,
    val customerModel: CustomerModel,
    val displayName: String,
    val ownerName: String? = null,
    val contactPhone: String? = null,
    val email: String? = null,
    val businessReference: String? = null,
    val notes: String? = null,
    val validatedRequestId: String,
)

data class CreateOrResolveTenantResponse(
    val centralBusinessId: String,
    val tenantId: String,
    val productId: String,
    val customerModel: CustomerModel,
    val status: TenantStatus,
    val createdAt: Long,
    val resolvedExisting: Boolean,
)

data class TenantDetail(
    val tenant: Tenant,
    val product: Product?,
    val relatedCounts: TenantRelatedCounts,
    val allowedRightDomains: Set<RightDomain>,
    val canUseSubscription: Boolean,
    val canUseCredit: Boolean,
)

data class UpdateTenantMetadataRequest(
    val centralBusinessId: String,
    val displayName: String,
    val ownerName: String? = null,
    val contactPhone: String? = null,
    val email: String? = null,
    val businessReference: String? = null,
    val notes: String? = null,
    val reason: String,
)

class ObserveTenantsUseCase(
    private val tenantRepository: TenantRepository,
) {
    operator fun invoke(): Flow<List<Tenant>> = tenantRepository.observeAll()
}

class GetTenantDetailUseCase(
    private val tenantRepository: TenantRepository,
    private val productRepository: ProductRepository,
) {
    suspend operator fun invoke(centralBusinessId: String): DomainResult<TenantDetail> {
        val tenant = when (val res = tenantRepository.getById(centralBusinessId.trim())) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return DomainResult.Failure(
            DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan."),
        )

        val product = when (val res = productRepository.getByProductId(tenant.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val counts = when (val res = tenantRepository.getRelatedCounts(tenant.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val allowedDomains = EntitlementBoundary.allowedRightDomains(tenant.customerModel)
        return DomainResult.Success(
            TenantDetail(
                tenant = tenant,
                product = product,
                relatedCounts = counts,
                allowedRightDomains = allowedDomains,
                canUseSubscription = EntitlementBoundary.canUseSubscription(tenant.customerModel),
                canUseCredit = EntitlementBoundary.canUseCredit(tenant.customerModel),
            ),
        )
    }
}

/**
 * Kontrak internal sesuai docs/05-API-CONTRACT.md §3.2.
 *
 * Hanya boleh dipanggil oleh alur QR Request produk yang telah lolos parser, expiry, challenge,
 * dan replay validation (T12). Tidak diekspos sebagai form UI.
 *
 * - `tenantId` wajib UUID valid milik aplikasi produk dan tidak pernah dibuat ulang/diganti Admin App.
 * - `centralBusinessId` (`tenants.id`) dibuat internal terpisah oleh Admin App.
 * - Pasangan `productId + tenantId` di-resolve secara idempotent; retry tidak menduplikasi row.
 * - Konflik `productId` atau `customerModel` ditolak sebagai `CONFLICT` dan diaudit (ter-commit).
 */
class CreateOrResolveTenantFromProductRequestUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private sealed interface ResolutionOutcome {
        data class Resolved(val response: CreateOrResolveTenantResponse) : ResolutionOutcome
        data class Conflict(
            val error: DomainError,
            val conflictAuditRequest: AuditRecordRequest,
        ) : ResolutionOutcome
    }

    suspend operator fun invoke(
        request: CreateOrResolveTenantFromProductRequest,
    ): DomainResult<CreateOrResolveTenantResponse> {
        val normalizedProductId = request.productId.trim().uppercase()
        val normalizedTenantId = when (val res = TenantRegistryPolicy.normalizeAndValidateTenantUuid(request.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val validatedRequestId = when (val res = TenantRegistryPolicy.validateValidatedRequestId(request.validatedRequestId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val metadata = when (
            val res = TenantRegistryPolicy.validateMetadataFields(
                displayName = request.displayName,
                ownerName = request.ownerName,
                contactPhone = request.contactPhone,
                email = request.email,
                businessReference = request.businessReference,
                notes = request.notes,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val product = when (val res = productRepository.getByProductId(normalizedProductId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val eligibleProduct = when (val res = TenantRegistryPolicy.validateProductEligibleForQrRegistration(product)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        if (!EntitlementBoundary.isCustomerModelAllowed(eligibleProduct.productId, request.customerModel)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Model pelanggan ${request.customerModel.name} tidak valid untuk produk ${eligibleProduct.productId}.",
                    field = "customerModel",
                ),
            )
        }

        val txOutcome = transactionRunner.runInTransaction<ResolutionOutcome> {
            val existing = when (val res = tenantRepository.getByTenantId(normalizedTenantId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return@runInTransaction res
            }
            if (existing != null) {
                return@runInTransaction DomainResult.Success(
                    evaluateExisting(existing, eligibleProduct.productId, request.customerModel, validatedRequestId),
                )
            }

            val now = clockEpochMs()
            val candidateCentralId = generateDistinctCentralId(normalizedTenantId)
            val newTenant = Tenant(
                id = candidateCentralId,
                tenantId = normalizedTenantId,
                productId = eligibleProduct.productId,
                customerModel = request.customerModel,
                displayName = metadata.displayName,
                ownerName = metadata.ownerName,
                contactPhone = metadata.contactPhone,
                email = metadata.email,
                businessReference = metadata.businessReference,
                status = TenantStatus.ACTIVE,
                notes = metadata.notes,
                createdAt = now,
                updatedAt = now,
            )

            // Validasi final domain terhadap produk aktual di dalam transaksi.
            val domainValidation = TenantValidator.validateForCreate(newTenant, eligibleProduct)
            if (domainValidation is DomainResult.Failure) return@runInTransaction domainValidation

            // insertIgnore menjamin aman terhadap race condition request bersamaan pada tenant_id unik.
            val inserted = when (val insertRes = tenantRepository.insertIgnore(newTenant)) {
                is DomainResult.Success -> insertRes.value
                is DomainResult.Failure -> return@runInTransaction insertRes
            }

            if (!inserted) {
                val winner = when (val res = tenantRepository.getByTenantId(normalizedTenantId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@runInTransaction res
                } ?: return@runInTransaction DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Konflik pembuatan tenant; silakan ulangi resolve."),
                )
                return@runInTransaction DomainResult.Success(
                    evaluateExisting(winner, eligibleProduct.productId, request.customerModel, validatedRequestId),
                )
            }

            val auditRes = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = TenantAuditActions.TENANT_CREATED_FROM_PRODUCT_REQUEST,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = newTenant.tenantId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Tenant dibuat dari QR Request produk tervalidasi.",
                    metadataJson = TenantAuditActions.createFromRequestMetadataJson(newTenant, validatedRequestId),
                ),
            )
            if (auditRes is DomainResult.Failure) return@runInTransaction auditRes

            DomainResult.Success(
                ResolutionOutcome.Resolved(
                    CreateOrResolveTenantResponse(
                        centralBusinessId = newTenant.id,
                        tenantId = newTenant.tenantId,
                        productId = newTenant.productId,
                        customerModel = newTenant.customerModel,
                        status = newTenant.status,
                        createdAt = newTenant.createdAt,
                        resolvedExisting = false,
                    ),
                ),
            )
        }

        return when (txOutcome) {
            is DomainResult.Failure -> txOutcome
            is DomainResult.Success -> when (val outcome = txOutcome.value) {
                is ResolutionOutcome.Resolved -> DomainResult.Success(outcome.response)
                is ResolutionOutcome.Conflict -> {
                    // Catat audit konflik di luar transaksi yang gagal agar event FAILURE tetap ter-commit.
                    auditService.record(outcome.conflictAuditRequest)
                    DomainResult.Failure(outcome.error)
                }
            }
        }
    }

    private fun evaluateExisting(
        existing: Tenant,
        requestedProductId: String,
        requestedCustomerModel: CustomerModel,
        validatedRequestId: String,
    ): ResolutionOutcome {
        if (existing.productId != requestedProductId) {
            val error = DomainError(
                code = DomainErrorCode.CONFLICT,
                message = "tenant_id sudah terdaftar pada produk ${existing.productId}, tidak dapat digabung ke $requestedProductId.",
                field = "productId",
            )
            return ResolutionOutcome.Conflict(
                error = error,
                conflictAuditRequest = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = TenantAuditActions.TENANT_IDENTITY_CONFLICT,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = existing.tenantId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Konflik product_id pada resolve tenant dari QR Request.",
                    metadataJson = TenantAuditActions.conflictMetadataJson(
                        tenantId = existing.tenantId,
                        requestedProductId = requestedProductId,
                        requestedCustomerModel = requestedCustomerModel,
                        existing = existing,
                        validatedRequestId = validatedRequestId,
                        conflictType = "PRODUCT_MISMATCH",
                    ),
                ),
            )
        }

        if (existing.customerModel != requestedCustomerModel) {
            val error = DomainError(
                code = DomainErrorCode.CONFLICT,
                message = "tenant_id sudah terdaftar dengan model ${existing.customerModel.name}, tidak cocok dengan ${requestedCustomerModel.name}.",
                field = "customerModel",
            )
            return ResolutionOutcome.Conflict(
                error = error,
                conflictAuditRequest = AuditRecordRequest(
                    actorType = AuditActorType.SYSTEM,
                    actorId = TenantAuditActions.SYSTEM_ACTOR_ID,
                    action = TenantAuditActions.TENANT_IDENTITY_CONFLICT,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = existing.tenantId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Konflik customer_model pada resolve tenant dari QR Request.",
                    metadataJson = TenantAuditActions.conflictMetadataJson(
                        tenantId = existing.tenantId,
                        requestedProductId = requestedProductId,
                        requestedCustomerModel = requestedCustomerModel,
                        existing = existing,
                        validatedRequestId = validatedRequestId,
                        conflictType = "CUSTOMER_MODEL_MISMATCH",
                    ),
                ),
            )
        }

        return ResolutionOutcome.Resolved(
            CreateOrResolveTenantResponse(
                centralBusinessId = existing.id,
                tenantId = existing.tenantId,
                productId = existing.productId,
                customerModel = existing.customerModel,
                status = existing.status,
                createdAt = existing.createdAt,
                resolvedExisting = true,
            ),
        )
    }

    private fun generateDistinctCentralId(productTenantId: String): String {
        var candidate = idGenerator().trim().lowercase()
        var attempts = 0
        while (candidate == productTenantId && attempts < 3) {
            candidate = UUID.randomUUID().toString()
            attempts++
        }
        return candidate
    }
}

class ChangeTenantStatusUseCase(
    private val tenantRepository: TenantRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        centralBusinessId: String,
        targetStatus: TenantStatus,
        reason: String,
    ): DomainResult<Tenant> {
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan perubahan status tenant wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = tenantRepository.getById(centralBusinessId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan."),
                )

                if (current.status == targetStatus) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Tenant sudah berstatus ${targetStatus.name}.",
                        ),
                    )
                }
                if (current.status == TenantStatus.CLOSED) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Tenant yang sudah CLOSED tidak dapat diaktifkan kembali tanpa prosedur khusus.",
                        ),
                    )
                }

                val updated = current.copy(
                    status = targetStatus,
                    updatedAt = clockEpochMs(),
                )
                when (val updateRes = tenantRepository.update(updated)) {
                    is DomainResult.Success -> DomainResult.Success(current to updated)
                    is DomainResult.Failure -> updateRes
                }
            },
            auditRequestBuilder = { (before, after) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = TenantAuditActions.ADMIN_ACTOR_ID,
                    action = TenantAuditActions.TENANT_STATUS_CHANGED,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = after.tenantId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = TenantAuditActions.statusChangeMetadataJson(before, after),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value.second)
            is DomainResult.Failure -> txResult
        }
    }
}

class UpdateTenantMetadataUseCase(
    private val tenantRepository: TenantRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: UpdateTenantMetadataRequest): DomainResult<Tenant> {
        val trimmedReason = request.reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan pembaruan metadata tenant wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val validated = when (
            val res = TenantRegistryPolicy.validateMetadataFields(
                displayName = request.displayName,
                ownerName = request.ownerName,
                contactPhone = request.contactPhone,
                email = request.email,
                businessReference = request.businessReference,
                notes = request.notes,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = tenantRepository.getById(request.centralBusinessId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan."),
                )

                val changedFields = mutableListOf<String>()
                if (current.displayName != validated.displayName) changedFields.add("displayName")
                if (current.ownerName != validated.ownerName) changedFields.add("ownerName")
                if (current.contactPhone != validated.contactPhone) changedFields.add("contactPhone")
                if (current.email != validated.email) changedFields.add("email")
                if (current.businessReference != validated.businessReference) changedFields.add("businessReference")
                if (current.notes != validated.notes) changedFields.add("notes")

                // tenant_id, centralBusinessId (id), product_id, dan customer_model tidak pernah diubah di sini.
                val updated = current.copy(
                    displayName = validated.displayName,
                    ownerName = validated.ownerName,
                    contactPhone = validated.contactPhone,
                    email = validated.email,
                    businessReference = validated.businessReference,
                    notes = validated.notes,
                    updatedAt = clockEpochMs(),
                )
                when (val updateRes = tenantRepository.update(updated)) {
                    is DomainResult.Success -> DomainResult.Success(Triple(current, updated, changedFields))
                    is DomainResult.Failure -> updateRes
                }
            },
            auditRequestBuilder = { (before, after, changedFields) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = TenantAuditActions.ADMIN_ACTOR_ID,
                    action = TenantAuditActions.TENANT_METADATA_UPDATED,
                    entityType = TenantAuditActions.ENTITY_TENANTS,
                    entityId = after.tenantId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = TenantAuditActions.metadataUpdateJson(before, after, changedFields),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value.second)
            is DomainResult.Failure -> txResult
        }
    }
}

/**
 * Penjaga domain untuk perubahan customer_model tenant (bukan form UI bebas):
 * menolak perubahan model pelanggan setelah ada histori subscription, credit, atau issuance.
 */
class ChangeTenantCustomerModelUseCase(
    private val tenantRepository: TenantRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    private sealed interface Outcome {
        data class Updated(val before: Tenant, val after: Tenant) : Outcome
        data class Blocked(
            val error: DomainError,
            val auditRequest: AuditRecordRequest,
        ) : Outcome
    }

    suspend operator fun invoke(
        centralBusinessId: String,
        newCustomerModel: CustomerModel,
        reason: String,
    ): DomainResult<Tenant> {
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan perubahan customer_model wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = tenantRepository.getById(centralBusinessId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan."),
                )

                if (current.customerModel == newCustomerModel) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Tenant sudah menggunakan model ${newCustomerModel.name}.",
                        ),
                    )
                }

                val counts = when (val res = tenantRepository.getRelatedCounts(current.tenantId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val check = TenantValidator.validateCustomerModelChange(
                    productId = current.productId,
                    currentModel = current.customerModel,
                    newModel = newCustomerModel,
                    hasLifecycleHistory = counts.hasLifecycleHistory,
                )
                if (check is DomainResult.Failure) {
                    if (check.error.code == DomainErrorCode.CONFLICT) {
                        return@executeWithAudit DomainResult.Success(
                            Outcome.Blocked(
                                error = check.error,
                                auditRequest = AuditRecordRequest(
                                    actorType = AuditActorType.ADMIN,
                                    actorId = TenantAuditActions.ADMIN_ACTOR_ID,
                                    action = TenantAuditActions.TENANT_CUSTOMER_MODEL_CHANGE_BLOCKED,
                                    entityType = TenantAuditActions.ENTITY_TENANTS,
                                    entityId = current.tenantId,
                                    outcome = AuditOutcome.FAILURE,
                                    reason = trimmedReason,
                                    metadataJson = TenantAuditActions.customerModelBlockedJson(
                                        tenant = current,
                                        requestedCustomerModel = newCustomerModel,
                                        lifecycleHistoryCount = counts.lifecycleHistoryCount,
                                    ),
                                ),
                            ),
                        )
                    }
                    return@executeWithAudit check
                }

                val updated = current.copy(
                    customerModel = newCustomerModel,
                    updatedAt = clockEpochMs(),
                )
                when (val updateRes = tenantRepository.update(updated)) {
                    is DomainResult.Success -> DomainResult.Success(Outcome.Updated(before = current, after = updated))
                    is DomainResult.Failure -> updateRes
                }
            },
            auditRequestBuilder = { outcome ->
                when (outcome) {
                    is Outcome.Blocked -> outcome.auditRequest
                    is Outcome.Updated -> AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = TenantAuditActions.ADMIN_ACTOR_ID,
                        action = TenantAuditActions.TENANT_CUSTOMER_MODEL_CHANGED,
                        entityType = TenantAuditActions.ENTITY_TENANTS,
                        entityId = outcome.after.tenantId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = trimmedReason,
                        metadataJson = TenantAuditActions.customerModelChangeJson(
                            before = outcome.before,
                            after = outcome.after,
                        ),
                    )
                }
            },
        )

        return when (txResult) {
            is DomainResult.Failure -> txResult
            is DomainResult.Success -> when (val outcome = txResult.value.value) {
                is Outcome.Updated -> DomainResult.Success(outcome.after)
                is Outcome.Blocked -> DomainResult.Failure(outcome.error)
            }
        }
    }
}

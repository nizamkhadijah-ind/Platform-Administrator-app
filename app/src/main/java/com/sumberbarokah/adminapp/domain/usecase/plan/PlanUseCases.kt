package com.sumberbarokah.adminapp.domain.usecase.plan

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanRelatedCounts
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class PlanDetail(
    val plan: Plan,
    val product: Product?,
    val entitlements: List<PlanEntitlement>,
    val relatedCounts: PlanRelatedCounts,
)

data class CreatePlanRequest(
    val productId: String,
    val planId: String,
    val name: String,
    val priceAmount: Long,
    val currency: String = "IDR",
    val durationDays: Int?,
    val planType: PlanType,
    val graceDays: Int,
    val maxDevices: Int?,
    val initialEntitlements: List<Pair<String, String>> = emptyList(),
)

data class UpdatePlanRequest(
    val id: String,
    val name: String,
    val priceAmount: Long,
    val currency: String = "IDR",
    val durationDays: Int?,
    val planType: PlanType,
    val graceDays: Int,
    val maxDevices: Int?,
    val reason: String,
)

data class SetPlanStatusRequest(
    val id: String,
    val newStatus: PlanStatus,
    val reason: String,
)

data class AddPlanEntitlementRequest(
    val planIdRef: String,
    val entitlementKey: String,
    val entitlementValue: String,
    val reason: String,
)

data class UpdatePlanEntitlementRequest(
    val entitlementId: String,
    val entitlementValue: String,
    val reason: String,
)

data class RemovePlanEntitlementRequest(
    val entitlementId: String,
    val reason: String,
)

class ObservePlansUseCase(
    private val planRepository: PlanRepository,
) {
    operator fun invoke(): Flow<List<Plan>> = planRepository.observeAllPlans()
}

class GetPlanDetailUseCase(
    private val planRepository: PlanRepository,
    private val productRepository: ProductRepository,
) {
    suspend operator fun invoke(id: String): DomainResult<PlanDetail> {
        val plan = when (val res = planRepository.getById(id)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "id"),
            )
            is DomainResult.Failure -> return res
        }
        val product = when (val res = productRepository.getByProductId(plan.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val entitlements = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val counts = when (val res = planRepository.getRelatedCounts(plan.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        return DomainResult.Success(
            PlanDetail(
                plan = plan,
                product = product,
                entitlements = entitlements,
                relatedCounts = counts,
            ),
        )
    }
}

class CreatePlanUseCase(
    private val productRepository: ProductRepository,
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: CreatePlanRequest): DomainResult<Plan> {
        val planId = when (val res = PlanPolicy.normalizeAndValidatePlanId(request.planId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val name = when (val res = PlanPolicy.normalizeAndValidateName(request.name)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val currency = when (val res = PlanPolicy.normalizeAndValidateCurrency(request.currency)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val limitsCheck = PlanPolicy.validatePricingAndLimits(
            priceAmount = request.priceAmount,
            durationDays = request.durationDays,
            planType = request.planType,
            graceDays = request.graceDays,
            maxDevices = request.maxDevices,
        )
        if (limitsCheck is DomainResult.Failure) return limitsCheck

        val normalizedEntitlements = mutableListOf<Pair<String, String>>()
        val seenKeys = mutableSetOf<String>()
        for ((rawKey, rawVal) in request.initialEntitlements) {
            val pair = when (val res = PlanPolicy.normalizeAndValidateEntitlement(rawKey, rawVal)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            val lowerKey = pair.first.lowercase()
            if (!seenKeys.add(lowerKey)) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Key entitlement '${pair.first}' terduplikasi dalam paket.",
                        "entitlementKey",
                    ),
                )
            }
            normalizedEntitlements.add(pair)
        }

        val productIdTrimmed = request.productId.trim()
        val audited = auditService.executeWithAudit(
            mutation = {
                val product = when (val res = productRepository.getByProductId(productIdTrimmed)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (product == null) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Produk $productIdTrimmed tidak ditemukan.", "productId"),
                    )
                }
                val existing = when (val res = planRepository.getByPlanId(planId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existing != null) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Kode paket '$planId' sudah terdaftar. Gunakan kode unik lain.",
                            "planId",
                        ),
                    )
                }

                val now = clockEpochMs()
                val plan = Plan(
                    id = idGenerator(),
                    planId = planId,
                    productId = product.productId,
                    name = name,
                    priceAmount = request.priceAmount,
                    currency = currency,
                    durationDays = request.durationDays,
                    planType = request.planType,
                    status = PlanStatus.ACTIVE,
                    graceDays = request.graceDays,
                    maxDevices = request.maxDevices,
                    createdAt = now,
                    updatedAt = now,
                )
                val createRes = planRepository.createPlan(plan)
                if (createRes is DomainResult.Failure) return@executeWithAudit createRes

                for ((key, value) in normalizedEntitlements) {
                    val entitlement = PlanEntitlement(
                        id = idGenerator(),
                        planIdRef = plan.id,
                        entitlementKey = key,
                        entitlementValue = value,
                        createdAt = now,
                    )
                    val entRes = planRepository.addEntitlement(entitlement)
                    if (entRes is DomainResult.Failure) return@executeWithAudit entRes
                }
                DomainResult.Success(plan)
            },
            auditRequestBuilder = { created ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.PLAN_CREATED,
                    entityType = PlanAuditActions.ENTITY_PLANS,
                    entityId = created.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Pembuatan paket baru ${created.planId}",
                    metadataJson = PlanAuditActions.planCreatedMetadataJson(created),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value)
            is DomainResult.Failure -> audited
        }
    }
}

class UpdatePlanUseCase(
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: UpdatePlanRequest): DomainResult<Plan> {
        val name = when (val res = PlanPolicy.normalizeAndValidateName(request.name)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val currency = when (val res = PlanPolicy.normalizeAndValidateCurrency(request.currency)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reason = when (val res = PlanPolicy.requireReason(request.reason, "perubahan paket")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val limitsCheck = PlanPolicy.validatePricingAndLimits(
            priceAmount = request.priceAmount,
            durationDays = request.durationDays,
            planType = request.planType,
            graceDays = request.graceDays,
            maxDevices = request.maxDevices,
        )
        if (limitsCheck is DomainResult.Failure) return limitsCheck

        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = planRepository.getById(request.id)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "id"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val after = before.copy(
                    name = name,
                    priceAmount = request.priceAmount,
                    currency = currency,
                    durationDays = request.durationDays,
                    planType = request.planType,
                    graceDays = request.graceDays,
                    maxDevices = request.maxDevices,
                    updatedAt = clockEpochMs(),
                )
                val updateRes = planRepository.updatePlan(after)
                if (updateRes is DomainResult.Failure) return@executeWithAudit updateRes
                DomainResult.Success(before to after)
            },
            auditRequestBuilder = { (before, after) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.PLAN_UPDATED,
                    entityType = PlanAuditActions.ENTITY_PLANS,
                    entityId = after.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PlanAuditActions.planUpdatedMetadataJson(before, after),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.second)
            is DomainResult.Failure -> audited
        }
    }
}

class SetPlanStatusUseCase(
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: SetPlanStatusRequest): DomainResult<Plan> {
        val reason = when (val res = PlanPolicy.requireReason(request.reason, "perubahan status paket")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = planRepository.getById(request.id)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "id"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (before.status == request.newStatus) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Paket sudah berstatus ${request.newStatus.name}.",
                            "status",
                        ),
                    )
                }
                val after = before.copy(
                    status = request.newStatus,
                    updatedAt = clockEpochMs(),
                )
                val updateRes = planRepository.updatePlan(after)
                if (updateRes is DomainResult.Failure) return@executeWithAudit updateRes
                DomainResult.Success(before to after)
            },
            auditRequestBuilder = { (before, after) ->
                val action = if (after.status == PlanStatus.ACTIVE) {
                    PlanAuditActions.PLAN_ACTIVATED
                } else {
                    PlanAuditActions.PLAN_DEACTIVATED
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = action,
                    entityType = PlanAuditActions.ENTITY_PLANS,
                    entityId = after.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PlanAuditActions.planUpdatedMetadataJson(before, after),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.second)
            is DomainResult.Failure -> audited
        }
    }
}

class DeleteUnusedPlanUseCase(
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
) {
    suspend operator fun invoke(id: String, reason: String): DomainResult<Unit> {
        val validReason = when (val res = PlanPolicy.requireReason(reason, "penghapusan paket")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val plan = when (val res = planRepository.getById(id)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "id"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val counts = when (val res = planRepository.getRelatedCounts(plan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (counts.isInUse) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Paket '${plan.planId}' sudah dipakai oleh ${counts.subscriptionsCount} subscription dan ${counts.licenseRecordsCount} lisensi. Nonaktifkan paket saja.",
                            "id",
                        ),
                    )
                }
                val clearEntRes = planRepository.deleteEntitlementsByPlan(plan.id)
                if (clearEntRes is DomainResult.Failure) return@executeWithAudit clearEntRes
                val deleteRes = planRepository.deletePlan(plan.id)
                if (deleteRes is DomainResult.Failure) return@executeWithAudit deleteRes
                DomainResult.Success(plan)
            },
            auditRequestBuilder = { deleted ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.PLAN_DELETED,
                    entityType = PlanAuditActions.ENTITY_PLANS,
                    entityId = deleted.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = validReason,
                    metadataJson = PlanAuditActions.planDeletedMetadataJson(deleted),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(Unit)
            is DomainResult.Failure -> audited
        }
    }
}

class ManagePlanEntitlementsUseCase(
    private val planRepository: PlanRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend fun add(request: AddPlanEntitlementRequest): DomainResult<PlanEntitlement> {
        val (key, value) = when (val res = PlanPolicy.normalizeAndValidateEntitlement(request.entitlementKey, request.entitlementValue)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reason = when (val res = PlanPolicy.requireReason(request.reason, "penambahan entitlement")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val plan = when (val res = planRepository.getById(request.planIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "planIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val existingList = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existingList.any { it.entitlementKey.equals(key, ignoreCase = true) }) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Entitlement '$key' sudah ada pada paket '${plan.planId}'.",
                            "entitlementKey",
                        ),
                    )
                }
                val entitlement = PlanEntitlement(
                    id = idGenerator(),
                    planIdRef = plan.id,
                    entitlementKey = key,
                    entitlementValue = value,
                    createdAt = clockEpochMs(),
                )
                val addRes = planRepository.addEntitlement(entitlement)
                if (addRes is DomainResult.Failure) return@executeWithAudit addRes
                DomainResult.Success(plan to entitlement)
            },
            auditRequestBuilder = { (plan, added) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.ENTITLEMENT_ADDED,
                    entityType = PlanAuditActions.ENTITY_PLAN_ENTITLEMENTS,
                    entityId = plan.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PlanAuditActions.entitlementAddedMetadataJson(plan.planId, added),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.second)
            is DomainResult.Failure -> audited
        }
    }

    suspend fun update(request: UpdatePlanEntitlementRequest): DomainResult<PlanEntitlement> {
        val reason = when (val res = PlanPolicy.requireReason(request.reason, "perubahan entitlement")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = planRepository.getEntitlementById(request.entitlementId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Entitlement tidak ditemukan.", "entitlementId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val (_, validatedValue) = when (
                    val res = PlanPolicy.normalizeAndValidateEntitlement(before.entitlementKey, request.entitlementValue)
                ) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val plan = when (val res = planRepository.getById(before.planIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket untuk entitlement tidak ditemukan.", "planIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val after = before.copy(entitlementValue = validatedValue)
                val updRes = planRepository.updateEntitlement(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(Triple(plan, before, after))
            },
            auditRequestBuilder = { (plan, before, after) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.ENTITLEMENT_UPDATED,
                    entityType = PlanAuditActions.ENTITY_PLAN_ENTITLEMENTS,
                    entityId = plan.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PlanAuditActions.entitlementUpdatedMetadataJson(plan.planId, before, after),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.third)
            is DomainResult.Failure -> audited
        }
    }

    suspend fun remove(request: RemovePlanEntitlementRequest): DomainResult<Unit> {
        val reason = when (val res = PlanPolicy.requireReason(request.reason, "penghapusan entitlement")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = planRepository.getEntitlementById(request.entitlementId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Entitlement tidak ditemukan.", "entitlementId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val plan = when (val res = planRepository.getById(before.planIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket untuk entitlement tidak ditemukan.", "planIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val delRes = planRepository.deleteEntitlement(before.id)
                if (delRes is DomainResult.Failure) return@executeWithAudit delRes
                DomainResult.Success(plan to before)
            },
            auditRequestBuilder = { (plan, before) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PlanAuditActions.ADMIN_ACTOR_ID,
                    action = PlanAuditActions.ENTITLEMENT_REMOVED,
                    entityType = PlanAuditActions.ENTITY_PLAN_ENTITLEMENTS,
                    entityId = plan.planId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PlanAuditActions.entitlementRemovedMetadataJson(plan.planId, before),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(Unit)
            is DomainResult.Failure -> audited
        }
    }
}

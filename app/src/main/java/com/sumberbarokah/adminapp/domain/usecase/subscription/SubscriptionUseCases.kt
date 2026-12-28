package com.sumberbarokah.adminapp.domain.usecase.subscription

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class SubscriptionDetail(
    val subscription: Subscription,
    val product: Product?,
    val tenant: Tenant?,
    val plan: Plan?,
    val currentPlanEntitlements: List<PlanEntitlement>,
    val allowedNextStatuses: Set<SubscriptionStatus>,
)

data class ActivateSubscriptionRequest(
    val operationId: String,
    val tenantId: String,
    val planIdRef: String,
    val activationType: SubscriptionActivationType,
    val verifiedPaymentId: String? = null,
    val reason: String? = null,
    val autoRenew: Boolean = false,
)

data class ActivateSubscriptionResult(
    val subscription: Subscription,
    val plan: Plan,
    val entitlementSnapshot: List<PlanEntitlement>,
    val idempotentReplay: Boolean,
)

data class RenewSubscriptionRequest(
    val operationId: String,
    val subscriptionInternalId: String,
    val planIdRef: String? = null,
    val source: SubscriptionSource,
    val verifiedPaymentId: String? = null,
    val reason: String? = null,
)

data class RenewSubscriptionResult(
    val subscription: Subscription,
    val plan: Plan,
    val renewalMode: RenewalMode,
    val baseEpochMs: Long,
    val idempotentReplay: Boolean,
)

data class ChangeSubscriptionPlanRequest(
    val subscriptionInternalId: String,
    val newPlanIdRef: String,
    val recalculateExpiryFromStart: Boolean = false,
    val reason: String,
)

data class TransitionSubscriptionStatusRequest(
    val subscriptionInternalId: String,
    val targetStatus: SubscriptionStatus,
    val reason: String,
)

data class StatusEvaluationSummary(
    val evaluatedCount: Int,
    val transitionedToGraceCount: Int,
    val transitionedToExpiredCount: Int,
    val unchangedCount: Int,
)

class ObserveSubscriptionsUseCase(
    private val subscriptionRepository: SubscriptionRepository,
) {
    operator fun invoke(): Flow<List<Subscription>> = subscriptionRepository.observeAll()
}

class GetSubscriptionDetailUseCase(
    private val subscriptionRepository: SubscriptionRepository,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val planRepository: PlanRepository,
) {
    suspend operator fun invoke(id: String): DomainResult<SubscriptionDetail> {
        val subscription = when (val res = subscriptionRepository.getById(id)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan.", "id"),
            )
            is DomainResult.Failure -> return res
        }
        val product = when (val res = productRepository.getByProductId(subscription.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val tenant = when (val res = tenantRepository.getByTenantId(subscription.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val plan = when (val res = planRepository.getById(subscription.planIdRef)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val entitlements = if (plan != null) {
            when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
        } else {
            emptyList()
        }
        return DomainResult.Success(
            SubscriptionDetail(
                subscription = subscription,
                product = product,
                tenant = tenant,
                plan = plan,
                currentPlanEntitlements = entitlements,
                allowedNextStatuses = SubscriptionLifecyclePolicy.allowedTransitions(subscription.status),
            ),
        )
    }
}

class ActivateSubscriptionUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val planRepository: PlanRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val paymentRepository: PaymentRepository,
    private val auditRepository: AuditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: ActivateSubscriptionRequest): DomainResult<ActivateSubscriptionResult> {
        val operationId = when (val res = SubscriptionLifecyclePolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        // Cek idempotensi awal di luar mutasi jika request dengan operationId sama sudah sukses
        val replay = findPreviousActivationByOperationId(operationId)
        if (replay is DomainResult.Failure) return replay
        if (replay is DomainResult.Success && replay.value != null) {
            return replay.value
        }

        if (request.activationType == SubscriptionActivationType.ADMIN_ADJUSTMENT) {
            val reasonCheck = SubscriptionLifecyclePolicy.requireReason(
                request.reason.orEmpty(),
                "aktivasi penyesuaian admin",
            )
            if (reasonCheck is DomainResult.Failure) return reasonCheck
        }

        val normalizedPaymentId = request.verifiedPaymentId?.trim()?.takeIf { it.isNotEmpty() }
        if (request.activationType == SubscriptionActivationType.PAID && normalizedPaymentId == null) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Aktivasi berbayar memerlukan ID pembayaran berstatus VERIFIED.",
                    "verifiedPaymentId",
                ),
            )
        }

        val audited = auditService.executeWithAudit(
            mutation = {
                // Re-check idempotensi di dalam transaksi untuk mencegah race condition
                val replayInTx = findPreviousActivationByOperationId(operationId)
                if (replayInTx is DomainResult.Failure) return@executeWithAudit replayInTx
                if (replayInTx is DomainResult.Success && replayInTx.value != null) {
                    return@executeWithAudit replayInTx.value
                }

                val tenant = when (val res = tenantRepository.getByTenantId(request.tenantId.trim())) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                // Penegakan pemisahan model pelanggan: PERFUME_PARTNER_CREDIT DILARANG memperoleh subscription SaaS!
                val modelCheck = EntitlementBoundary.validateRightDomainUsage(
                    customerModel = tenant.customerModel,
                    targetDomain = RightDomain.SUBSCRIPTION,
                )
                if (modelCheck is DomainResult.Failure) return@executeWithAudit modelCheck

                val product = when (val res = productRepository.getByProductId(tenant.productId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Produk ${tenant.productId} tidak ditemukan.", "productId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val plan = when (val res = planRepository.getById(request.planIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan.", "planIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (plan.productId != product.productId || plan.productId != tenant.productId) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BINDING_MISMATCH,
                            "Paket '${plan.planId}' tidak cocok dengan produk tenant (${tenant.productId}).",
                            "planIdRef",
                        ),
                    )
                }
                if (plan.status != PlanStatus.ACTIVE) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Paket '${plan.planId}' sedang nonaktif dan tidak dapat dipakai untuk aktivasi baru.",
                            "planIdRef",
                        ),
                    )
                }

                when (request.activationType) {
                    SubscriptionActivationType.PAID -> {
                        if (plan.planType == PlanType.DEMO) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.VALIDATION_ERROR,
                                    "Paket DEMO tidak boleh diaktifkan sebagai pembayaran berbayar.",
                                    "activationType",
                                ),
                            )
                        }
                        val paymentCheck = verifyPaymentEligibility(
                            paymentRepository = paymentRepository,
                            paymentId = normalizedPaymentId!!,
                            expectedProductId = product.productId,
                            expectedTenantId = tenant.tenantId,
                        )
                        if (paymentCheck is DomainResult.Failure) return@executeWithAudit paymentCheck
                    }
                    SubscriptionActivationType.TRIAL -> {
                        if (plan.planType != PlanType.DEMO) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.VALIDATION_ERROR,
                                    "Aktivasi TRIAL hanya boleh menggunakan paket bertipe DEMO yang dikonfigurasi untuk produk ini.",
                                    "planIdRef",
                                ),
                            )
                        }
                        if (normalizedPaymentId != null) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.VALIDATION_ERROR,
                                    "Aktivasi DEMO/TRIAL tidak boleh ditautkan ke pembayaran.",
                                    "verifiedPaymentId",
                                ),
                            )
                        }
                    }
                    SubscriptionActivationType.ADMIN_ADJUSTMENT, SubscriptionActivationType.PENDING -> Unit
                }

                val now = clockEpochMs()
                val period = when (val res = SubscriptionLifecyclePolicy.calculateInitialPeriod(plan, now)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val entitlements = when (val res = planRepository.getEntitlementsByPlan(plan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val initialStatus = when (request.activationType) {
                    SubscriptionActivationType.PENDING -> SubscriptionStatus.PENDING
                    SubscriptionActivationType.TRIAL -> SubscriptionStatus.TRIAL
                    SubscriptionActivationType.PAID, SubscriptionActivationType.ADMIN_ADJUSTMENT -> SubscriptionStatus.ACTIVE
                }
                val source = when (request.activationType) {
                    SubscriptionActivationType.TRIAL -> SubscriptionSource.DEMO
                    SubscriptionActivationType.PAID, SubscriptionActivationType.PENDING -> SubscriptionSource.MANUAL_PAYMENT
                    SubscriptionActivationType.ADMIN_ADJUSTMENT -> SubscriptionSource.ADMIN_ADJUSTMENT
                }

                val subId = "SUB-${idGenerator().take(8).uppercase()}"
                val subscription = Subscription(
                    id = idGenerator(),
                    subscriptionId = subId,
                    productId = product.productId,
                    tenantId = tenant.tenantId,
                    planIdRef = plan.id,
                    status = initialStatus,
                    startedAt = period.startedAt,
                    validUntil = period.validUntil,
                    graceUntil = period.graceUntil,
                    autoRenew = request.autoRenew,
                    source = source,
                    createdAt = now,
                    updatedAt = now,
                )
                val createRes = subscriptionRepository.create(subscription)
                if (createRes is DomainResult.Failure) return@executeWithAudit createRes

                DomainResult.Success(
                    ActivateSubscriptionResult(
                        subscription = subscription,
                        plan = plan,
                        entitlementSnapshot = entitlements,
                        idempotentReplay = false,
                    ),
                )
            },
            auditRequestBuilder = { result ->
                val action = if (request.activationType == SubscriptionActivationType.PENDING) {
                    SubscriptionAuditActions.SUBSCRIPTION_CREATED_PENDING
                } else {
                    SubscriptionAuditActions.SUBSCRIPTION_ACTIVATED
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SubscriptionAuditActions.ADMIN_ACTOR_ID,
                    action = action,
                    entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                    entityId = result.subscription.subscriptionId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "Aktivasi subscription (${request.activationType.name}) untuk paket ${result.plan.planId}",
                    metadataJson = SubscriptionAuditActions.activatedMetadataJson(
                        operationId = operationId,
                        subscription = result.subscription,
                        plan = result.plan,
                        entitlements = result.entitlementSnapshot,
                        verifiedPaymentId = normalizedPaymentId,
                    ),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value)
            is DomainResult.Failure -> audited
        }
    }

    private suspend fun findPreviousActivationByOperationId(
        operationId: String,
    ): DomainResult<DomainResult.Success<ActivateSubscriptionResult>?> {
        val marker = "\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\""
        val actions = listOf(
            SubscriptionAuditActions.SUBSCRIPTION_ACTIVATED,
            SubscriptionAuditActions.SUBSCRIPTION_CREATED_PENDING,
        )
        for (action in actions) {
            val found = findAuditEventWithMarker(
                auditRepository = auditRepository,
                entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                entityId = null,
                action = action,
                marker = marker,
            )
            if (found is DomainResult.Failure) return found
            val event = (found as DomainResult.Success).value
            if (event != null && event.entityId != null) {
                val existingSub = when (val res = subscriptionRepository.getBySubscriptionId(event.entityId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                } ?: continue
                val existingPlan = when (val res = planRepository.getById(existingSub.planIdRef)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                } ?: continue
                val existingEntitlements = when (val res = planRepository.getEntitlementsByPlan(existingPlan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                }
                return DomainResult.Success(
                    DomainResult.Success(
                        ActivateSubscriptionResult(
                            subscription = existingSub,
                            plan = existingPlan,
                            entitlementSnapshot = existingEntitlements,
                            idempotentReplay = true,
                        ),
                    ),
                )
            }
        }
        return DomainResult.Success(null)
    }
}

class RenewSubscriptionUseCase(
    private val tenantRepository: TenantRepository,
    private val planRepository: PlanRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val paymentRepository: PaymentRepository,
    private val auditRepository: AuditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: RenewSubscriptionRequest): DomainResult<RenewSubscriptionResult> {
        val operationId = when (val res = SubscriptionLifecyclePolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (request.source == SubscriptionSource.ADMIN_ADJUSTMENT) {
            val reasonCheck = SubscriptionLifecyclePolicy.requireReason(
                request.reason.orEmpty(),
                "perpanjangan penyesuaian admin",
            )
            if (reasonCheck is DomainResult.Failure) return reasonCheck
        }
        val normalizedPaymentId = request.verifiedPaymentId?.trim()?.takeIf { it.isNotEmpty() }
        if (request.source == SubscriptionSource.MANUAL_PAYMENT && normalizedPaymentId == null) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Perpanjangan berbayar memerlukan ID pembayaran berstatus VERIFIED.",
                    "verifiedPaymentId",
                ),
            )
        }

        val currentSub = when (val res = subscriptionRepository.getById(request.subscriptionInternalId)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan.", "subscriptionInternalId"),
            )
            is DomainResult.Failure -> return res
        }

        // Cek idempotensi sebelum memulai transaksi mutasi (dan cek ulang di dalam transaksi)
        val preReplay = findPreviousRenewal(currentSub, operationId)
        if (preReplay is DomainResult.Failure) return preReplay
        if (preReplay is DomainResult.Success && preReplay.value != null) {
            return DomainResult.Success(preReplay.value)
        }

        var shortCircuitReplay: RenewSubscriptionResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = subscriptionRepository.getById(request.subscriptionInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan.", "subscriptionInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val replayInTx = findPreviousRenewal(before, operationId)
                if (replayInTx is DomainResult.Failure) return@executeWithAudit replayInTx
                if (replayInTx is DomainResult.Success && replayInTx.value != null) {
                    shortCircuitReplay = replayInTx.value
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            INTERNAL_IDEMPOTENT_REPLAY_SENTINEL,
                        ),
                    )
                }

                val tenant = when (val res = tenantRepository.getByTenantId(before.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant subscription tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val modelCheck = EntitlementBoundary.validateRightDomainUsage(
                    customerModel = tenant.customerModel,
                    targetDomain = RightDomain.SUBSCRIPTION,
                )
                if (modelCheck is DomainResult.Failure) return@executeWithAudit modelCheck

                val targetPlanId = request.planIdRef ?: before.planIdRef
                val plan = when (val res = planRepository.getById(targetPlanId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket untuk perpanjangan tidak ditemukan.", "planIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                if (request.source == SubscriptionSource.MANUAL_PAYMENT) {
                    if (plan.planType == PlanType.DEMO) {
                        return@executeWithAudit DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.VALIDATION_ERROR,
                                "Paket DEMO tidak boleh diperpanjang sebagai pembayaran manual.",
                                "planIdRef",
                            ),
                        )
                    }
                    val paymentCheck = verifyPaymentEligibility(
                        paymentRepository = paymentRepository,
                        paymentId = normalizedPaymentId!!,
                        expectedProductId = before.productId,
                        expectedTenantId = before.tenantId,
                    )
                    if (paymentCheck is DomainResult.Failure) return@executeWithAudit paymentCheck
                } else if (request.source == SubscriptionSource.DEMO && normalizedPaymentId != null) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.VALIDATION_ERROR,
                            "Perpanjangan DEMO tidak boleh ditautkan ke pembayaran.",
                            "verifiedPaymentId",
                        ),
                    )
                }

                val now = clockEpochMs()
                val calc = when (val res = SubscriptionLifecyclePolicy.calculateRenewal(before, plan, now)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val after = before.copy(
                    planIdRef = plan.id,
                    status = if (request.source == SubscriptionSource.DEMO) SubscriptionStatus.TRIAL else calc.newStatus,
                    validUntil = calc.newValidUntil,
                    graceUntil = calc.newGraceUntil,
                    source = request.source,
                    updatedAt = now,
                )
                val updRes = subscriptionRepository.update(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(Triple(before, after, Triple(plan, calc, now)))
            },
            auditRequestBuilder = { (before, after, extra) ->
                val (plan, calc, _) = extra
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SubscriptionAuditActions.ADMIN_ACTOR_ID,
                    action = SubscriptionAuditActions.SUBSCRIPTION_RENEWED,
                    entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                    entityId = after.subscriptionId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "Perpanjangan subscription dengan paket ${plan.planId} (${calc.renewalMode.name})",
                    metadataJson = SubscriptionAuditActions.renewedMetadataJson(
                        operationId = operationId,
                        renewalMode = calc.renewalMode,
                        baseEpochMs = calc.baseEpochMs,
                        before = before,
                        after = after,
                        plan = plan,
                        verifiedPaymentId = normalizedPaymentId,
                    ),
                )
            },
        )

        val replayResult = shortCircuitReplay
        if (replayResult != null) {
            return DomainResult.Success(replayResult)
        }

        return when (audited) {
            is DomainResult.Success -> {
                val (_, after, extra) = audited.value.value
                val (plan, calc, _) = extra
                DomainResult.Success(
                    RenewSubscriptionResult(
                        subscription = after,
                        plan = plan,
                        renewalMode = calc.renewalMode,
                        baseEpochMs = calc.baseEpochMs,
                        idempotentReplay = false,
                    ),
                )
            }
            is DomainResult.Failure -> audited
        }
    }

    private suspend fun findPreviousRenewal(
        subscription: Subscription,
        operationId: String,
    ): DomainResult<RenewSubscriptionResult?> {
        val marker = "\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\""
        val found = findAuditEventWithMarker(
            auditRepository = auditRepository,
            entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
            entityId = subscription.subscriptionId,
            action = SubscriptionAuditActions.SUBSCRIPTION_RENEWED,
            marker = marker,
        )
        if (found is DomainResult.Failure) return found
        val event = (found as DomainResult.Success).value ?: return DomainResult.Success(null)
        val plan = when (val res = planRepository.getById(subscription.planIdRef)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Paket subscription tidak ditemukan."),
            )
            is DomainResult.Failure -> return res
        }
        val mode = if (event.metadataJson.contains("\"renewalMode\":\"RESTARTED_FROM_NOW\"")) {
            RenewalMode.RESTARTED_FROM_NOW
        } else {
            RenewalMode.EXTENDED_FROM_VALID_UNTIL
        }
        val parsedBaseEpochMs = BASE_EPOCH_REGEX.find(event.metadataJson)
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull()
            ?: subscription.updatedAt
        return DomainResult.Success(
            RenewSubscriptionResult(
                subscription = subscription,
                plan = plan,
                renewalMode = mode,
                baseEpochMs = parsedBaseEpochMs,
                idempotentReplay = true,
            ),
        )
    }

    private companion object {
        const val INTERNAL_IDEMPOTENT_REPLAY_SENTINEL = "__IDEMPOTENT_REPLAY__"
        val BASE_EPOCH_REGEX = Regex("\"baseEpochMs\":(\\d+)")
    }
}

class ChangeSubscriptionPlanUseCase(
    private val tenantRepository: TenantRepository,
    private val planRepository: PlanRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: ChangeSubscriptionPlanRequest): DomainResult<Subscription> {
        val reason = when (val res = SubscriptionLifecyclePolicy.requireReason(request.reason, "perubahan paket subscription")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = subscriptionRepository.getById(request.subscriptionInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan.", "subscriptionInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (before.status == SubscriptionStatus.CANCELLED) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Tidak dapat mengubah paket pada subscription berstatus CANCELLED.",
                            "status",
                        ),
                    )
                }
                if (before.planIdRef == request.newPlanIdRef) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Subscription sudah menggunakan paket yang sama.",
                            "newPlanIdRef",
                        ),
                    )
                }
                val tenant = when (val res = tenantRepository.getByTenantId(before.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val modelCheck = EntitlementBoundary.validateRightDomainUsage(
                    customerModel = tenant.customerModel,
                    targetDomain = RightDomain.SUBSCRIPTION,
                )
                if (modelCheck is DomainResult.Failure) return@executeWithAudit modelCheck

                val oldPlan = when (val res = planRepository.getById(before.planIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket sebelumnya tidak ditemukan."),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val newPlan = when (val res = planRepository.getById(request.newPlanIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Paket tujuan tidak ditemukan.", "newPlanIdRef"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (newPlan.status != PlanStatus.ACTIVE) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Paket tujuan '${newPlan.planId}' sedang nonaktif.",
                            "newPlanIdRef",
                        ),
                    )
                }
                if (newPlan.productId != before.productId) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BINDING_MISMATCH,
                            "Paket tujuan harus milik produk yang sama (${before.productId}).",
                            "newPlanIdRef",
                        ),
                    )
                }

                val now = clockEpochMs()
                val newValidUntil = if (request.recalculateExpiryFromStart) {
                    when (val res = SubscriptionLifecyclePolicy.calculateValidUntil(before.startedAt, newPlan)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                } else {
                    before.validUntil
                }
                val newGraceUntil = when (val res = SubscriptionLifecyclePolicy.calculateGraceUntil(newValidUntil, newPlan)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val oldEntitlements = when (val res = planRepository.getEntitlementsByPlan(oldPlan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val newEntitlements = when (val res = planRepository.getEntitlementsByPlan(newPlan.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val after = before.copy(
                    planIdRef = newPlan.id,
                    validUntil = newValidUntil,
                    graceUntil = newGraceUntil,
                    updatedAt = now,
                )
                val updRes = subscriptionRepository.update(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(
                    PlanChangePayload(
                        before = before,
                        after = after,
                        oldPlan = oldPlan,
                        newPlan = newPlan,
                        oldEntitlements = oldEntitlements,
                        newEntitlements = newEntitlements,
                    ),
                )
            },
            auditRequestBuilder = { payload ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SubscriptionAuditActions.ADMIN_ACTOR_ID,
                    action = SubscriptionAuditActions.SUBSCRIPTION_PLAN_CHANGED,
                    entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                    entityId = payload.after.subscriptionId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = SubscriptionAuditActions.planChangedMetadataJson(
                        before = payload.before,
                        after = payload.after,
                        oldPlan = payload.oldPlan,
                        newPlan = payload.newPlan,
                        oldEntitlements = payload.oldEntitlements,
                        newEntitlements = payload.newEntitlements,
                    ),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.after)
            is DomainResult.Failure -> audited
        }
    }

    private data class PlanChangePayload(
        val before: Subscription,
        val after: Subscription,
        val oldPlan: Plan,
        val newPlan: Plan,
        val oldEntitlements: List<PlanEntitlement>,
        val newEntitlements: List<PlanEntitlement>,
    )
}

class TransitionSubscriptionStatusUseCase(
    private val tenantRepository: TenantRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: TransitionSubscriptionStatusRequest): DomainResult<Subscription> {
        val reason = when (val res = SubscriptionLifecyclePolicy.requireReason(request.reason, "perubahan status subscription")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = subscriptionRepository.getById(request.subscriptionInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan.", "subscriptionInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val tenant = when (val res = tenantRepository.getByTenantId(before.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val modelCheck = EntitlementBoundary.validateRightDomainUsage(
                    customerModel = tenant.customerModel,
                    targetDomain = RightDomain.SUBSCRIPTION,
                )
                if (modelCheck is DomainResult.Failure) return@executeWithAudit modelCheck

                val transitionCheck = SubscriptionLifecyclePolicy.validateTransition(before.status, request.targetStatus)
                if (transitionCheck is DomainResult.Failure) return@executeWithAudit transitionCheck

                val after = before.copy(
                    status = request.targetStatus,
                    updatedAt = clockEpochMs(),
                )
                val updRes = subscriptionRepository.update(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(before to after)
            },
            auditRequestBuilder = { (before, after) ->
                val action = when (after.status) {
                    SubscriptionStatus.GRACE -> SubscriptionAuditActions.SUBSCRIPTION_GRACE_ENTERED
                    SubscriptionStatus.EXPIRED -> SubscriptionAuditActions.SUBSCRIPTION_EXPIRED
                    else -> SubscriptionAuditActions.SUBSCRIPTION_STATUS_CHANGED
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SubscriptionAuditActions.ADMIN_ACTOR_ID,
                    action = action,
                    entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                    entityId = after.subscriptionId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = SubscriptionAuditActions.statusChangedMetadataJson(before, after),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.second)
            is DomainResult.Failure -> audited
        }
    }
}

/**
 * Evaluasi idempotent status TRIAL/ACTIVE/GRACE terhadap timestamp UTC saat ini.
 * Tidak menghasilkan update atau duplikasi audit bila status sudah sesuai.
 */
class EvaluateSubscriptionStatusesUseCase(
    private val subscriptionRepository: SubscriptionRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(): DomainResult<StatusEvaluationSummary> {
        val now = clockEpochMs()
        val subscriptions = when (val res = subscriptionRepository.getAll()) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        var graceCount = 0
        var expiredCount = 0
        var unchangedCount = 0

        for (sub in subscriptions) {
            val targetStatus = SubscriptionLifecyclePolicy.evaluateTimeBasedStatus(sub, now)
            if (targetStatus == sub.status) {
                unchangedCount++
                continue
            }
            val audited = auditService.executeWithAudit(
                mutation = {
                    val fresh = when (val res = subscriptionRepository.getById(sub.id)) {
                        is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                            DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan."),
                        )
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val freshTarget = SubscriptionLifecyclePolicy.evaluateTimeBasedStatus(fresh, now)
                    if (freshTarget == fresh.status) {
                        return@executeWithAudit DomainResult.Success(fresh to fresh)
                    }
                    val updated = fresh.copy(status = freshTarget, updatedAt = now)
                    val updRes = subscriptionRepository.update(updated)
                    if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                    DomainResult.Success(fresh to updated)
                },
                auditRequestBuilder = { (before, after) ->
                    val action = if (after.status == SubscriptionStatus.GRACE) {
                        SubscriptionAuditActions.SUBSCRIPTION_GRACE_ENTERED
                    } else {
                        SubscriptionAuditActions.SUBSCRIPTION_EXPIRED
                    }
                    AuditRecordRequest(
                        actorType = AuditActorType.SYSTEM,
                        actorId = SubscriptionAuditActions.SYSTEM_ACTOR_ID,
                        action = action,
                        entityType = SubscriptionAuditActions.ENTITY_SUBSCRIPTIONS,
                        entityId = after.subscriptionId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Evaluasi waktu otomatis: ${before.status.name} -> ${after.status.name}",
                        metadataJson = SubscriptionAuditActions.statusChangedMetadataJson(
                            before = before,
                            after = after,
                            evaluatedAtEpochMs = now,
                        ),
                    )
                },
            )
            when (audited) {
                is DomainResult.Failure -> return audited
                is DomainResult.Success -> {
                    val (before, after) = audited.value.value
                    when {
                        before.status == after.status -> unchangedCount++
                        after.status == SubscriptionStatus.GRACE -> graceCount++
                        after.status == SubscriptionStatus.EXPIRED -> expiredCount++
                    }
                }
            }
        }
        return DomainResult.Success(
            StatusEvaluationSummary(
                evaluatedCount = subscriptions.size,
                transitionedToGraceCount = graceCount,
                transitionedToExpiredCount = expiredCount,
                unchangedCount = unchangedCount,
            ),
        )
    }
}

private suspend fun verifyPaymentEligibility(
    paymentRepository: PaymentRepository,
    paymentId: String,
    expectedProductId: String,
    expectedTenantId: String,
): DomainResult<Unit> {
    val payment = when (val res = paymentRepository.getByPaymentId(paymentId)) {
        is DomainResult.Success -> res.value ?: return DomainResult.Failure(
            DomainError(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Pembayaran '$paymentId' tidak ditemukan atau belum diverifikasi.",
                "verifiedPaymentId",
            ),
        )
        is DomainResult.Failure -> return res
    }
    if (payment.productId != expectedProductId || payment.tenantId != expectedTenantId) {
        return DomainResult.Failure(
            DomainError(
                DomainErrorCode.BINDING_MISMATCH,
                "Pembayaran '$paymentId' tidak cocok dengan produk atau tenant subscription.",
                "verifiedPaymentId",
            ),
        )
    }
    if (payment.status != PaymentStatus.VERIFIED) {
        return DomainResult.Failure(
            DomainError(
                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                "Pembayaran '$paymentId' berstatus ${payment.status.name}; hanya pembayaran VERIFIED yang dapat mengaktifkan subscription berbayar.",
                "verifiedPaymentId",
            ),
        )
    }
    return DomainResult.Success(Unit)
}

private suspend fun findAuditEventWithMarker(
    auditRepository: AuditRepository,
    entityType: String,
    entityId: String?,
    action: String,
    marker: String,
): DomainResult<AuditEvent?> {
    var page = 0
    val pageSize = 100
    while (true) {
        val result = auditRepository.query(
            AuditQueryFilter(
                entityType = entityType,
                entityId = entityId,
                action = action,
                outcome = AuditOutcome.SUCCESS,
                page = page,
                pageSize = pageSize,
            ),
        )
        when (result) {
            is DomainResult.Failure -> return result
            is DomainResult.Success -> {
                val match = result.value.items.firstOrNull { it.metadataJson.contains(marker) }
                if (match != null) return DomainResult.Success(match)
                if ((page + 1) * pageSize >= result.value.totalCount || result.value.items.isEmpty()) {
                    return DomainResult.Success(null)
                }
                page++
            }
        }
    }
}

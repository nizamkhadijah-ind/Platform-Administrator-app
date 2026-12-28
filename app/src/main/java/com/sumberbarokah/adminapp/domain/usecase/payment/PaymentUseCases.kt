package com.sumberbarokah.adminapp.domain.usecase.payment

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class PaymentDetail(
    val payment: Payment,
    val product: Product?,
    val tenant: Tenant?,
    val allocations: List<PaymentAllocation>,
    val totalAllocated: Long,
    val remainingAmount: Long,
    val allocationAuditIds: Map<String, String>,
    val paymentAuditEvents: List<AuditEvent>,
)

data class RecordPaymentRequest(
    val paymentId: String? = null,
    val productId: String,
    val tenantId: String,
    val amount: Long,
    val currency: String = PaymentPolicy.DEFAULT_CURRENCY,
    val method: PaymentMethod,
    val referenceNumber: String? = null,
    val proofUri: String? = null,
    val paidAt: Long? = null,
    val initialStatus: PaymentStatus = PaymentStatus.PENDING_VERIFICATION,
)

data class AttachPaymentProofRequest(
    val paymentInternalId: String,
    val proofUri: String?,
)

data class VerifyOrRejectPaymentRequest(
    val paymentInternalId: String,
    val decision: PaymentVerificationDecision,
    val note: String?,
    val adminPin: CharArray,
)

data class VerifyOrRejectPaymentResult(
    val payment: Payment,
    val idempotentReplay: Boolean,
)

data class AllocatePaymentRequest(
    val operationId: String,
    val paymentInternalId: String,
    val targetType: PaymentAllocationTargetType,
    val targetId: String,
    val allocatedAmount: Long,
)

data class AllocatePaymentResult(
    val allocation: PaymentAllocation,
    val totalAllocatedAfter: Long,
    val remainingAmountAfter: Long,
    val idempotentReplay: Boolean,
)

class ObservePaymentsUseCase(
    private val paymentRepository: PaymentRepository,
) {
    operator fun invoke(): Flow<List<Payment>> = paymentRepository.observeAllPayments()
}

class ObservePaymentAllocationsUseCase(
    private val paymentRepository: PaymentRepository,
) {
    operator fun invoke(paymentInternalId: String): Flow<List<PaymentAllocation>> =
        paymentRepository.observeAllocationsByPayment(paymentInternalId)
}

class GetPaymentDetailUseCase(
    private val paymentRepository: PaymentRepository,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val auditRepository: AuditRepository,
) {
    suspend operator fun invoke(paymentInternalId: String): DomainResult<PaymentDetail> {
        val payment = when (val res = paymentRepository.getById(paymentInternalId)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran tidak ditemukan.", "id"),
            )
            is DomainResult.Failure -> return res
        }
        val product = when (val res = productRepository.getByProductId(payment.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val tenant = when (val res = tenantRepository.getByTenantId(payment.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val allocations = when (val res = paymentRepository.getAllocationsByPayment(payment.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val totalAllocated = allocations.sumOf { it.allocatedAmount }
        val remainingAmount = (payment.amount - totalAllocated).coerceAtLeast(0L)

        val paymentAuditEvents = when (
            val res = auditRepository.query(
                AuditQueryFilter(
                    entityType = PaymentAuditActions.ENTITY_PAYMENTS,
                    entityId = payment.paymentId,
                    page = 0,
                    pageSize = 50,
                ),
            )
        ) {
            is DomainResult.Success -> res.value.items
            is DomainResult.Failure -> emptyList()
        }

        val allocationAuditIds = mutableMapOf<String, String>()
        for (alloc in allocations) {
            val res = auditRepository.query(
                AuditQueryFilter(
                    entityType = PaymentAuditActions.ENTITY_PAYMENT_ALLOCATIONS,
                    entityId = alloc.id,
                    action = PaymentAuditActions.PAYMENT_ALLOCATED,
                    outcome = AuditOutcome.SUCCESS,
                    page = 0,
                    pageSize = 1,
                ),
            )
            if (res is DomainResult.Success) {
                res.value.items.firstOrNull()?.id?.let { auditId ->
                    allocationAuditIds[alloc.id] = auditId
                }
            }
        }

        return DomainResult.Success(
            PaymentDetail(
                payment = payment,
                product = product,
                tenant = tenant,
                allocations = allocations,
                totalAllocated = totalAllocated,
                remainingAmount = remainingAmount,
                allocationAuditIds = allocationAuditIds,
                paymentAuditEvents = paymentAuditEvents,
            ),
        )
    }
}

class RecordPaymentUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val paymentRepository: PaymentRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: RecordPaymentRequest): DomainResult<Payment> {
        val rawPaymentId = request.paymentId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "PAY-${idGenerator().take(8).uppercase()}"
        val paymentId = when (val res = PaymentPolicy.normalizePaymentId(rawPaymentId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val amount = when (val res = PaymentPolicy.validateAmount(request.amount)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val currency = when (val res = PaymentPolicy.normalizeCurrency(request.currency)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val initialStatus = when (val res = PaymentPolicy.validateInitialStatus(request.initialStatus)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val referenceNumber = when (val res = PaymentPolicy.normalizeReferenceNumber(request.referenceNumber)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val proofUri = when (val res = PaymentPolicy.validateProofUri(request.proofUri)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val paidAt = when (val res = PaymentPolicy.validatePaidAt(request.paidAt)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val audited = auditService.executeWithAudit(
            mutation = {
                val existing = when (val res = paymentRepository.getByPaymentId(paymentId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existing != null) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Kode pembayaran '$paymentId' sudah digunakan.",
                            "paymentId",
                        ),
                    )
                }

                val product = when (val res = productRepository.getByProductId(request.productId.trim())) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan.", "productId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val tenant = when (val res = tenantRepository.getByTenantId(request.tenantId.trim())) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (tenant.productId != product.productId) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BINDING_MISMATCH,
                            "Tenant '${tenant.tenantId}' tidak terikat ke produk '${product.productId}'.",
                            "tenantId",
                        ),
                    )
                }

                val now = clockEpochMs()
                val payment = Payment(
                    id = idGenerator(),
                    paymentId = paymentId,
                    productId = product.productId,
                    tenantId = tenant.tenantId,
                    amount = amount,
                    currency = currency,
                    method = request.method,
                    referenceNumber = referenceNumber,
                    proofUri = proofUri,
                    paidAt = paidAt,
                    status = initialStatus,
                    verifiedAt = null,
                    verificationNote = null,
                    createdAt = now,
                    updatedAt = now,
                )
                val insertRes = paymentRepository.recordPayment(payment)
                if (insertRes is DomainResult.Failure) return@executeWithAudit insertRes
                DomainResult.Success(payment)
            },
            auditRequestBuilder = { payment ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PaymentAuditActions.ADMIN_ACTOR_ID,
                    action = PaymentAuditActions.PAYMENT_RECORDED,
                    entityType = PaymentAuditActions.ENTITY_PAYMENTS,
                    entityId = payment.paymentId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Pencatatan pembayaran manual ${payment.method.name} (${payment.currency} ${payment.amount})",
                    metadataJson = PaymentAuditActions.recordedMetadataJson(payment),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value)
            is DomainResult.Failure -> audited
        }
    }
}

class AttachPaymentProofUseCase(
    private val paymentRepository: PaymentRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: AttachPaymentProofRequest): DomainResult<Payment> {
        val normalizedUri = when (val res = PaymentPolicy.validateProofUri(request.proofUri)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = paymentRepository.getById(request.paymentInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran tidak ditemukan.", "paymentInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (!PaymentPolicy.canAttachOrUpdateProof(before.status)) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Lampiran bukti tidak dapat diubah untuk pembayaran berstatus ${before.status.name}.",
                            "status",
                        ),
                    )
                }
                val after = before.copy(
                    proofUri = normalizedUri,
                    updatedAt = clockEpochMs(),
                )
                val updRes = paymentRepository.updatePayment(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(before to after)
            },
            auditRequestBuilder = { (before, after) ->
                val reason = if (after.proofUri.isNullOrBlank()) {
                    "Lampiran bukti pembayaran dilepas"
                } else {
                    "Lampiran bukti pembayaran diperbarui melalui SAF"
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PaymentAuditActions.ADMIN_ACTOR_ID,
                    action = PaymentAuditActions.PAYMENT_PROOF_UPDATED,
                    entityType = PaymentAuditActions.ENTITY_PAYMENTS,
                    entityId = after.paymentId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = PaymentAuditActions.proofUpdatedMetadataJson(before, after),
                )
            },
        )
        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(audited.value.value.second)
            is DomainResult.Failure -> audited
        }
    }
}

class VerifyOrRejectPaymentUseCase(
    private val paymentRepository: PaymentRepository,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(request: VerifyOrRejectPaymentRequest): DomainResult<VerifyOrRejectPaymentResult> {
        val actionLabel = when (request.decision) {
            PaymentVerificationDecision.VERIFY -> "verifikasi pembayaran"
            PaymentVerificationDecision.REJECT -> "penolakan pembayaran"
            PaymentVerificationDecision.VOID -> "pembatalan pembayaran"
        }
        val normalizedNote = when (
            val res = PaymentPolicy.normalizeVerificationNote(
                raw = request.note,
                required = request.decision != PaymentVerificationDecision.VERIFY,
                actionLabel = actionLabel,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        // Autentikasi ulang admin wajib sebelum mutasi verifikasi/penolakan/pembatalan.
        val pinCopy = request.adminPin.copyOf()
        val reauthResult = try {
            verifyReauthenticationUseCase(pinCopy)
        } finally {
            PinSecurityPolicy.zeroize(pinCopy)
            PinSecurityPolicy.zeroize(request.adminPin)
        }
        when (reauthResult) {
            is DomainResult.Failure -> return reauthResult
            is DomainResult.Success -> when (val outcome = reauthResult.value) {
                is PinVerificationResult.Unlocked -> Unit
                is PinVerificationResult.WrongPin -> return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "PIN administrator salah. Sisa percobaan sebelum lockout: ${outcome.attemptsBeforeLockout}.",
                        "adminPin",
                    ),
                )
                is PinVerificationResult.LockedOut -> {
                    val waitSeconds = ((outcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Akses administrator terkunci sementara. Coba lagi dalam $waitSeconds detik.",
                            "adminPin",
                        ),
                    )
                }
                PinVerificationResult.RecoveryRequired -> return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                        "Perangkat administrator memerlukan pemulihan resmi (RECOVERY_REQUIRED).",
                        "adminPin",
                    ),
                )
                PinVerificationResult.NotConfigured -> return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Keamanan PIN administrator belum dikonfigurasi.",
                        "adminPin",
                    ),
                )
            }
        }

        var idempotentReplayPayment: Payment? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val before = when (val res = paymentRepository.getById(request.paymentInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran tidak ditemukan.", "paymentInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val (targetStatus, isReplay) = when (
                    val res = PaymentPolicy.resolveDecisionTransition(before.status, request.decision)
                ) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (isReplay) {
                    idempotentReplayPayment = before
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val now = clockEpochMs()
                val after = before.copy(
                    status = targetStatus,
                    verifiedAt = if (targetStatus == PaymentStatus.VERIFIED) now else before.verifiedAt,
                    verificationNote = normalizedNote ?: before.verificationNote,
                    updatedAt = now,
                )
                val updRes = paymentRepository.updatePayment(after)
                if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                DomainResult.Success(before to after)
            },
            auditRequestBuilder = { (before, after) ->
                val action = when (after.status) {
                    PaymentStatus.VERIFIED -> PaymentAuditActions.PAYMENT_VERIFIED
                    PaymentStatus.REJECTED -> PaymentAuditActions.PAYMENT_REJECTED
                    PaymentStatus.VOIDED -> PaymentAuditActions.PAYMENT_VOIDED
                    else -> PaymentAuditActions.PAYMENT_VERIFIED
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PaymentAuditActions.ADMIN_ACTOR_ID,
                    action = action,
                    entityType = PaymentAuditActions.ENTITY_PAYMENTS,
                    entityId = after.paymentId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = normalizedNote ?: "Perubahan status pembayaran: ${before.status.name} -> ${after.status.name}",
                    metadataJson = PaymentAuditActions.statusChangedMetadataJson(
                        before = before,
                        after = after,
                        reauthenticated = true,
                    ),
                )
            },
        )

        val replayPayment = idempotentReplayPayment
        if (replayPayment != null) {
            return DomainResult.Success(
                VerifyOrRejectPaymentResult(
                    payment = replayPayment,
                    idempotentReplay = true,
                ),
            )
        }

        return when (audited) {
            is DomainResult.Success -> DomainResult.Success(
                VerifyOrRejectPaymentResult(
                    payment = audited.value.value.second,
                    idempotentReplay = false,
                ),
            )
            is DomainResult.Failure -> audited
        }
    }

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__PAYMENT_DECISION_IDEMPOTENT_REPLAY__"
    }
}

class AllocatePaymentUseCase(
    private val paymentRepository: PaymentRepository,
    private val tenantRepository: TenantRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val creditRepository: CreditRepository,
    private val auditRepository: AuditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: AllocatePaymentRequest): DomainResult<AllocatePaymentResult> {
        val operationId = when (val res = PaymentPolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val normalizedTargetId = request.targetId.trim()
        if (normalizedTargetId.isEmpty()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Target alokasi wajib dipilih.", "targetId"),
            )
        }
        val amountCheck = PaymentPolicy.validateAllocatedAmount(request.allocatedAmount)
        if (amountCheck is DomainResult.Failure) return amountCheck

        // Cek idempotensi sebelum memulai transaksi mutasi
        val preReplay = findPreviousAllocationByOperationId(request.paymentInternalId, operationId)
        if (preReplay is DomainResult.Failure) return preReplay
        if (preReplay is DomainResult.Success && preReplay.value != null) {
            return DomainResult.Success(preReplay.value)
        }

        var shortCircuitReplay: AllocatePaymentResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val replayInTx = findPreviousAllocationByOperationId(request.paymentInternalId, operationId)
                if (replayInTx is DomainResult.Failure) return@executeWithAudit replayInTx
                if (replayInTx is DomainResult.Success && replayInTx.value != null) {
                    shortCircuitReplay = replayInTx.value
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val payment = when (val res = paymentRepository.getById(request.paymentInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran tidak ditemukan.", "paymentInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val tenant = when (val res = tenantRepository.getByTenantId(payment.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant pembayaran tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val modelCheck = PaymentPolicy.validateAllocationTargetCustomerModel(
                    targetType = request.targetType,
                    customerModel = tenant.customerModel,
                )
                if (modelCheck is DomainResult.Failure) return@executeWithAudit modelCheck

                val existingTotal = when (val res = paymentRepository.getAllocatedTotalForPayment(payment.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val (totalAfter, remainingAfter) = when (
                    val res = PaymentPolicy.validateAllocationCapacity(
                        payment = payment,
                        existingAllocatedTotal = existingTotal,
                        newAllocationAmount = request.allocatedAmount,
                    )
                ) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                // Validasi target benar-benar ada dan sesuai tenant & produk (tanpa auto-create target)
                when (request.targetType) {
                    PaymentAllocationTargetType.SUBSCRIPTION -> {
                        val subscription = when (val res = subscriptionRepository.getById(normalizedTargetId)) {
                            is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.NOT_FOUND,
                                    "Target subscription tidak ditemukan. Buat subscription secara terpisah sebelum mengalokasikan pembayaran.",
                                    "targetId",
                                ),
                            )
                            is DomainResult.Failure -> return@executeWithAudit res
                        }
                        if (subscription.productId != payment.productId || subscription.tenantId != payment.tenantId) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.BINDING_MISMATCH,
                                    "Subscription tujuan tidak cocok dengan produk atau tenant pembayaran.",
                                    "targetId",
                                ),
                            )
                        }
                    }
                    PaymentAllocationTargetType.CREDIT_LOT -> {
                        val lot = when (val res = creditRepository.getLotById(normalizedTargetId)) {
                            is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.NOT_FOUND,
                                    "Target credit lot tidak ditemukan. Buat credit lot secara terpisah sebelum mengalokasikan pembayaran.",
                                    "targetId",
                                ),
                            )
                            is DomainResult.Failure -> return@executeWithAudit res
                        }
                        if (lot.productId != payment.productId || lot.tenantId != payment.tenantId) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.BINDING_MISMATCH,
                                    "Credit lot tujuan tidak cocok dengan produk atau tenant pembayaran.",
                                    "targetId",
                                ),
                            )
                        }
                    }
                }

                val allocation = PaymentAllocation(
                    id = idGenerator(),
                    paymentIdRef = payment.id,
                    targetType = request.targetType,
                    targetId = normalizedTargetId,
                    allocatedAmount = request.allocatedAmount,
                    createdAt = clockEpochMs(),
                )
                val insertRes = paymentRepository.createAllocation(allocation)
                if (insertRes is DomainResult.Failure) return@executeWithAudit insertRes

                DomainResult.Success(
                    AllocationPayload(
                        payment = payment,
                        allocation = allocation,
                        totalAllocatedAfter = totalAfter,
                        remainingAmountAfter = remainingAfter,
                    ),
                )
            },
            auditRequestBuilder = { payload ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = PaymentAuditActions.ADMIN_ACTOR_ID,
                    action = PaymentAuditActions.PAYMENT_ALLOCATED,
                    entityType = PaymentAuditActions.ENTITY_PAYMENT_ALLOCATIONS,
                    entityId = payload.allocation.id,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Alokasi pembayaran ${payload.payment.paymentId} ke ${payload.allocation.targetType.name} (${payload.payment.currency} ${payload.allocation.allocatedAmount})",
                    metadataJson = PaymentAuditActions.allocatedMetadataJson(
                        operationId = operationId,
                        payment = payload.payment,
                        allocation = payload.allocation,
                        totalAllocatedAfter = payload.totalAllocatedAfter,
                        remainingAmountAfter = payload.remainingAmountAfter,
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
                val payload = audited.value.value
                DomainResult.Success(
                    AllocatePaymentResult(
                        allocation = payload.allocation,
                        totalAllocatedAfter = payload.totalAllocatedAfter,
                        remainingAmountAfter = payload.remainingAmountAfter,
                        idempotentReplay = false,
                    ),
                )
            }
            is DomainResult.Failure -> audited
        }
    }

    private suspend fun findPreviousAllocationByOperationId(
        paymentInternalId: String,
        operationId: String,
    ): DomainResult<AllocatePaymentResult?> {
        val marker = "\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\""
        val event = when (
            val found = findAllocationAuditEventWithMarker(
                auditRepository = auditRepository,
                marker = marker,
            )
        ) {
            is DomainResult.Success -> found.value ?: return DomainResult.Success(null)
            is DomainResult.Failure -> return found
        }
        val allocationId = event.entityId ?: return DomainResult.Success(null)
        val allocation = when (val res = paymentRepository.getAllocationById(allocationId)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Success(null)
            is DomainResult.Failure -> return res
        }
        if (allocation.paymentIdRef != paymentInternalId) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "operationId '$operationId' sudah digunakan pada alokasi pembayaran lain.",
                    "operationId",
                ),
            )
        }
        val payment = when (val res = paymentRepository.getById(paymentInternalId)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran tidak ditemukan."),
            )
            is DomainResult.Failure -> return res
        }
        val totalAllocated = when (val res = paymentRepository.getAllocatedTotalForPayment(paymentInternalId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        return DomainResult.Success(
            AllocatePaymentResult(
                allocation = allocation,
                totalAllocatedAfter = totalAllocated,
                remainingAmountAfter = (payment.amount - totalAllocated).coerceAtLeast(0L),
                idempotentReplay = true,
            ),
        )
    }

    private suspend fun findAllocationAuditEventWithMarker(
        auditRepository: AuditRepository,
        marker: String,
    ): DomainResult<AuditEvent?> {
        var page = 0
        val pageSize = 100
        while (true) {
            val result = auditRepository.query(
                AuditQueryFilter(
                    entityType = PaymentAuditActions.ENTITY_PAYMENT_ALLOCATIONS,
                    action = PaymentAuditActions.PAYMENT_ALLOCATED,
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

    private data class AllocationPayload(
        val payment: Payment,
        val allocation: PaymentAllocation,
        val totalAllocatedAfter: Long,
        val remainingAmountAfter: Long,
    )

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__PAYMENT_ALLOCATION_IDEMPOTENT_REPLAY__"
    }
}

package com.sumberbarokah.adminapp.domain.usecase.credit

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotBalance
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class CreditLotDetail(
    val lot: CreditLot,
    val product: Product?,
    val tenant: Tenant?,
    val remainingBalance: Int,
    val ledgerEntries: List<CreditLedgerEntry>,
    val isExpiredByClock: Boolean,
    val reversedEntryIds: Set<String>,
)

data class GrantCreditLotRequest(
    val operationId: String,
    val lotId: String? = null,
    val tenantId: String,
    val quantity: Int,
    val receivedAt: Long,
    val sourcePaymentId: String? = null,
    val reason: String? = null,
)

data class GrantCreditLotResult(
    val lot: CreditLot,
    val grantEntry: CreditLedgerEntry,
    val idempotentReplay: Boolean,
)

data class ConsumeCreditsFefoRequest(
    val operationId: String,
    val tenantId: String,
    val quantity: Int,
    val reason: String,
    val isReconciliationFromLaundry: Boolean = false,
)

data class ConsumeCreditsFefoResult(
    val tenantId: String,
    val totalConsumed: Int,
    val ledgerEntries: List<CreditLedgerEntry>,
    val totalRemainingAfter: Int,
    val idempotentReplay: Boolean,
)

data class AdjustCreditLotRequest(
    val operationId: String,
    val lotInternalId: String,
    val quantityDelta: Int,
    val reason: String,
)

data class AdjustCreditLotResult(
    val lot: CreditLot,
    val ledgerEntry: CreditLedgerEntry,
    val remainingBalanceAfter: Int,
    val idempotentReplay: Boolean,
)

data class ReverseCreditEntryRequest(
    val operationId: String,
    val targetEntryId: String,
    val reason: String,
)

data class ReverseCreditEntryResult(
    val lot: CreditLot,
    val reversalEntry: CreditLedgerEntry,
    val remainingBalanceAfter: Int,
    val idempotentReplay: Boolean,
)

data class CreditExpirySummary(
    val evaluatedCount: Int,
    val expiredLotsCount: Int,
    val expiredQuantityTotal: Long,
)

class ObserveCreditLotsUseCase(
    private val creditRepository: CreditRepository,
) {
    operator fun invoke(): Flow<List<CreditLot>> = creditRepository.observeAllLots()
}

class ObserveAllCreditLedgerUseCase(
    private val creditRepository: CreditRepository,
) {
    operator fun invoke(): Flow<List<CreditLedgerEntry>> = creditRepository.observeAllLedgerEntries()
}

class GetCreditLotDetailUseCase(
    private val creditRepository: CreditRepository,
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(lotInternalId: String): DomainResult<CreditLotDetail> {
        val lot = when (val res = creditRepository.getLotById(lotInternalId)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan.", "id"),
            )
            is DomainResult.Failure -> return res
        }
        val product = when (val res = productRepository.getByProductId(lot.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val tenant = when (val res = tenantRepository.getByTenantId(lot.tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val entries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val balance = when (val res = CreditPolicy.calculateLotBalance(lot, entries)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reversedIds = entries
            .filter { it.entryType == CreditLedgerEntryType.REVERSAL }
            .mapNotNull { extractReversedTargetEntryId(it.note) }
            .toSet()
        return DomainResult.Success(
            CreditLotDetail(
                lot = lot,
                product = product,
                tenant = tenant,
                remainingBalance = balance,
                ledgerEntries = entries,
                isExpiredByClock = lot.expiresAt <= clockEpochMs(),
                reversedEntryIds = reversedIds,
            ),
        )
    }
}

class GrantCreditLotUseCase(
    private val productRepository: ProductRepository,
    private val tenantRepository: TenantRepository,
    private val paymentRepository: PaymentRepository,
    private val creditRepository: CreditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: GrantCreditLotRequest): DomainResult<GrantCreditLotResult> {
        val operationId = when (val res = CreditOperationPolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (request.quantity <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Jumlah grant kredit harus lebih besar dari 0.", "quantity"),
            )
        }
        val receivedAt = when (val res = CreditOperationPolicy.validateReceivedAt(request.receivedAt)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val normalizedPaymentId = request.sourcePaymentId?.trim()?.takeIf { it.isNotEmpty() }
        val reason = if (normalizedPaymentId == null) {
            when (val res = CreditOperationPolicy.requireReason(request.reason, "grant kredit manual")) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
        } else {
            when (val res = CreditOperationPolicy.normalizeOptionalReason(request.reason)) {
                is DomainResult.Success -> res.value ?: "Grant kredit dari pembayaran terverifikasi $normalizedPaymentId"
                is DomainResult.Failure -> return res
            }
        }

        val rawLotId = request.lotId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "LOT-${idGenerator().take(8).uppercase()}"
        val lotId = when (val res = CreditOperationPolicy.normalizeLotId(rawLotId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val preReplay = findPreviousGrant(operationId)
        if (preReplay is DomainResult.Failure) return preReplay
        if (preReplay is DomainResult.Success && preReplay.value != null) {
            return DomainResult.Success(preReplay.value)
        }

        var shortCircuitReplay: GrantCreditLotResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val replayInTx = findPreviousGrant(operationId)
                if (replayInTx is DomainResult.Failure) return@executeWithAudit replayInTx
                if (replayInTx is DomainResult.Success && replayInTx.value != null) {
                    shortCircuitReplay = replayInTx.value
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val existingLot = when (val res = creditRepository.getLotByLotId(lotId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existingLot != null) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, "Kode lot '$lotId' sudah digunakan.", "lotId"),
                    )
                }

                val tenant = when (val res = tenantRepository.getByTenantId(request.tenantId.trim())) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                // Hanya tenant PERFUME_PARTNER_CREDIT yang boleh menerima credit lot.
                val eligibility = CreditPolicy.validateCreditEligibility(tenant)
                if (eligibility is DomainResult.Failure) return@executeWithAudit eligibility

                val product = when (val res = productRepository.getByProductId(tenant.productId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Produk '${tenant.productId}' tidak ditemukan.", "productId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                var sourcePaymentInternalId: String? = null
                var sourcePaymentBusinessId: String? = null
                if (normalizedPaymentId != null) {
                    val payment = when (val res = paymentRepository.getByPaymentId(normalizedPaymentId)) {
                        is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                                "Pembayaran '$normalizedPaymentId' tidak ditemukan.",
                                "sourcePaymentId",
                            ),
                        )
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    if (payment.productId != product.productId || payment.tenantId != tenant.tenantId) {
                        return@executeWithAudit DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.BINDING_MISMATCH,
                                "Pembayaran '$normalizedPaymentId' tidak cocok dengan produk atau tenant credit lot.",
                                "sourcePaymentId",
                            ),
                        )
                    }
                    if (payment.status != PaymentStatus.VERIFIED) {
                        return@executeWithAudit DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.PAYMENT_NOT_VERIFIED,
                                "Pembayaran '$normalizedPaymentId' berstatus ${payment.status.name}; hanya VERIFIED yang boleh menjadi sumber lot.",
                                "sourcePaymentId",
                            ),
                        )
                    }
                    sourcePaymentInternalId = payment.id
                    sourcePaymentBusinessId = payment.paymentId
                }

                val now = clockEpochMs()
                val expiresAt = CreditPolicy.calculatePartnerCreditExpiryEpochMs(
                    receivedAtEpochMs = receivedAt,
                    monthsToAdd = CreditPolicy.PARTNER_CREDIT_VALIDITY_MONTHS,
                )
                val initialStatus = if (expiresAt <= now) CreditLotStatus.EXPIRED else CreditLotStatus.ACTIVE
                val lot = CreditLot(
                    id = idGenerator(),
                    lotId = lotId,
                    productId = product.productId,
                    tenantId = tenant.tenantId,
                    grantedQuantity = request.quantity,
                    receivedAt = receivedAt,
                    expiresAt = expiresAt,
                    sourcePaymentIdRef = sourcePaymentInternalId,
                    status = initialStatus,
                    createdAt = now,
                    updatedAt = now,
                )
                val createLotRes = creditRepository.createLot(lot)
                if (createLotRes is DomainResult.Failure) return@executeWithAudit createLotRes

                val grantEntry = CreditLedgerEntry(
                    id = idGenerator(),
                    entryId = "LED-${idGenerator().take(8).uppercase()}",
                    lotIdRef = lot.id,
                    tenantId = tenant.tenantId,
                    entryType = CreditLedgerEntryType.GRANT,
                    quantityDelta = request.quantity,
                    occurredAt = receivedAt,
                    sourceReference = operationId,
                    evidenceDigest = null,
                    evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
                    note = reason,
                    createdAt = now,
                )
                val ledgerRes = creditRepository.appendLedgerEntry(grantEntry, now)
                if (ledgerRes is DomainResult.Failure) return@executeWithAudit ledgerRes

                DomainResult.Success(Triple(lot, grantEntry, sourcePaymentBusinessId))
            },
            auditRequestBuilder = { (lot, grantEntry, sourcePaymentBusinessId) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = CreditAuditActions.ADMIN_ACTOR_ID,
                    action = CreditAuditActions.CREDIT_LOT_GRANTED,
                    entityType = CreditAuditActions.ENTITY_CREDIT_LOTS,
                    entityId = lot.lotId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = CreditAuditActions.lotGrantedMetadataJson(
                        operationId = operationId,
                        lot = lot,
                        ledgerEntry = grantEntry,
                        sourcePaymentBusinessId = sourcePaymentBusinessId,
                    ),
                )
            },
        )

        val replay = shortCircuitReplay
        if (replay != null) return DomainResult.Success(replay)

        return when (audited) {
            is DomainResult.Success -> {
                val (lot, grantEntry, _) = audited.value.value
                DomainResult.Success(
                    GrantCreditLotResult(
                        lot = lot,
                        grantEntry = grantEntry,
                        idempotentReplay = false,
                    ),
                )
            }
            is DomainResult.Failure -> audited
        }
    }

    private suspend fun findPreviousGrant(operationId: String): DomainResult<GrantCreditLotResult?> {
        val entries = when (val res = creditRepository.getLedgerBySourceReference(operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val existingGrant = entries.firstOrNull { it.entryType == CreditLedgerEntryType.GRANT }
            ?: return DomainResult.Success(null)
        val existingLot = when (val res = creditRepository.getLotById(existingGrant.lotIdRef)) {
            is DomainResult.Success -> res.value ?: return DomainResult.Success(null)
            is DomainResult.Failure -> return res
        }
        return DomainResult.Success(
            GrantCreditLotResult(
                lot = existingLot,
                grantEntry = existingGrant,
                idempotentReplay = true,
            ),
        )
    }

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__CREDIT_GRANT_IDEMPOTENT_REPLAY__"
    }
}

class ConsumeCreditsFefoUseCase(
    private val tenantRepository: TenantRepository,
    private val creditRepository: CreditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: ConsumeCreditsFefoRequest): DomainResult<ConsumeCreditsFefoResult> {
        if (request.isReconciliationFromLaundry) {
            return CreditPolicy.validateLaundryReconciliationAllowed()
        }
        val operationId = when (val res = CreditOperationPolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reason = when (val res = CreditOperationPolicy.requireReason(request.reason, "konsumsi kredit")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (request.quantity <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Jumlah konsumsi kredit harus lebih besar dari 0.", "quantity"),
            )
        }

        val preReplay = findPreviousConsumption(operationId, request.tenantId.trim())
        if (preReplay is DomainResult.Failure) return preReplay
        if (preReplay is DomainResult.Success && preReplay.value != null) {
            return DomainResult.Success(preReplay.value)
        }

        var shortCircuitReplay: ConsumeCreditsFefoResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val tenantId = request.tenantId.trim()
                val replayInTx = findPreviousConsumption(operationId, tenantId)
                if (replayInTx is DomainResult.Failure) return@executeWithAudit replayInTx
                if (replayInTx is DomainResult.Success && replayInTx.value != null) {
                    shortCircuitReplay = replayInTx.value
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val tenant = when (val res = tenantRepository.getByTenantId(tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val eligibility = CreditPolicy.validateCreditEligibility(tenant)
                if (eligibility is DomainResult.Failure) return@executeWithAudit eligibility

                val now = clockEpochMs()
                val tenantLots = when (val res = creditRepository.getLotsByTenant(tenant.tenantId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val lotsWithBalance = mutableListOf<CreditLotBalance>()
                for (lot in tenantLots) {
                    val entries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val balance = when (val res = CreditPolicy.calculateLotBalance(lot, entries)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    lotsWithBalance += CreditLotBalance(lot = lot, remainingBalance = balance)
                }

                val plan = when (
                    val res = CreditPolicy.planFefoConsumption(
                        tenant = tenant,
                        lotsWithBalance = lotsWithBalance,
                        quantityToConsume = request.quantity,
                        nowEpochMs = now,
                        isReconciliationFromLaundry = false,
                    )
                ) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val lotById = tenantLots.associateBy { it.id }
                val createdEntries = mutableListOf<CreditLedgerEntry>()
                for (item in plan.items) {
                    val targetLot = lotById[item.lotIdRef] ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Credit lot '${item.lotBusinessId}' tidak ditemukan."),
                    )
                    val entry = CreditLedgerEntry(
                        id = idGenerator(),
                        entryId = "LED-${idGenerator().take(8).uppercase()}",
                        lotIdRef = targetLot.id,
                        tenantId = tenant.tenantId,
                        entryType = CreditLedgerEntryType.CONSUME,
                        quantityDelta = -item.quantityToConsume,
                        occurredAt = now,
                        sourceReference = operationId,
                        evidenceDigest = null,
                        evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
                        note = reason,
                        createdAt = now,
                    )
                    val appendRes = creditRepository.appendLedgerEntry(entry, now)
                    if (appendRes is DomainResult.Failure) return@executeWithAudit appendRes
                    createdEntries += entry

                    val newStatus = CreditOperationPolicy.resolveStatusAfterBalanceChange(
                        currentStatus = targetLot.status,
                        expiresAt = targetLot.expiresAt,
                        newBalance = item.remainingAfter,
                        nowEpochMs = now,
                    )
                    if (newStatus != targetLot.status) {
                        val updRes = creditRepository.updateLot(targetLot.copy(status = newStatus, updatedAt = now))
                        if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                    }
                }

                DomainResult.Success(Triple(tenant.tenantId, plan, createdEntries.toList()))
            },
            auditRequestBuilder = { (tenantId, plan, _) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = CreditAuditActions.ADMIN_ACTOR_ID,
                    action = CreditAuditActions.CREDIT_CONSUMED_FEFO,
                    entityType = CreditAuditActions.ENTITY_CREDIT_LEDGER,
                    entityId = operationId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = CreditAuditActions.fefoConsumedMetadataJson(
                        operationId = operationId,
                        tenantId = tenantId,
                        totalConsumed = plan.totalRequested,
                        totalRemainingAfter = plan.totalRemainingAfter,
                        items = plan.items,
                    ),
                )
            },
        )

        val replay = shortCircuitReplay
        if (replay != null) return DomainResult.Success(replay)

        return when (audited) {
            is DomainResult.Success -> {
                val (tenantId, plan, entries) = audited.value.value
                DomainResult.Success(
                    ConsumeCreditsFefoResult(
                        tenantId = tenantId,
                        totalConsumed = plan.totalRequested,
                        ledgerEntries = entries,
                        totalRemainingAfter = plan.totalRemainingAfter,
                        idempotentReplay = false,
                    ),
                )
            }
            is DomainResult.Failure -> audited
        }
    }

    private suspend fun findPreviousConsumption(
        operationId: String,
        tenantId: String,
    ): DomainResult<ConsumeCreditsFefoResult?> {
        val entries = when (val res = creditRepository.getLedgerBySourceReference(operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val consumeEntries = entries.filter { it.entryType == CreditLedgerEntryType.CONSUME }
        if (consumeEntries.isEmpty()) return DomainResult.Success(null)
        if (consumeEntries.any { it.tenantId != tenantId }) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "operationId '$operationId' sudah digunakan pada tenant lain.",
                    "operationId",
                ),
            )
        }
        val now = clockEpochMs()
        val tenantLots = when (val res = creditRepository.getLotsByTenant(tenantId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        var totalRemaining = 0L
        for (lot in tenantLots) {
            if (lot.status == CreditLotStatus.ACTIVE && lot.expiresAt > now) {
                val lotEntries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                }
                val bal = when (val res = CreditPolicy.calculateLotBalance(lot, lotEntries)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return res
                }
                totalRemaining += bal.toLong()
            }
        }
        val consumedTotal = consumeEntries.sumOf { -it.quantityDelta }
        return DomainResult.Success(
            ConsumeCreditsFefoResult(
                tenantId = tenantId,
                totalConsumed = consumedTotal,
                ledgerEntries = consumeEntries,
                totalRemainingAfter = totalRemaining.toInt(),
                idempotentReplay = true,
            ),
        )
    }

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__CREDIT_CONSUME_IDEMPOTENT_REPLAY__"
    }
}

class AdjustCreditLotUseCase(
    private val tenantRepository: TenantRepository,
    private val creditRepository: CreditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: AdjustCreditLotRequest): DomainResult<AdjustCreditLotResult> {
        val operationId = when (val res = CreditOperationPolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reason = when (val res = CreditOperationPolicy.requireReason(request.reason, "penyesuaian saldo kredit")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        if (request.quantityDelta == 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "quantity_delta penyesuaian tidak boleh 0.", "quantityDelta"),
            )
        }

        var shortCircuitReplay: AdjustCreditLotResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val existing = when (val res = creditRepository.getLedgerBySourceReference(operationId)) {
                    is DomainResult.Success -> res.value.firstOrNull { it.entryType == CreditLedgerEntryType.ADJUSTMENT }
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existing != null) {
                    val lot = when (val res = creditRepository.getLotById(existing.lotIdRef)) {
                        is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                            DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan."),
                        )
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val entries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val balance = when (val res = CreditPolicy.calculateLotBalance(lot, entries)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    shortCircuitReplay = AdjustCreditLotResult(lot, existing, balance, idempotentReplay = true)
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val lot = when (val res = creditRepository.getLotById(request.lotInternalId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan.", "lotInternalId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val tenant = when (val res = tenantRepository.getByTenantId(lot.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan.", "tenantId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val eligibility = CreditPolicy.validateCreditEligibility(tenant)
                if (eligibility is DomainResult.Failure) return@executeWithAudit eligibility

                val entries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val beforeBalance = when (val res = CreditPolicy.calculateLotBalance(lot, entries)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val afterBalanceLong = beforeBalance.toLong() + request.quantityDelta.toLong()
                if (afterBalanceLong < 0L) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CREDIT_INSUFFICIENT,
                            "Penyesuaian membuat saldo lot ${lot.lotId} menjadi negatif ($afterBalanceLong).",
                            "quantityDelta",
                        ),
                    )
                }
                if (afterBalanceLong > Int.MAX_VALUE.toLong()) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.VALIDATION_ERROR, "Saldo lot melebihi batas integer.", "quantityDelta"),
                    )
                }
                val afterBalance = afterBalanceLong.toInt()
                val now = clockEpochMs()

                val entry = CreditLedgerEntry(
                    id = idGenerator(),
                    entryId = "LED-${idGenerator().take(8).uppercase()}",
                    lotIdRef = lot.id,
                    tenantId = lot.tenantId,
                    entryType = CreditLedgerEntryType.ADJUSTMENT,
                    quantityDelta = request.quantityDelta,
                    occurredAt = now,
                    sourceReference = operationId,
                    evidenceDigest = null,
                    evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
                    note = reason,
                    createdAt = now,
                )
                val appendRes = creditRepository.appendLedgerEntry(entry, now)
                if (appendRes is DomainResult.Failure) return@executeWithAudit appendRes

                val previousStatus = lot.status.name
                val newStatus = CreditOperationPolicy.resolveStatusAfterBalanceChange(
                    currentStatus = lot.status,
                    expiresAt = lot.expiresAt,
                    newBalance = afterBalance,
                    nowEpochMs = now,
                )
                val updatedLot = if (newStatus != lot.status) {
                    lot.copy(status = newStatus, updatedAt = now).also {
                        val updRes = creditRepository.updateLot(it)
                        if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                    }
                } else {
                    lot
                }

                DomainResult.Success(AdjustPayload(updatedLot, entry, beforeBalance, afterBalance, previousStatus))
            },
            auditRequestBuilder = { payload ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = CreditAuditActions.ADMIN_ACTOR_ID,
                    action = CreditAuditActions.CREDIT_LOT_ADJUSTED,
                    entityType = CreditAuditActions.ENTITY_CREDIT_LOTS,
                    entityId = payload.lot.lotId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = CreditAuditActions.lotAdjustedMetadataJson(
                        operationId = operationId,
                        lot = payload.lot,
                        ledgerEntry = payload.entry,
                        beforeBalance = payload.beforeBalance,
                        afterBalance = payload.afterBalance,
                        previousStatus = payload.previousStatus,
                    ),
                )
            },
        )

        val replay = shortCircuitReplay
        if (replay != null) return DomainResult.Success(replay)

        return when (audited) {
            is DomainResult.Success -> {
                val p = audited.value.value
                DomainResult.Success(AdjustCreditLotResult(p.lot, p.entry, p.afterBalance, idempotentReplay = false))
            }
            is DomainResult.Failure -> audited
        }
    }

    private data class AdjustPayload(
        val lot: CreditLot,
        val entry: CreditLedgerEntry,
        val beforeBalance: Int,
        val afterBalance: Int,
        val previousStatus: String,
    )

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__CREDIT_ADJUST_IDEMPOTENT_REPLAY__"
    }
}

class ReverseCreditEntryUseCase(
    private val tenantRepository: TenantRepository,
    private val creditRepository: CreditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: ReverseCreditEntryRequest): DomainResult<ReverseCreditEntryResult> {
        val operationId = when (val res = CreditOperationPolicy.requireOperationId(request.operationId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val reason = when (val res = CreditOperationPolicy.requireReason(request.reason, "pembalikan (reversal) entri ledger")) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        var shortCircuitReplay: ReverseCreditEntryResult? = null
        val audited = auditService.executeWithAudit(
            mutation = {
                val existing = when (val res = creditRepository.getLedgerBySourceReference(operationId)) {
                    is DomainResult.Success -> res.value.firstOrNull { it.entryType == CreditLedgerEntryType.REVERSAL }
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (existing != null) {
                    val lot = when (val res = creditRepository.getLotById(existing.lotIdRef)) {
                        is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                            DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan."),
                        )
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val entries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val balance = when (val res = CreditPolicy.calculateLotBalance(lot, entries)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    shortCircuitReplay = ReverseCreditEntryResult(lot, existing, balance, idempotentReplay = true)
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.CONFLICT, INTERNAL_REPLAY_SENTINEL),
                    )
                }

                val targetEntry = when (val res = creditRepository.getLedgerEntryById(request.targetEntryId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Entri ledger yang akan dibalik tidak ditemukan.", "targetEntryId"),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (targetEntry.entryType == CreditLedgerEntryType.GRANT) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.VALIDATION_ERROR,
                            "Entri GRANT awal lot tidak dapat dibalik; gunakan penyesuaian (ADJUSTMENT) bila diperlukan.",
                            "targetEntryId",
                        ),
                    )
                }
                if (targetEntry.entryType == CreditLedgerEntryType.REVERSAL) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.VALIDATION_ERROR,
                            "Entri REVERSAL tidak dapat dibalik ulang.",
                            "targetEntryId",
                        ),
                    )
                }

                val lot = when (val res = creditRepository.getLotById(targetEntry.lotIdRef)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan."),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val tenant = when (val res = tenantRepository.getByTenantId(lot.tenantId)) {
                    is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Tenant tidak ditemukan."),
                    )
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val eligibility = CreditPolicy.validateCreditEligibility(tenant)
                if (eligibility is DomainResult.Failure) return@executeWithAudit eligibility

                val lotEntries = when (val res = creditRepository.getLedgerByLot(lot.id)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val alreadyReversed = lotEntries.any {
                    it.entryType == CreditLedgerEntryType.REVERSAL &&
                        extractReversedTargetEntryId(it.note) == targetEntry.entryId
                }
                if (alreadyReversed) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CONFLICT,
                            "Entri ${targetEntry.entryId} sudah pernah dibalik (REVERSAL).",
                            "targetEntryId",
                        ),
                    )
                }

                val beforeBalance = when (val res = CreditPolicy.calculateLotBalance(lot, lotEntries)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                val reverseDelta = -targetEntry.quantityDelta
                val afterBalanceLong = beforeBalance.toLong() + reverseDelta.toLong()
                if (afterBalanceLong < 0L) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CREDIT_INSUFFICIENT,
                            "Reversal membuat saldo lot ${lot.lotId} menjadi negatif ($afterBalanceLong).",
                            "quantityDelta",
                        ),
                    )
                }
                val afterBalance = afterBalanceLong.toInt()
                val now = clockEpochMs()

                val reversalEntry = CreditLedgerEntry(
                    id = idGenerator(),
                    entryId = "LED-${idGenerator().take(8).uppercase()}",
                    lotIdRef = lot.id,
                    tenantId = lot.tenantId,
                    entryType = CreditLedgerEntryType.REVERSAL,
                    quantityDelta = reverseDelta,
                    occurredAt = now,
                    sourceReference = operationId,
                    evidenceDigest = null,
                    evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
                    note = "${REVERSAL_PREFIX}${targetEntry.entryId}] $reason",
                    createdAt = now,
                )
                val appendRes = creditRepository.appendLedgerEntry(reversalEntry, now)
                if (appendRes is DomainResult.Failure) return@executeWithAudit appendRes

                val previousStatus = lot.status.name
                val newStatus = CreditOperationPolicy.resolveStatusAfterBalanceChange(
                    currentStatus = lot.status,
                    expiresAt = lot.expiresAt,
                    newBalance = afterBalance,
                    nowEpochMs = now,
                )
                val updatedLot = if (newStatus != lot.status) {
                    lot.copy(status = newStatus, updatedAt = now).also {
                        val updRes = creditRepository.updateLot(it)
                        if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                    }
                } else {
                    lot
                }

                DomainResult.Success(
                    ReversePayload(updatedLot, targetEntry, reversalEntry, beforeBalance, afterBalance, previousStatus),
                )
            },
            auditRequestBuilder = { p ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = CreditAuditActions.ADMIN_ACTOR_ID,
                    action = CreditAuditActions.CREDIT_ENTRY_REVERSED,
                    entityType = CreditAuditActions.ENTITY_CREDIT_LEDGER,
                    entityId = p.reversalEntry.entryId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = CreditAuditActions.entryReversedMetadataJson(
                        operationId = operationId,
                        lot = p.lot,
                        targetEntry = p.targetEntry,
                        reversalEntry = p.reversalEntry,
                        beforeBalance = p.beforeBalance,
                        afterBalance = p.afterBalance,
                        previousStatus = p.previousStatus,
                    ),
                )
            },
        )

        val replay = shortCircuitReplay
        if (replay != null) return DomainResult.Success(replay)

        return when (audited) {
            is DomainResult.Success -> {
                val p = audited.value.value
                DomainResult.Success(
                    ReverseCreditEntryResult(p.lot, p.reversalEntry, p.afterBalance, idempotentReplay = false),
                )
            }
            is DomainResult.Failure -> audited
        }
    }

    private data class ReversePayload(
        val lot: CreditLot,
        val targetEntry: CreditLedgerEntry,
        val reversalEntry: CreditLedgerEntry,
        val beforeBalance: Int,
        val afterBalance: Int,
        val previousStatus: String,
    )

    private companion object {
        const val INTERNAL_REPLAY_SENTINEL = "__CREDIT_REVERSE_IDEMPOTENT_REPLAY__"
    }
}

/**
 * Evaluasi idempotent expiry lot kredit yang telah melewati `expiresAt`.
 * Saldo tersisa dihapuskan melalui entri append-only `EXPIRE` agar saldo menjadi 0 (tidak pernah negatif).
 */
class ExpireCreditLotsUseCase(
    private val creditRepository: CreditRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(): DomainResult<CreditExpirySummary> {
        val now = clockEpochMs()
        val lots = when (val res = creditRepository.getAllLots()) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        var expiredCount = 0
        var expiredQtyTotal = 0L
        for (lot in lots) {
            if (lot.status != CreditLotStatus.ACTIVE || lot.expiresAt > now) {
                continue
            }
            val expireSourceRef = "EXPIRE:${lot.id}"
            val audited = auditService.executeWithAudit(
                mutation = {
                    val fresh = when (val res = creditRepository.getLotById(lot.id)) {
                        is DomainResult.Success -> res.value ?: return@executeWithAudit DomainResult.Failure(
                            DomainError(DomainErrorCode.NOT_FOUND, "Credit lot tidak ditemukan."),
                        )
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    if (fresh.status != CreditLotStatus.ACTIVE || fresh.expiresAt > now) {
                        return@executeWithAudit DomainResult.Success(ExpirePayload(fresh, 0, fresh.status.name, null))
                    }
                    val entries = when (val res = creditRepository.getLedgerByLot(fresh.id)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val alreadyHasExpire = entries.any { it.sourceReference == expireSourceRef }
                    val remaining = when (val res = CreditPolicy.calculateLotBalance(fresh, entries)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    var ledgerEntryId: String? = null
                    if (remaining > 0 && !alreadyHasExpire) {
                        val expireEntry = CreditLedgerEntry(
                            id = idGenerator(),
                            entryId = "LED-${idGenerator().take(8).uppercase()}",
                            lotIdRef = fresh.id,
                            tenantId = fresh.tenantId,
                            entryType = CreditLedgerEntryType.EXPIRE,
                            quantityDelta = -remaining,
                            occurredAt = now,
                            sourceReference = expireSourceRef,
                            evidenceDigest = null,
                            evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
                            note = "Kedaluwarsa otomatis setelah 12 bulan kalender.",
                            createdAt = now,
                        )
                        val appendRes = creditRepository.appendLedgerEntry(expireEntry, now)
                        if (appendRes is DomainResult.Failure) return@executeWithAudit appendRes
                        ledgerEntryId = expireEntry.entryId
                    }
                    val updated = fresh.copy(status = CreditLotStatus.EXPIRED, updatedAt = now)
                    val updRes = creditRepository.updateLot(updated)
                    if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                    DomainResult.Success(ExpirePayload(updated, remaining, fresh.status.name, ledgerEntryId))
                },
                auditRequestBuilder = { p ->
                    AuditRecordRequest(
                        actorType = AuditActorType.SYSTEM,
                        actorId = CreditAuditActions.SYSTEM_ACTOR_ID,
                        action = CreditAuditActions.CREDIT_LOT_EXPIRED,
                        entityType = CreditAuditActions.ENTITY_CREDIT_LOTS,
                        entityId = p.lot.lotId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Lot kredit kedaluwarsa (12 bulan kalender terlewati).",
                        metadataJson = CreditAuditActions.lotExpiredMetadataJson(
                            lot = p.lot,
                            expiredQuantity = p.expiredQty,
                            previousStatus = p.previousStatus,
                            evaluatedAtEpochMs = now,
                            ledgerEntryId = p.ledgerEntryId,
                        ),
                    )
                },
            )
            when (audited) {
                is DomainResult.Failure -> return audited
                is DomainResult.Success -> {
                    val p = audited.value.value
                    if (p.previousStatus == CreditLotStatus.ACTIVE.name) {
                        expiredCount++
                        expiredQtyTotal += p.expiredQty.toLong()
                    }
                }
            }
        }
        return DomainResult.Success(
            CreditExpirySummary(
                evaluatedCount = lots.size,
                expiredLotsCount = expiredCount,
                expiredQuantityTotal = expiredQtyTotal,
            ),
        )
    }

    private data class ExpirePayload(
        val lot: CreditLot,
        val expiredQty: Int,
        val previousStatus: String,
        val ledgerEntryId: String?,
    )
}

/**
 * Boundary fail-closed untuk rekonsiliasi bukti konsumsi kredit Laundry.
 * Tetap DISABLED hingga signed evidence contract diverifikasi.
 */
class ReconcileLaundryCreditConsumptionUseCase {
    operator fun invoke(
        @Suppress("UNUSED_PARAMETER") tenantId: String,
        @Suppress("UNUSED_PARAMETER") signedEvidence: String,
        @Suppress("UNUSED_PARAMETER") evidenceContractVersion: String,
    ): DomainResult<Unit> = CreditPolicy.validateLaundryReconciliationAllowed()
}

private const val REVERSAL_PREFIX = "[REVERSAL_OF:"

internal fun extractReversedTargetEntryId(note: String?): String? {
    if (note == null || !note.startsWith(REVERSAL_PREFIX)) return null
    val end = note.indexOf(']')
    if (end <= REVERSAL_PREFIX.length) return null
    return note.substring(REVERSAL_PREFIX.length, end).takeIf { it.isNotBlank() }
}

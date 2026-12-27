package com.sumberbarokah.adminapp.domain.model

/**
 * Lot kredit transaksi khusus model PERFUME_PARTNER_CREDIT.
 * Terpisah sepenuhnya dari Subscription, LicenseRecord, dan poin loyalitas.
 */
data class CreditLot(
    val id: String,
    val lotId: String,
    val productId: String,
    val tenantId: String,
    val grantedQuantity: Int,
    val receivedAt: Long,
    val expiresAt: Long,
    val sourcePaymentIdRef: String?,
    val status: CreditLotStatus,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Entri append-only ledger kredit mitra parfum.
 */
data class CreditLedgerEntry(
    val id: String,
    val entryId: String,
    val lotIdRef: String,
    val tenantId: String,
    val entryType: CreditLedgerEntryType,
    val quantityDelta: Int,
    val occurredAt: Long,
    val sourceReference: String?,
    val evidenceDigest: String?,
    val evidenceStatus: CreditEvidenceStatus,
    val note: String?,
    val createdAt: Long,
)

/**
 * Saldo turunan dari grantedQuantity dan ledger delta yang valid (tidak boleh diedit langsung).
 */
data class CreditLotBalance(
    val lot: CreditLot,
    val remainingBalance: Int,
)

data class CreditAllocationPlanItem(
    val lotIdRef: String,
    val lotBusinessId: String,
    val quantityToConsume: Int,
    val remainingAfter: Int,
)

data class CreditAllocationPlan(
    val totalRequested: Int,
    val items: List<CreditAllocationPlanItem>,
    val totalRemainingAfter: Int,
)

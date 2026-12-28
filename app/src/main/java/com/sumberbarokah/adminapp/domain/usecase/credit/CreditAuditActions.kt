package com.sumberbarokah.adminapp.domain.usecase.credit

import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlanItem
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions

/**
 * Konstanta aksi audit dan serializer JSON aman untuk modul Credit Lots & Ledger (T10).
 * Tidak pernah memuat PIN, secret, token, atau bukti sensitif.
 */
object CreditAuditActions {
    const val ENTITY_CREDIT_LOTS = "credit_lots"
    const val ENTITY_CREDIT_LEDGER = "credit_ledger"
    const val ADMIN_ACTOR_ID = "local_admin"
    const val SYSTEM_ACTOR_ID = "local_system"

    const val CREDIT_LOT_GRANTED = "CREDIT_LOT_GRANTED"
    const val CREDIT_CONSUMED_FEFO = "CREDIT_CONSUMED_FEFO"
    const val CREDIT_LOT_ADJUSTED = "CREDIT_LOT_ADJUSTED"
    const val CREDIT_ENTRY_REVERSED = "CREDIT_ENTRY_REVERSED"
    const val CREDIT_LOT_EXPIRED = "CREDIT_LOT_EXPIRED"

    fun lotGrantedMetadataJson(
        operationId: String,
        lot: CreditLot,
        ledgerEntry: CreditLedgerEntry,
        sourcePaymentBusinessId: String?,
    ): String = PlanAuditActions.jsonObject(
        "operationId" to operationId,
        "lotInternalId" to lot.id,
        "lotId" to lot.lotId,
        "productId" to lot.productId,
        "tenantId" to lot.tenantId,
        "grantedQuantity" to lot.grantedQuantity,
        "receivedAt" to lot.receivedAt,
        "expiresAt" to lot.expiresAt,
        "sourcePaymentId" to sourcePaymentBusinessId,
        "ledgerEntryId" to ledgerEntry.entryId,
        "status" to lot.status.name,
    )

    fun fefoConsumedMetadataJson(
        operationId: String,
        tenantId: String,
        totalConsumed: Int,
        totalRemainingAfter: Int,
        items: List<CreditAllocationPlanItem>,
    ): String {
        val itemsJson = items.joinToString(",") { item ->
            PlanAuditActions.jsonObject(
                "lotIdRef" to item.lotIdRef,
                "lotId" to item.lotBusinessId,
                "consumed" to item.quantityToConsume,
                "remainingAfter" to item.remainingAfter,
            )
        }
        return "{\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\"," +
            "\"tenantId\":\"${PlanAuditActions.escapeJson(tenantId)}\"," +
            "\"totalConsumed\":$totalConsumed," +
            "\"totalRemainingAfter\":$totalRemainingAfter," +
            "\"allocations\":[$itemsJson]}"
    }

    fun lotAdjustedMetadataJson(
        operationId: String,
        lot: CreditLot,
        ledgerEntry: CreditLedgerEntry,
        beforeBalance: Int,
        afterBalance: Int,
        previousStatus: String,
    ): String = PlanAuditActions.jsonObject(
        "operationId" to operationId,
        "lotId" to lot.lotId,
        "tenantId" to lot.tenantId,
        "ledgerEntryId" to ledgerEntry.entryId,
        "quantityDelta" to ledgerEntry.quantityDelta,
        "beforeBalance" to beforeBalance,
        "afterBalance" to afterBalance,
        "beforeStatus" to previousStatus,
        "afterStatus" to lot.status.name,
    )

    fun entryReversedMetadataJson(
        operationId: String,
        lot: CreditLot,
        targetEntry: CreditLedgerEntry,
        reversalEntry: CreditLedgerEntry,
        beforeBalance: Int,
        afterBalance: Int,
        previousStatus: String,
    ): String = PlanAuditActions.jsonObject(
        "operationId" to operationId,
        "lotId" to lot.lotId,
        "tenantId" to lot.tenantId,
        "reversedEntryId" to targetEntry.entryId,
        "reversalEntryId" to reversalEntry.entryId,
        "quantityDelta" to reversalEntry.quantityDelta,
        "beforeBalance" to beforeBalance,
        "afterBalance" to afterBalance,
        "beforeStatus" to previousStatus,
        "afterStatus" to lot.status.name,
    )

    fun lotExpiredMetadataJson(
        lot: CreditLot,
        expiredQuantity: Int,
        previousStatus: String,
        evaluatedAtEpochMs: Long,
        ledgerEntryId: String?,
    ): String = PlanAuditActions.jsonObject(
        "lotId" to lot.lotId,
        "tenantId" to lot.tenantId,
        "expiredQuantity" to expiredQuantity,
        "expiresAt" to lot.expiresAt,
        "evaluatedAt" to evaluatedAtEpochMs,
        "beforeStatus" to previousStatus,
        "afterStatus" to lot.status.name,
        "ledgerEntryId" to ledgerEntryId,
    )
}

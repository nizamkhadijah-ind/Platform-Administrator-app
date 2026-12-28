package com.sumberbarokah.adminapp.domain.usecase.payment

import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions

/**
 * Konstanta aksi audit dan serializer JSON aman untuk modul Manual Payment & Allocation (T09).
 * Tidak pernah memuat PIN, secret, token, isi bukti pembayaran, atau URI mentah (`content://`/`file:///`).
 */
object PaymentAuditActions {
    const val ENTITY_PAYMENTS = "payments"
    const val ENTITY_PAYMENT_ALLOCATIONS = "payment_allocations"
    const val ADMIN_ACTOR_ID = "local_admin"

    const val PAYMENT_RECORDED = "PAYMENT_RECORDED"
    const val PAYMENT_PROOF_UPDATED = "PAYMENT_PROOF_UPDATED"
    const val PAYMENT_VERIFIED = "PAYMENT_VERIFIED"
    const val PAYMENT_REJECTED = "PAYMENT_REJECTED"
    const val PAYMENT_VOIDED = "PAYMENT_VOIDED"
    const val PAYMENT_ALLOCATED = "PAYMENT_ALLOCATED"

    fun recordedMetadataJson(payment: Payment): String =
        "{\"before\":null,\"after\":${paymentSnapshot(payment)}}"

    fun proofUpdatedMetadataJson(
        before: Payment,
        after: Payment,
    ): String =
        "{\"before\":${paymentSnapshot(before)},\"after\":${paymentSnapshot(after)}}"

    fun statusChangedMetadataJson(
        before: Payment,
        after: Payment,
        reauthenticated: Boolean,
    ): String =
        "{\"reauthenticated\":$reauthenticated,\"before\":${paymentSnapshot(before)},\"after\":${paymentSnapshot(after)}}"

    fun allocatedMetadataJson(
        operationId: String,
        payment: Payment,
        allocation: PaymentAllocation,
        totalAllocatedAfter: Long,
        remainingAmountAfter: Long,
    ): String = PlanAuditActions.jsonObject(
        "operationId" to operationId,
        "allocationId" to allocation.id,
        "paymentId" to payment.paymentId,
        "paymentIdRef" to allocation.paymentIdRef,
        "productId" to payment.productId,
        "tenantId" to payment.tenantId,
        "targetType" to allocation.targetType.name,
        "targetId" to allocation.targetId,
        "allocatedAmount" to allocation.allocatedAmount,
        "totalAllocatedAfter" to totalAllocatedAfter,
        "remainingAmountAfter" to remainingAmountAfter,
        "currency" to payment.currency,
    )

    fun paymentSnapshot(payment: Payment): String = PlanAuditActions.jsonObject(
        "id" to payment.id,
        "paymentId" to payment.paymentId,
        "productId" to payment.productId,
        "tenantId" to payment.tenantId,
        "amount" to payment.amount,
        "currency" to payment.currency,
        "method" to payment.method.name,
        "referenceNumber" to payment.referenceNumber,
        "hasAttachment" to !payment.proofUri.isNullOrBlank(),
        "paidAt" to payment.paidAt,
        "status" to payment.status.name,
        "verifiedAt" to payment.verifiedAt,
        "verificationNote" to payment.verificationNote,
    )
}

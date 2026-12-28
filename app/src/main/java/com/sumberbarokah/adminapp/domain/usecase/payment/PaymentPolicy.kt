package com.sumberbarokah.adminapp.domain.usecase.payment

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain

/**
 * Keputusan verifikasi pembayaran manual oleh administrator.
 */
enum class PaymentVerificationDecision {
    VERIFY,
    REJECT,
    VOID,
}

/**
 * Kebijakan domain murni untuk pencatatan, bukti SAF, verifikasi/penolakan, dan alokasi pembayaran (T09).
 */
object PaymentPolicy {
    const val DEFAULT_CURRENCY = "IDR"
    const val MAX_REFERENCE_LENGTH = 128
    const val MAX_NOTE_LENGTH = 500
    const val MAX_OPERATION_ID_LENGTH = 128
    const val MAX_PROOF_URI_LENGTH = 1024

    private val PAYMENT_ID_REGEX = Regex("^[A-Z0-9][A-Z0-9_-]{2,63}$")
    private val CURRENCY_REGEX = Regex("^[A-Z]{3}$")
    private val OPERATION_ID_REGEX = Regex("^[A-Za-z0-9._:-]{4,128}$")

    val ALLOWED_INITIAL_STATUSES: Set<PaymentStatus> = setOf(
        PaymentStatus.RECORDED,
        PaymentStatus.PENDING_VERIFICATION,
    )

    val SUPPORTED_PROOF_MIME_PREFIXES: Set<String> = setOf(
        "image/",
    )

    val SUPPORTED_PROOF_MIME_EXACT: Set<String> = setOf(
        "application/pdf",
    )

    fun normalizePaymentId(raw: String): DomainResult<String> {
        val normalized = raw.trim().uppercase()
        if (!PAYMENT_ID_REGEX.matches(normalized)) {
            return validationFailure(
                "payment_id harus 3-64 karakter (huruf kapital, angka, tanda hubung, atau underscore).",
                "paymentId",
            )
        }
        return DomainResult.Success(normalized)
    }

    fun normalizeCurrency(raw: String?): DomainResult<String> {
        val normalized = raw?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: DEFAULT_CURRENCY
        if (!CURRENCY_REGEX.matches(normalized)) {
            return validationFailure("Mata uang harus kode ISO 3 huruf kapital (contoh: IDR).", "currency")
        }
        return DomainResult.Success(normalized)
    }

    fun validateAmount(amount: Long): DomainResult<Long> {
        if (amount <= 0L) {
            return validationFailure("Nominal pembayaran harus lebih besar dari 0.", "amount")
        }
        return DomainResult.Success(amount)
    }

    fun validateAllocatedAmount(amount: Long): DomainResult<Long> {
        if (amount <= 0L) {
            return validationFailure("Nominal alokasi harus lebih besar dari 0.", "allocatedAmount")
        }
        return DomainResult.Success(amount)
    }

    fun validateInitialStatus(status: PaymentStatus): DomainResult<PaymentStatus> {
        if (status !in ALLOWED_INITIAL_STATUSES) {
            return validationFailure(
                "Status awal pembayaran tidak boleh ${status.name}. Gunakan PENDING_VERIFICATION atau RECORDED.",
                "status",
            )
        }
        return DomainResult.Success(status)
    }

    fun normalizeReferenceNumber(raw: String?): DomainResult<String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DomainResult.Success(null)
        if (trimmed.length > MAX_REFERENCE_LENGTH) {
            return validationFailure("Nomor referensi maksimal $MAX_REFERENCE_LENGTH karakter.", "referenceNumber")
        }
        return DomainResult.Success(trimmed)
    }

    fun validatePaidAt(paidAt: Long?): DomainResult<Long?> {
        if (paidAt != null && paidAt < 0L) {
            return validationFailure("Waktu pembayaran (paid_at) tidak valid.", "paidAt")
        }
        return DomainResult.Success(paidAt)
    }

    fun normalizeVerificationNote(raw: String?, required: Boolean, actionLabel: String): DomainResult<String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmed == null) {
            return if (required) {
                validationFailure("Catatan wajib diisi untuk $actionLabel.", "verificationNote")
            } else {
                DomainResult.Success(null)
            }
        }
        if (trimmed.length > MAX_NOTE_LENGTH) {
            return validationFailure("Catatan maksimal $MAX_NOTE_LENGTH karakter.", "verificationNote")
        }
        return DomainResult.Success(trimmed)
    }

    fun validateProofUri(raw: String?): DomainResult<String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DomainResult.Success(null)
        if (trimmed.length > MAX_PROOF_URI_LENGTH) {
            return validationFailure("URI bukti pembayaran melebihi batas panjang aman.", "proofUri")
        }
        if (!trimmed.startsWith("content://", ignoreCase = true) &&
            !trimmed.startsWith("file://", ignoreCase = true)
        ) {
            return validationFailure(
                "Bukti pembayaran harus berupa URI privat lokal dari Android SAF (content:// atau file://).",
                "proofUri",
            )
        }
        return DomainResult.Success(trimmed)
    }

    fun isSupportedProofMimeType(mimeType: String?): Boolean {
        val normalized = mimeType?.trim()?.lowercase()?.substringBefore(';')?.trim() ?: return false
        if (normalized in SUPPORTED_PROOF_MIME_EXACT) return true
        return SUPPORTED_PROOF_MIME_PREFIXES.any { normalized.startsWith(it) }
    }

    fun requireOperationId(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_OPERATION_ID_LENGTH || !OPERATION_ID_REGEX.matches(trimmed)) {
            return validationFailure(
                "operationId wajib diisi (4-128 karakter alfanumerik, titik, titik dua, strip, atau underscore).",
                "operationId",
            )
        }
        return DomainResult.Success(trimmed)
    }

    /**
     * Memvalidasi transisi status pembayaran untuk keputusan verify/reject/void.
     * Mengembalikan Pair(targetStatus, isIdempotentReplay).
     */
    fun resolveDecisionTransition(
        currentStatus: PaymentStatus,
        decision: PaymentVerificationDecision,
    ): DomainResult<Pair<PaymentStatus, Boolean>> {
        val targetStatus = when (decision) {
            PaymentVerificationDecision.VERIFY -> PaymentStatus.VERIFIED
            PaymentVerificationDecision.REJECT -> PaymentStatus.REJECTED
            PaymentVerificationDecision.VOID -> PaymentStatus.VOIDED
        }
        if (currentStatus == targetStatus) {
            return DomainResult.Success(targetStatus to true)
        }
        return when (currentStatus) {
            PaymentStatus.RECORDED, PaymentStatus.PENDING_VERIFICATION -> {
                DomainResult.Success(targetStatus to false)
            }
            PaymentStatus.VERIFIED -> DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Pembayaran sudah berstatus VERIFIED dan tidak dapat diubah ke ${targetStatus.name} melalui jalur verifikasi biasa.",
                    "status",
                ),
            )
            PaymentStatus.REJECTED -> DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Pembayaran berstatus REJECTED tidak dapat diubah ke ${targetStatus.name} melalui jalur verifikasi biasa.",
                    "status",
                ),
            )
            PaymentStatus.VOIDED -> DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Pembayaran berstatus VOIDED tidak dapat diubah ke ${targetStatus.name} melalui jalur verifikasi biasa.",
                    "status",
                ),
            )
        }
    }

    fun canAttachOrUpdateProof(status: PaymentStatus): Boolean =
        status == PaymentStatus.RECORDED || status == PaymentStatus.PENDING_VERIFICATION

    fun validateAllocationCapacity(
        payment: Payment,
        existingAllocatedTotal: Long,
        newAllocationAmount: Long,
    ): DomainResult<Pair<Long, Long>> {
        if (payment.status != PaymentStatus.VERIFIED) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Hanya pembayaran berstatus VERIFIED yang boleh dialokasikan (status saat ini: ${payment.status.name}).",
                    "status",
                ),
            )
        }
        if (newAllocationAmount <= 0L) {
            return validationFailure("Nominal alokasi harus lebih besar dari 0.", "allocatedAmount")
        }
        if (existingAllocatedTotal < 0L) {
            return validationFailure("Total alokasi sebelumnya tidak valid.", "existingAllocatedTotal")
        }
        val totalAfter = try {
            Math.addExact(existingAllocatedTotal, newAllocationAmount)
        } catch (_: ArithmeticException) {
            return validationFailure("Total alokasi melebihi batas integer aman.", "allocatedAmount")
        }
        if (totalAfter > payment.amount) {
            val remaining = (payment.amount - existingAllocatedTotal).coerceAtLeast(0L)
            return validationFailure(
                "Nominal alokasi ($newAllocationAmount) melebihi sisa pembayaran yang tersedia ($remaining).",
                "allocatedAmount",
            )
        }
        return DomainResult.Success(totalAfter to (payment.amount - totalAfter))
    }

    fun validateAllocationTargetCustomerModel(
        targetType: PaymentAllocationTargetType,
        customerModel: CustomerModel,
    ): DomainResult<Unit> {
        val domain = when (targetType) {
            PaymentAllocationTargetType.SUBSCRIPTION -> RightDomain.SUBSCRIPTION
            PaymentAllocationTargetType.CREDIT_LOT -> RightDomain.CREDIT
        }
        return EntitlementBoundary.validateRightDomainUsage(
            customerModel = customerModel,
            targetDomain = domain,
        )
    }

    private fun validationFailure(message: String, field: String? = null): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}

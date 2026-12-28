package com.sumberbarokah.adminapp.domain.usecase.credit

import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult

/**
 * Validasi input operasional untuk modul Credit Lots & Ledger (T10).
 * Aturan matematis saldo, FEFO, dan expiry 12 bulan tetap bersumber tunggal dari CreditPolicy.
 */
object CreditOperationPolicy {
    const val MAX_REASON_LENGTH = 500
    const val MAX_OPERATION_ID_LENGTH = 128

    private val LOT_ID_REGEX = Regex("^[A-Z0-9][A-Z0-9_-]{2,63}$")
    private val OPERATION_ID_REGEX = Regex("^[A-Za-z0-9._:-]{4,128}$")

    fun normalizeLotId(raw: String): DomainResult<String> {
        val normalized = raw.trim().uppercase()
        if (!LOT_ID_REGEX.matches(normalized)) {
            return validationFailure(
                "lot_id harus 3-64 karakter (huruf kapital, angka, tanda hubung, atau underscore).",
                "lotId",
            )
        }
        return DomainResult.Success(normalized)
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

    fun requireReason(raw: String?, actionLabel: String): DomainResult<String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return validationFailure("Alasan wajib diisi untuk $actionLabel.", "reason")
        }
        if (trimmed.length > MAX_REASON_LENGTH) {
            return validationFailure("Alasan maksimal $MAX_REASON_LENGTH karakter.", "reason")
        }
        return DomainResult.Success(trimmed)
    }

    fun normalizeOptionalReason(raw: String?): DomainResult<String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DomainResult.Success(null)
        if (trimmed.length > MAX_REASON_LENGTH) {
            return validationFailure("Alasan maksimal $MAX_REASON_LENGTH karakter.", "reason")
        }
        return DomainResult.Success(trimmed)
    }

    fun validateReceivedAt(receivedAt: Long): DomainResult<Long> {
        if (receivedAt < 0L) {
            return validationFailure("received_at tidak valid (tidak boleh negatif).", "receivedAt")
        }
        return DomainResult.Success(receivedAt)
    }

    fun resolveStatusAfterBalanceChange(
        currentStatus: CreditLotStatus,
        expiresAt: Long,
        newBalance: Int,
        nowEpochMs: Long,
    ): CreditLotStatus = when {
        currentStatus == CreditLotStatus.REVOKED -> CreditLotStatus.REVOKED
        expiresAt <= nowEpochMs -> CreditLotStatus.EXPIRED
        newBalance <= 0 -> CreditLotStatus.EXHAUSTED
        else -> CreditLotStatus.ACTIVE
    }

    private fun validationFailure(message: String, field: String? = null): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}

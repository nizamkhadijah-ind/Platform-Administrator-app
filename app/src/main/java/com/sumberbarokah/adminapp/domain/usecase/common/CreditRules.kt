package com.sumberbarokah.adminapp.domain.usecase.common

import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlanItem
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotBalance
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import java.time.Instant
import java.time.ZoneOffset

/**
 * Aturan bisnis kredit mitra parfum sesuai docs/03-DATABASE-SCHEMA.md (§2.13, §2.14, §4, §5)
 * dan docs/05-API-CONTRACT.md (§3.8).
 *
 * Catatan konsistensi saldo:
 * - Setiap lot memiliki baseline `grantedQuantity > 0`.
 * - Entri ledger bertipe `GRANT` merekam grant awal lot dan tidak dijumlahkan ulang ke
 *   `grantedQuantity` agar tidak terjadi penghitungan ganda.
 * - Entri `CONSUME`, `EXPIRE`, `ADJUSTMENT`, dan `REVERSAL` dengan status bukti
 *   `NOT_REQUIRED` atau `VERIFIED` memodifikasi saldo lot.
 * - Rekonsiliasi bukti konsumsi kredit Laundry tetap NONAKTIF sampai kontrak bukti bertanda tangan tersedia.
 */
object CreditPolicy {

    const val PARTNER_CREDIT_VALIDITY_MONTHS: Long = 12L

    private val FEFO_COMPARATOR: Comparator<CreditLotBalance> = compareBy<CreditLotBalance>(
        { it.lot.expiresAt },
        { it.lot.receivedAt },
        { it.lot.id },
    )

    fun validateCreditEligibility(tenant: Tenant): DomainResult<Unit> =
        EntitlementBoundary.validateRightDomainUsage(
            customerModel = tenant.customerModel,
            targetDomain = RightDomain.CREDIT,
        )

    fun validateLaundryReconciliationAllowed(): DomainResult.Failure = DomainResult.Failure(
        DomainError(
            code = DomainErrorCode.ADAPTER_UNAVAILABLE,
            message = "Rekonsiliasi kredit Laundry belum diaktifkan karena kontrak bukti bertanda tangan belum tersedia.",
            field = "evidenceContractVersion",
        ),
    )

    /**
     * Menghitung expiry menggunakan penambahan bulan kalender UTC (bukan asumsi 365 hari).
     * Contoh: 2024-02-29 + 12 bulan = 2025-02-28.
     */
    fun calculatePartnerCreditExpiryEpochMs(
        receivedAtEpochMs: Long,
        monthsToAdd: Long = PARTNER_CREDIT_VALIDITY_MONTHS,
    ): Long = Instant.ofEpochMilli(receivedAtEpochMs)
        .atZone(ZoneOffset.UTC)
        .plusMonths(monthsToAdd)
        .toInstant()
        .toEpochMilli()

    fun validateLotForCreate(
        lot: CreditLot,
        product: Product?,
        tenant: Tenant?,
    ): DomainResult<Unit> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${lot.productId} tidak ditemukan.", "productId"),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${lot.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        if (lot.productId != product.productId || tenant.productId != product.productId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "product_id credit lot dan tenant tidak cocok.", "productId"),
            )
        }
        if (lot.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "tenant_id credit lot tidak cocok.", "tenantId"),
            )
        }
        val eligibility = validateCreditEligibility(tenant)
        if (eligibility is DomainResult.Failure) return eligibility

        if (lot.grantedQuantity <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "granted_quantity harus lebih besar dari 0.", "grantedQuantity"),
            )
        }
        if (lot.expiresAt <= lot.receivedAt) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "expires_at harus lebih besar dari received_at.", "expiresAt"),
            )
        }
        return DomainResult.Success(Unit)
    }

    /**
     * Menghitung saldo lot dari grantedQuantity dan seluruh delta ledger settled yang valid.
     */
    fun calculateLotBalance(
        lot: CreditLot,
        ledgerEntries: List<CreditLedgerEntry>,
    ): DomainResult<Int> {
        if (lot.grantedQuantity <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "granted_quantity lot tidak valid.", "grantedQuantity"),
            )
        }
        var balance = lot.grantedQuantity.toLong()
        for (entry in ledgerEntries) {
            if (entry.lotIdRef != lot.id || entry.tenantId != lot.tenantId) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BINDING_MISMATCH,
                        "Entri ledger ${entry.entryId} tidak cocok dengan lot atau tenant.",
                        "lotIdRef",
                    ),
                )
            }
            if (entry.quantityDelta == 0) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "quantity_delta tidak boleh 0 pada entri ${entry.entryId}.",
                        "quantityDelta",
                    ),
                )
            }
            // Abaikan entri yang belum terverifikasi/ditolak dari saldo settled.
            if (entry.evidenceStatus == CreditEvidenceStatus.PENDING ||
                entry.evidenceStatus == CreditEvidenceStatus.REJECTED
            ) {
                continue
            }
            when (entry.entryType) {
                CreditLedgerEntryType.GRANT -> {
                    if (entry.quantityDelta < 0) {
                        return DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.VALIDATION_ERROR,
                                "Entri GRANT tidak boleh memiliki delta negatif.",
                                "quantityDelta",
                            ),
                        )
                    }
                    // GRANT awal lot sudah direpresentasikan oleh lot.grantedQuantity.
                }
                CreditLedgerEntryType.CONSUME -> {
                    if (entry.quantityDelta > 0) {
                        return DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.VALIDATION_ERROR,
                                "Entri CONSUME harus memiliki delta negatif.",
                                "quantityDelta",
                            ),
                        )
                    }
                    balance += entry.quantityDelta.toLong()
                }
                CreditLedgerEntryType.EXPIRE -> {
                    if (entry.quantityDelta > 0) {
                        return DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.VALIDATION_ERROR,
                                "Entri EXPIRE harus memiliki delta negatif.",
                                "quantityDelta",
                            ),
                        )
                    }
                    balance += entry.quantityDelta.toLong()
                }
                CreditLedgerEntryType.ADJUSTMENT,
                CreditLedgerEntryType.REVERSAL,
                -> {
                    balance += entry.quantityDelta.toLong()
                }
            }
        }
        if (balance < 0L) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CREDIT_INSUFFICIENT,
                    "Saldo lot ${lot.lotId} tidak boleh negatif.",
                    "remainingBalance",
                ),
            )
        }
        if (balance > Int.MAX_VALUE.toLong()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Saldo lot melebihi batas integer.", "remainingBalance"),
            )
        }
        return DomainResult.Success(balance.toInt())
    }

    /**
     * Memilih lot aktif, belum kedaluwarsa, bersaldo positif, terurut FEFO:
     * expiresAt ASC -> receivedAt ASC -> id ASC.
     */
    fun selectFefoLots(
        lotsWithBalance: List<CreditLotBalance>,
        tenantId: String,
        nowEpochMs: Long,
    ): List<CreditLotBalance> = lotsWithBalance
        .filter { item ->
            item.lot.tenantId == tenantId &&
                item.lot.status == CreditLotStatus.ACTIVE &&
                item.lot.expiresAt > nowEpochMs &&
                item.remainingBalance > 0
        }
        .sortedWith(FEFO_COMPARATOR)

    /**
     * Menyusun rencana konsumsi kredit FEFO tanpa membuat saldo negatif.
     * - Menolak tenant non-PERFUME_PARTNER_CREDIT (termasuk STANDARD_SUBSCRIPTION).
     * - Menolak rekonsiliasi bukti Laundry selama kontrak belum tersedia.
     * - Melewati lot kedaluwarsa atau nonaktif.
     */
    fun planFefoConsumption(
        tenant: Tenant,
        lotsWithBalance: List<CreditLotBalance>,
        quantityToConsume: Int,
        nowEpochMs: Long,
        isReconciliationFromLaundry: Boolean = false,
    ): DomainResult<CreditAllocationPlan> {
        val eligibility = validateCreditEligibility(tenant)
        if (eligibility is DomainResult.Failure) return eligibility

        if (isReconciliationFromLaundry) {
            return validateLaundryReconciliationAllowed()
        }
        if (quantityToConsume <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Jumlah konsumsi kredit harus lebih besar dari 0.", "quantityToConsume"),
            )
        }
        if (lotsWithBalance.any { it.remainingBalance < 0 }) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.CREDIT_INSUFFICIENT, "Terdapat lot dengan saldo negatif.", "remainingBalance"),
            )
        }

        val candidates = selectFefoLots(lotsWithBalance, tenant.tenantId, nowEpochMs)
        val totalAvailable = candidates.fold(0L) { acc, item -> acc + item.remainingBalance.toLong() }
        if (totalAvailable < quantityToConsume.toLong()) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CREDIT_INSUFFICIENT,
                    "Saldo kredit aktif tidak mencukupi (tersedia: $totalAvailable, dibutuhkan: $quantityToConsume).",
                    "quantityToConsume",
                ),
            )
        }

        var remainingNeeded = quantityToConsume
        val planItems = mutableListOf<CreditAllocationPlanItem>()
        for (candidate in candidates) {
            if (remainingNeeded == 0) break
            val consumeFromLot = minOf(candidate.remainingBalance, remainingNeeded)
            planItems.add(
                CreditAllocationPlanItem(
                    lotIdRef = candidate.lot.id,
                    lotBusinessId = candidate.lot.lotId,
                    quantityToConsume = consumeFromLot,
                    remainingAfter = candidate.remainingBalance - consumeFromLot,
                ),
            )
            remainingNeeded -= consumeFromLot
        }

        val totalRemainingAfter = (totalAvailable - quantityToConsume.toLong()).toInt()
        return DomainResult.Success(
            CreditAllocationPlan(
                totalRequested = quantityToConsume,
                items = planItems,
                totalRemainingAfter = totalRemainingAfter,
            ),
        )
    }

    /**
     * Memvalidasi entri ledger sebelum dimasukkan ke database.
     */
    fun validateLedgerEntry(
        entry: CreditLedgerEntry,
        lot: CreditLot?,
        tenant: Tenant?,
        currentLotBalance: Int,
        nowEpochMs: Long,
        isReconciliationFromLaundry: Boolean = false,
    ): DomainResult<Unit> {
        if (lot == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Credit lot ${entry.lotIdRef} tidak ditemukan.", "lotIdRef"),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${entry.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        val eligibility = validateCreditEligibility(tenant)
        if (eligibility is DomainResult.Failure) return eligibility

        if (entry.lotIdRef != lot.id || entry.tenantId != lot.tenantId || lot.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "Relasi lot dan tenant pada entri ledger tidak cocok.", "lotIdRef"),
            )
        }
        if (entry.quantityDelta == 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "quantity_delta tidak boleh 0.", "quantityDelta"),
            )
        }
        if (currentLotBalance < 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.CREDIT_INSUFFICIENT, "Saldo lot saat ini tidak boleh negatif.", "currentLotBalance"),
            )
        }

        return when (entry.entryType) {
            CreditLedgerEntryType.GRANT -> {
                if (entry.quantityDelta <= 0) {
                    DomainResult.Failure(
                        DomainError(DomainErrorCode.VALIDATION_ERROR, "GRANT harus memiliki delta positif.", "quantityDelta"),
                    )
                } else {
                    DomainResult.Success(Unit)
                }
            }
            CreditLedgerEntryType.CONSUME -> {
                if (isReconciliationFromLaundry && lot.productId == PlatformProductIds.LAUNDRY_MANAGEMENT) {
                    return validateLaundryReconciliationAllowed()
                }
                if (lot.status != CreditLotStatus.ACTIVE) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.VALIDATION_ERROR,
                            "Lot berstatus ${lot.status} tidak boleh dikonsumsi.",
                            "status",
                        ),
                    )
                }
                if (lot.expiresAt <= nowEpochMs) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.REQUEST_EXPIRED,
                            "Lot kredit ${lot.lotId} sudah kedaluwarsa dan tidak boleh dikonsumsi.",
                            "expiresAt",
                        ),
                    )
                }
                if (entry.quantityDelta >= 0) {
                    return DomainResult.Failure(
                        DomainError(DomainErrorCode.VALIDATION_ERROR, "CONSUME harus memiliki delta negatif.", "quantityDelta"),
                    )
                }
                if (entry.evidenceStatus == CreditEvidenceStatus.PENDING ||
                    entry.evidenceStatus == CreditEvidenceStatus.REJECTED
                ) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.VALIDATION_ERROR,
                            "Konsumsi kredit dengan status bukti ${entry.evidenceStatus} tidak boleh memotong saldo.",
                            "evidenceStatus",
                        ),
                    )
                }
                if (currentLotBalance.toLong() + entry.quantityDelta.toLong() < 0L) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.CREDIT_INSUFFICIENT,
                            "Konsumsi melebihi saldo lot ${lot.lotId}; saldo tidak boleh negatif.",
                            "quantityDelta",
                        ),
                    )
                }
                DomainResult.Success(Unit)
            }
            CreditLedgerEntryType.EXPIRE -> {
                if (entry.quantityDelta >= 0) {
                    DomainResult.Failure(
                        DomainError(DomainErrorCode.VALIDATION_ERROR, "EXPIRE harus memiliki delta negatif.", "quantityDelta"),
                    )
                } else if (currentLotBalance.toLong() + entry.quantityDelta.toLong() < 0L) {
                    DomainResult.Failure(
                        DomainError(DomainErrorCode.CREDIT_INSUFFICIENT, "Delta EXPIRE membuat saldo negatif.", "quantityDelta"),
                    )
                } else {
                    DomainResult.Success(Unit)
                }
            }
            CreditLedgerEntryType.ADJUSTMENT,
            CreditLedgerEntryType.REVERSAL,
            -> {
                if (currentLotBalance.toLong() + entry.quantityDelta.toLong() < 0L) {
                    DomainResult.Failure(
                        DomainError(DomainErrorCode.CREDIT_INSUFFICIENT, "Mutasi ledger tidak boleh membuat saldo negatif.", "quantityDelta"),
                    )
                } else {
                    DomainResult.Success(Unit)
                }
            }
        }
    }
}

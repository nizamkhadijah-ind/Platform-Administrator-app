package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

interface CreditRepository {
    suspend fun createLot(lot: CreditLot): DomainResult<Unit>
    suspend fun getLotById(id: String): DomainResult<CreditLot?> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLotById belum diimplementasikan."),
        )
    suspend fun getLotByLotId(lotId: String): DomainResult<CreditLot?>
    fun observeAllLots(): Flow<List<CreditLot>>
    suspend fun countLots(): DomainResult<Int>

    suspend fun appendLedgerEntry(entry: CreditLedgerEntry, nowEpochMs: Long): DomainResult<Unit>
    suspend fun getLedgerEntryByEntryId(entryId: String): DomainResult<CreditLedgerEntry?>
    fun observeLedgerByLot(lotIdRef: String): Flow<List<CreditLedgerEntry>>
    suspend fun countLedgerEntries(): DomainResult<Int>

    suspend fun calculateLotBalance(lotId: String): DomainResult<Int>
    suspend fun planFefoConsumption(
        tenantId: String,
        quantityToConsume: Int,
        nowEpochMs: Long,
        isReconciliationFromLaundry: Boolean = false,
    ): DomainResult<CreditAllocationPlan>
}

package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface CreditRepository {
    suspend fun createLot(lot: CreditLot): DomainResult<Unit>
    suspend fun updateLot(lot: CreditLot): DomainResult<Unit> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "updateLot belum diimplementasikan."),
        )
    suspend fun getLotById(id: String): DomainResult<CreditLot?> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLotById belum diimplementasikan."),
        )
    suspend fun getLotByLotId(lotId: String): DomainResult<CreditLot?>
    suspend fun getAllLots(): DomainResult<List<CreditLot>> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getAllLots belum diimplementasikan."),
        )
    suspend fun getLotsByTenant(tenantId: String): DomainResult<List<CreditLot>> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLotsByTenant belum diimplementasikan."),
        )
    fun observeAllLots(): Flow<List<CreditLot>>
    suspend fun countLots(): DomainResult<Int>

    suspend fun appendLedgerEntry(entry: CreditLedgerEntry, nowEpochMs: Long): DomainResult<Unit>
    suspend fun getLedgerEntryById(id: String): DomainResult<CreditLedgerEntry?> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLedgerEntryById belum diimplementasikan."),
        )
    suspend fun getLedgerEntryByEntryId(entryId: String): DomainResult<CreditLedgerEntry?>
    fun observeLedgerByLot(lotIdRef: String): Flow<List<CreditLedgerEntry>>
    suspend fun getLedgerByLot(lotIdRef: String): DomainResult<List<CreditLedgerEntry>> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLedgerByLot belum diimplementasikan."),
        )
    suspend fun getLedgerBySourceReference(sourceReference: String): DomainResult<List<CreditLedgerEntry>> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getLedgerBySourceReference belum diimplementasikan."),
        )
    fun observeAllLedgerEntries(): Flow<List<CreditLedgerEntry>> = emptyFlow()
    suspend fun countLedgerEntries(): DomainResult<Int>

    suspend fun calculateLotBalance(lotId: String): DomainResult<Int>
    suspend fun planFefoConsumption(
        tenantId: String,
        quantityToConsume: Int,
        nowEpochMs: Long,
        isReconciliationFromLaundry: Boolean = false,
    ): DomainResult<CreditAllocationPlan>
}

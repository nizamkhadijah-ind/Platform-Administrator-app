package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.CreditLedgerDao
import com.sumberbarokah.adminapp.data.local.dao.CreditLotDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotBalance
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class CreditRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val creditLotDao: CreditLotDao,
    private val creditLedgerDao: CreditLedgerDao,
) : CreditRepository {

    override suspend fun createLot(lot: CreditLot): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan credit lot") {
            val product = productDao.getByProductId(lot.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(lot.tenantId)?.toDomain()
            val validation = CreditPolicy.validateLotForCreate(lot, product, tenant)
            if (validation is DomainResult.Failure) return validation
            creditLotDao.insert(lot.toEntity())
        }

    override suspend fun updateLot(lot: CreditLot): DomainResult<Unit> =
        runStorageOperation("memperbarui status credit lot") {
            val updatedRows = creditLotDao.update(lot.toEntity())
            if (updatedRows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Credit lot ${lot.lotId} tidak ditemukan.", "id"),
                )
            }
        }

    override suspend fun getLotById(id: String): DomainResult<CreditLot?> =
        runStorageOperation("membaca credit lot") {
            creditLotDao.getById(id)?.toDomain()
        }

    override suspend fun getLotByLotId(lotId: String): DomainResult<CreditLot?> =
        runStorageOperation("membaca credit lot") {
            creditLotDao.getByLotId(lotId)?.toDomain()
        }

    override suspend fun getAllLots(): DomainResult<List<CreditLot>> =
        runStorageOperation("membaca seluruh credit lot") {
            creditLotDao.getAll().map { it.toDomain() }
        }

    override suspend fun getLotsByTenant(tenantId: String): DomainResult<List<CreditLot>> =
        runStorageOperation("membaca credit lot tenant") {
            creditLotDao.getByTenant(tenantId).map { it.toDomain() }
        }

    override fun observeAllLots(): Flow<List<CreditLot>> =
        creditLotDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countLots(): DomainResult<Int> =
        runStorageOperation("menghitung credit lot") { creditLotDao.count() }

    override suspend fun appendLedgerEntry(
        entry: CreditLedgerEntry,
        nowEpochMs: Long,
    ): DomainResult<Unit> = runStorageOperation("mencatat entri credit ledger") {
        val lot = creditLotDao.getById(entry.lotIdRef)?.toDomain()
        val tenant = tenantDao.getByTenantId(entry.tenantId)?.toDomain()
        val existingEntries = lot?.let { target ->
            creditLedgerDao.getByLot(target.id).map { it.toDomain() }
        }.orEmpty()
        val balanceResult = lot?.let { CreditPolicy.calculateLotBalance(it, existingEntries) }
        val currentBalance = when (balanceResult) {
            is DomainResult.Success -> balanceResult.value
            is DomainResult.Failure -> return balanceResult
            null -> 0
        }
        val validation = CreditPolicy.validateLedgerEntry(
            entry = entry,
            lot = lot,
            tenant = tenant,
            currentLotBalance = currentBalance,
            nowEpochMs = nowEpochMs,
        )
        if (validation is DomainResult.Failure) return validation
        creditLedgerDao.insert(entry.toEntity())
    }

    override suspend fun getLedgerEntryById(id: String): DomainResult<CreditLedgerEntry?> =
        runStorageOperation("membaca entri credit ledger") {
            creditLedgerDao.getById(id)?.toDomain()
        }

    override suspend fun getLedgerEntryByEntryId(entryId: String): DomainResult<CreditLedgerEntry?> =
        runStorageOperation("membaca entri credit ledger") {
            creditLedgerDao.getByEntryId(entryId)?.toDomain()
        }

    override fun observeLedgerByLot(lotIdRef: String): Flow<List<CreditLedgerEntry>> =
        creditLedgerDao.observeByLot(lotIdRef).map { entities -> entities.map { it.toDomain() } }

    override suspend fun getLedgerByLot(lotIdRef: String): DomainResult<List<CreditLedgerEntry>> =
        runStorageOperation("membaca histori credit ledger") {
            creditLedgerDao.getByLot(lotIdRef).map { it.toDomain() }
        }

    override suspend fun getLedgerBySourceReference(sourceReference: String): DomainResult<List<CreditLedgerEntry>> =
        runStorageOperation("membaca entri credit ledger berdasarkan referensi") {
            creditLedgerDao.getBySourceReference(sourceReference).map { it.toDomain() }
        }

    override fun observeAllLedgerEntries(): Flow<List<CreditLedgerEntry>> =
        creditLedgerDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countLedgerEntries(): DomainResult<Int> =
        runStorageOperation("menghitung entri credit ledger") { creditLedgerDao.count() }

    override suspend fun calculateLotBalance(lotId: String): DomainResult<Int> =
        runStorageOperation("menghitung saldo credit lot") {
            val lot = creditLotDao.getByLotId(lotId)?.toDomain()
                ?: return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Credit lot $lotId tidak ditemukan.", "lotId"),
                )
            val entries = creditLedgerDao.getByLot(lot.id).map { it.toDomain() }
            return CreditPolicy.calculateLotBalance(lot, entries)
        }

    override suspend fun planFefoConsumption(
        tenantId: String,
        quantityToConsume: Int,
        nowEpochMs: Long,
        isReconciliationFromLaundry: Boolean,
    ): DomainResult<CreditAllocationPlan> = runStorageOperation("menyusun rencana konsumsi kredit FEFO") {
        val tenant = tenantDao.getByTenantId(tenantId)?.toDomain()
            ?: return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant $tenantId tidak ditemukan.", "tenantId"),
            )
        val tenantLots = creditLotDao.getByTenant(tenant.tenantId).map { it.toDomain() }
        val lotsWithBalance = tenantLots.map { lot ->
            val entries = creditLedgerDao.getByLot(lot.id).map { it.toDomain() }
            val balance = when (val result = CreditPolicy.calculateLotBalance(lot, entries)) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure -> return result
            }
            CreditLotBalance(lot = lot, remainingBalance = balance)
        }
        return CreditPolicy.planFefoConsumption(
            tenant = tenant,
            lotsWithBalance = lotsWithBalance,
            quantityToConsume = quantityToConsume,
            nowEpochMs = nowEpochMs,
            isReconciliationFromLaundry = isReconciliationFromLaundry,
        )
    }
}

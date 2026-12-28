package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.usecase.common.TenantValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class TenantRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
) : TenantRepository {

    override suspend fun create(tenant: Tenant): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan tenant") {
            val product = productDao.getByProductId(tenant.productId)?.toDomain()
            val validation = TenantValidator.validateForCreate(tenant, product)
            if (validation is DomainResult.Failure) return validation
            tenantDao.insert(tenant.toEntity())
        }

    override suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean> =
        runStorageOperation("memvalidasi dan menyimpan tenant") {
            val product = productDao.getByProductId(tenant.productId)?.toDomain()
            val validation = TenantValidator.validateForCreate(tenant, product)
            if (validation is DomainResult.Failure) return validation
            tenantDao.insertIgnore(tenant.toEntity()) != -1L
        }

    override suspend fun update(tenant: Tenant): DomainResult<Unit> {
        val result = runStorageOperation("memperbarui tenant") {
            tenantDao.update(tenant.toEntity())
        }
        return when (result) {
            is DomainResult.Failure -> result
            is DomainResult.Success -> if (result.value > 0) {
                DomainResult.Success(Unit)
            } else {
                DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.NOT_FOUND,
                        message = "Tenant tidak ditemukan untuk diperbarui.",
                    ),
                )
            }
        }
    }

    override suspend fun getById(id: String): DomainResult<Tenant?> =
        runStorageOperation("membaca tenant") {
            tenantDao.getById(id)?.toDomain()
        }

    override suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?> =
        runStorageOperation("membaca tenant") {
            tenantDao.getByTenantId(tenantId)?.toDomain()
        }

    override suspend fun getByProductAndTenantId(
        productId: String,
        tenantId: String,
    ): DomainResult<Tenant?> =
        runStorageOperation("membaca tenant berdasarkan produk") {
            tenantDao.getByProductAndTenantId(productId, tenantId)?.toDomain()
        }

    override fun observeById(id: String): Flow<Tenant?> =
        tenantDao.observeById(id).map { it?.toDomain() }

    override fun observeAll(): Flow<List<Tenant>> =
        tenantDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung tenant") { tenantDao.count() }

    override suspend fun getRelatedCounts(tenantId: String): DomainResult<TenantRelatedCounts> =
        runStorageOperation("memeriksa relasi tenant") {
            val counts = tenantDao.getRelatedCounts(tenantId)
            TenantRelatedCounts(
                devicesCount = counts.devicesCount,
                subscriptionsCount = counts.subscriptionsCount,
                paymentsCount = counts.paymentsCount,
                licenseRecordsCount = counts.licenseRecordsCount,
                issuanceRequestsCount = counts.issuanceRequestsCount,
                creditLotsCount = counts.creditLotsCount,
                creditLedgerCount = counts.creditLedgerCount,
            )
        }
}

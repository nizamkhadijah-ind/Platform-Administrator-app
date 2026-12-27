package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Tenant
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

    override suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?> =
        runStorageOperation("membaca tenant") {
            tenantDao.getByTenantId(tenantId)?.toDomain()
        }

    override fun observeAll(): Flow<List<Tenant>> =
        tenantDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung tenant") { tenantDao.count() }
}

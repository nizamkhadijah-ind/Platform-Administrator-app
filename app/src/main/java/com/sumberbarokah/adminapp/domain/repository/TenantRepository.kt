package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import kotlinx.coroutines.flow.Flow

interface TenantRepository {
    suspend fun create(tenant: Tenant): DomainResult<Unit>
    suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean>
    suspend fun update(tenant: Tenant): DomainResult<Unit>
    suspend fun getById(id: String): DomainResult<Tenant?>
    suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?>
    suspend fun getByProductAndTenantId(productId: String, tenantId: String): DomainResult<Tenant?>
    fun observeById(id: String): Flow<Tenant?>
    fun observeAll(): Flow<List<Tenant>>
    suspend fun count(): DomainResult<Int>
    suspend fun getRelatedCounts(tenantId: String): DomainResult<TenantRelatedCounts>
}

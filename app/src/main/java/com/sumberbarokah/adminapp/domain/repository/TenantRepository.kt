package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import kotlinx.coroutines.flow.Flow

interface TenantRepository {
    suspend fun create(tenant: Tenant): DomainResult<Unit>
    suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?>
    fun observeAll(): Flow<List<Tenant>>
    suspend fun count(): DomainResult<Int>
}

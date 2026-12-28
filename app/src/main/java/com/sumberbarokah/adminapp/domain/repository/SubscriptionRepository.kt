package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface SubscriptionRepository {
    suspend fun create(subscription: Subscription): DomainResult<Unit>
    suspend fun update(subscription: Subscription): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "update belum diimplementasikan."))
    suspend fun getById(id: String): DomainResult<Subscription?> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "getById belum diimplementasikan."))
    suspend fun getBySubscriptionId(subscriptionId: String): DomainResult<Subscription?>
    suspend fun getByProductAndTenant(productId: String, tenantId: String): DomainResult<List<Subscription>>
    suspend fun getAll(): DomainResult<List<Subscription>> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "getAll belum diimplementasikan."))
    fun observeById(id: String): Flow<Subscription?> = flowOf(null)
    fun observeAll(): Flow<List<Subscription>>
    suspend fun count(): DomainResult<Int>
}

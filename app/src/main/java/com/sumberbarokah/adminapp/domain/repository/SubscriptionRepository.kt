package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import kotlinx.coroutines.flow.Flow

interface SubscriptionRepository {
    suspend fun create(subscription: Subscription): DomainResult<Unit>
    suspend fun getBySubscriptionId(subscriptionId: String): DomainResult<Subscription?>
    suspend fun getByProductAndTenant(productId: String, tenantId: String): DomainResult<List<Subscription>>
    fun observeAll(): Flow<List<Subscription>>
    suspend fun count(): DomainResult<Int>
}

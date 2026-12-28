package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.PlanDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.SubscriptionDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class SubscriptionRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val planDao: PlanDao,
    private val subscriptionDao: SubscriptionDao,
) : SubscriptionRepository {

    override suspend fun create(subscription: Subscription): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan subscription") {
            val product = productDao.getByProductId(subscription.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(subscription.tenantId)?.toDomain()
            val plan = planDao.getById(subscription.planIdRef)?.toDomain()
            val validation = RelationValidator.validateSubscriptionBinding(subscription, product, tenant, plan)
            if (validation is DomainResult.Failure) return validation
            subscriptionDao.insert(subscription.toEntity())
        }

    override suspend fun update(subscription: Subscription): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan memperbarui subscription") {
            val product = productDao.getByProductId(subscription.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(subscription.tenantId)?.toDomain()
            val plan = planDao.getById(subscription.planIdRef)?.toDomain()
            val validation = RelationValidator.validateSubscriptionBinding(subscription, product, tenant, plan)
            if (validation is DomainResult.Failure) return validation
            val rows = subscriptionDao.update(subscription.toEntity())
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Subscription tidak ditemukan untuk diperbarui.", "id"),
                )
            }
        }

    override suspend fun getById(id: String): DomainResult<Subscription?> =
        runStorageOperation("membaca subscription berdasarkan ID") {
            subscriptionDao.getById(id)?.toDomain()
        }

    override suspend fun getBySubscriptionId(subscriptionId: String): DomainResult<Subscription?> =
        runStorageOperation("membaca subscription") {
            subscriptionDao.getBySubscriptionId(subscriptionId)?.toDomain()
        }

    override suspend fun getByProductAndTenant(
        productId: String,
        tenantId: String,
    ): DomainResult<List<Subscription>> = runStorageOperation("membaca subscription tenant") {
        subscriptionDao.getByProductAndTenant(productId, tenantId).map { it.toDomain() }
    }

    override suspend fun getAll(): DomainResult<List<Subscription>> =
        runStorageOperation("membaca seluruh subscription") {
            subscriptionDao.getAll().map { it.toDomain() }
        }

    override fun observeById(id: String): Flow<Subscription?> =
        subscriptionDao.observeById(id).map { it?.toDomain() }

    override fun observeAll(): Flow<List<Subscription>> =
        subscriptionDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung subscription") { subscriptionDao.count() }
}

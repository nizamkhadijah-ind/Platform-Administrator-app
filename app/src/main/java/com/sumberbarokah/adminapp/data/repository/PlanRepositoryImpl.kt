package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.PlanDao
import com.sumberbarokah.adminapp.data.local.dao.PlanEntitlementDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class PlanRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val planDao: PlanDao,
    private val planEntitlementDao: PlanEntitlementDao,
) : PlanRepository {

    override suspend fun createPlan(plan: Plan): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan paket") {
            val product = productDao.getByProductId(plan.productId)?.toDomain()
            val validation = RelationValidator.validatePlanForProduct(plan, product)
            if (validation is DomainResult.Failure) return validation
            planDao.insert(plan.toEntity())
        }

    override suspend fun getById(id: String): DomainResult<Plan?> =
        runStorageOperation("membaca paket berdasarkan ID") {
            planDao.getById(id)?.toDomain()
        }

    override suspend fun getByPlanId(planId: String): DomainResult<Plan?> =
        runStorageOperation("membaca paket") {
            planDao.getByPlanId(planId)?.toDomain()
        }

    override fun observeAllPlans(): Flow<List<Plan>> =
        planDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countPlans(): DomainResult<Int> =
        runStorageOperation("menghitung paket") { planDao.count() }

    override suspend fun addEntitlement(entitlement: PlanEntitlement): DomainResult<Unit> =
        runStorageOperation("menyimpan entitlement paket") {
            if (entitlement.id.isBlank() ||
                entitlement.planIdRef.isBlank() ||
                entitlement.entitlementKey.isBlank() ||
                entitlement.entitlementValue.isBlank()
            ) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "Seluruh field entitlement wajib diisi."),
                )
            }
            val planExists = planDao.observeAll().first().any { it.id == entitlement.planIdRef }
            if (!planExists) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Paket untuk entitlement tidak ditemukan.", "planIdRef"),
                )
            }
            planEntitlementDao.insert(entitlement.toEntity())
        }

    override suspend fun getEntitlementById(id: String): DomainResult<PlanEntitlement?> =
        runStorageOperation("membaca entitlement paket") {
            planEntitlementDao.getById(id)?.toDomain()
        }

    override suspend fun getEntitlementsByPlan(planIdRef: String): DomainResult<List<PlanEntitlement>> =
        runStorageOperation("membaca daftar entitlement paket") {
            planEntitlementDao.getByPlan(planIdRef).map { it.toDomain() }
        }

    override fun observeEntitlementsByPlan(planIdRef: String): Flow<List<PlanEntitlement>> =
        planEntitlementDao.observeByPlan(planIdRef).map { entities -> entities.map { it.toDomain() } }

    override suspend fun countEntitlements(): DomainResult<Int> =
        runStorageOperation("menghitung entitlement paket") { planEntitlementDao.count() }
}

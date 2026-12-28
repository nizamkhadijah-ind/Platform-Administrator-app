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
import com.sumberbarokah.adminapp.domain.model.PlanRelatedCounts
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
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

    override suspend fun updatePlan(plan: Plan): DomainResult<Unit> =
        runStorageOperation("memperbarui paket") {
            val product = productDao.getByProductId(plan.productId)?.toDomain()
            val validation = RelationValidator.validatePlanForProduct(plan, product)
            if (validation is DomainResult.Failure) return validation
            val rows = planDao.update(plan.toEntity())
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan untuk diperbarui.", "id"),
                )
            }
        }

    override suspend fun deletePlan(id: String): DomainResult<Unit> =
        runStorageOperation("menghapus paket yang belum digunakan") {
            val counts = planDao.getRelatedCounts(id)
            if (counts.subscriptionsCount > 0 || counts.licenseRecordsCount > 0) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Paket sudah memiliki histori subscription atau lisensi sehingga tidak dapat dihapus. Nonaktifkan paket saja.",
                        "id",
                    ),
                )
            }
            val rows = planDao.deleteById(id)
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Paket tidak ditemukan untuk dihapus.", "id"),
                )
            }
        }

    override suspend fun getById(id: String): DomainResult<Plan?> =
        runStorageOperation("membaca paket berdasarkan ID") {
            planDao.getById(id)?.toDomain()
        }

    override suspend fun getByPlanId(planId: String): DomainResult<Plan?> =
        runStorageOperation("membaca paket") {
            planDao.getByPlanId(planId)?.toDomain()
        }

    override suspend fun getByProduct(productId: String): DomainResult<List<Plan>> =
        runStorageOperation("membaca paket per produk") {
            planDao.getByProduct(productId).map { it.toDomain() }
        }

    override fun observePlanById(id: String): Flow<Plan?> =
        planDao.observeById(id).map { it?.toDomain() }

    override fun observeAllPlans(): Flow<List<Plan>> =
        planDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countPlans(): DomainResult<Int> =
        runStorageOperation("menghitung paket") { planDao.count() }

    override suspend fun getRelatedCounts(planIdRef: String): DomainResult<PlanRelatedCounts> =
        runStorageOperation("memeriksa relasi paket") {
            val tuple = planDao.getRelatedCounts(planIdRef)
            PlanRelatedCounts(
                subscriptionsCount = tuple.subscriptionsCount,
                licenseRecordsCount = tuple.licenseRecordsCount,
                entitlementsCount = tuple.entitlementsCount,
            )
        }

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
            val planExists = planDao.getById(entitlement.planIdRef) != null
            if (!planExists) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Paket untuk entitlement tidak ditemukan.", "planIdRef"),
                )
            }
            planEntitlementDao.insert(entitlement.toEntity())
        }

    override suspend fun updateEntitlement(entitlement: PlanEntitlement): DomainResult<Unit> =
        runStorageOperation("memperbarui entitlement paket") {
            if (entitlement.id.isBlank() ||
                entitlement.planIdRef.isBlank() ||
                entitlement.entitlementKey.isBlank() ||
                entitlement.entitlementValue.isBlank()
            ) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "Seluruh field entitlement wajib diisi."),
                )
            }
            val rows = planEntitlementDao.update(entitlement.toEntity())
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Entitlement tidak ditemukan untuk diperbarui.", "id"),
                )
            }
        }

    override suspend fun deleteEntitlement(id: String): DomainResult<Unit> =
        runStorageOperation("menghapus entitlement paket") {
            val rows = planEntitlementDao.deleteById(id)
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Entitlement tidak ditemukan untuk dihapus.", "id"),
                )
            }
        }

    override suspend fun deleteEntitlementsByPlan(planIdRef: String): DomainResult<Unit> =
        runStorageOperation("menghapus seluruh entitlement paket belum digunakan") {
            planEntitlementDao.deleteByPlan(planIdRef)
            Unit
        }

    override suspend fun getEntitlementById(id: String): DomainResult<PlanEntitlement?> =
        runStorageOperation("membaca entitlement paket") {
            planEntitlementDao.getById(id)?.toDomain()
        }

    override suspend fun getEntitlementByPlanAndKey(
        planIdRef: String,
        entitlementKey: String,
    ): DomainResult<PlanEntitlement?> =
        runStorageOperation("membaca entitlement berdasarkan key") {
            planEntitlementDao.getByPlanAndKey(planIdRef, entitlementKey)?.toDomain()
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

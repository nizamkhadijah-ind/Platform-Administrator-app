package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanRelatedCounts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface PlanRepository {
    suspend fun createPlan(plan: Plan): DomainResult<Unit>
    suspend fun updatePlan(plan: Plan): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "updatePlan belum diimplementasikan."))
    suspend fun deletePlan(id: String): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "deletePlan belum diimplementasikan."))
    suspend fun getById(id: String): DomainResult<Plan?>
    suspend fun getByPlanId(planId: String): DomainResult<Plan?>
    suspend fun getByProduct(productId: String): DomainResult<List<Plan>> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "getByProduct belum diimplementasikan."))
    fun observePlanById(id: String): Flow<Plan?> = flowOf(null)
    fun observeAllPlans(): Flow<List<Plan>>
    suspend fun countPlans(): DomainResult<Int>
    suspend fun getRelatedCounts(planIdRef: String): DomainResult<PlanRelatedCounts> =
        DomainResult.Success(PlanRelatedCounts())

    suspend fun addEntitlement(entitlement: PlanEntitlement): DomainResult<Unit>
    suspend fun updateEntitlement(entitlement: PlanEntitlement): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "updateEntitlement belum diimplementasikan."))
    suspend fun deleteEntitlement(id: String): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "deleteEntitlement belum diimplementasikan."))
    suspend fun deleteEntitlementsByPlan(planIdRef: String): DomainResult<Unit> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "deleteEntitlementsByPlan belum diimplementasikan."))
    suspend fun getEntitlementById(id: String): DomainResult<PlanEntitlement?>
    suspend fun getEntitlementByPlanAndKey(
        planIdRef: String,
        entitlementKey: String,
    ): DomainResult<PlanEntitlement?> =
        DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "getEntitlementByPlanAndKey belum diimplementasikan."))
    suspend fun getEntitlementsByPlan(planIdRef: String): DomainResult<List<PlanEntitlement>>
    fun observeEntitlementsByPlan(planIdRef: String): Flow<List<PlanEntitlement>>
    suspend fun countEntitlements(): DomainResult<Int>
}

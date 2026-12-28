package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import kotlinx.coroutines.flow.Flow

interface PlanRepository {
    suspend fun createPlan(plan: Plan): DomainResult<Unit>
    suspend fun getById(id: String): DomainResult<Plan?>
    suspend fun getByPlanId(planId: String): DomainResult<Plan?>
    fun observeAllPlans(): Flow<List<Plan>>
    suspend fun countPlans(): DomainResult<Int>

    suspend fun addEntitlement(entitlement: PlanEntitlement): DomainResult<Unit>
    suspend fun getEntitlementById(id: String): DomainResult<PlanEntitlement?>
    suspend fun getEntitlementsByPlan(planIdRef: String): DomainResult<List<PlanEntitlement>>
    fun observeEntitlementsByPlan(planIdRef: String): Flow<List<PlanEntitlement>>
    suspend fun countEntitlements(): DomainResult<Int>
}

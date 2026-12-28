package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanEntitlementDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PlanEntitlementEntity)

    @Query("SELECT * FROM plan_entitlements WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlanEntitlementEntity?

    @Query("SELECT * FROM plan_entitlements WHERE plan_id_ref = :planIdRef ORDER BY entitlement_key ASC")
    suspend fun getByPlan(planIdRef: String): List<PlanEntitlementEntity>

    @Query("SELECT * FROM plan_entitlements WHERE plan_id_ref = :planIdRef ORDER BY entitlement_key ASC")
    fun observeByPlan(planIdRef: String): Flow<List<PlanEntitlementEntity>>

    @Query("SELECT COUNT(*) FROM plan_entitlements")
    suspend fun count(): Int
}

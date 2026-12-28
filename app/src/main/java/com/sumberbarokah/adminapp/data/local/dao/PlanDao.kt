package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PlanEntity)

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlanEntity?

    @Query("SELECT * FROM plans WHERE plan_id = :planId LIMIT 1")
    suspend fun getByPlanId(planId: String): PlanEntity?

    @Query("SELECT * FROM plans ORDER BY created_at DESC")
    fun observeAll(): Flow<List<PlanEntity>>

    @Query("SELECT COUNT(*) FROM plans")
    suspend fun count(): Int
}

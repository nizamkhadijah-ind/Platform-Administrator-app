package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import kotlinx.coroutines.flow.Flow

data class PlanRelatedCountsTuple(
    val subscriptionsCount: Int,
    val licenseRecordsCount: Int,
    val entitlementsCount: Int,
)

@Dao
interface PlanDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PlanEntity)

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(entity: PlanEntity): Int

    @Query("DELETE FROM plans WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlanEntity?

    @Query("SELECT * FROM plans WHERE plan_id = :planId LIMIT 1")
    suspend fun getByPlanId(planId: String): PlanEntity?

    @Query("SELECT * FROM plans WHERE product_id = :productId ORDER BY created_at DESC")
    suspend fun getByProduct(productId: String): List<PlanEntity>

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<PlanEntity?>

    @Query("SELECT * FROM plans ORDER BY created_at DESC")
    fun observeAll(): Flow<List<PlanEntity>>

    @Query("SELECT COUNT(*) FROM plans")
    suspend fun count(): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM subscriptions WHERE plan_id_ref = :planIdRef) AS subscriptionsCount,
            (SELECT COUNT(*) FROM license_records WHERE plan_id_ref = :planIdRef) AS licenseRecordsCount,
            (SELECT COUNT(*) FROM plan_entitlements WHERE plan_id_ref = :planIdRef) AS entitlementsCount
        """,
    )
    suspend fun getRelatedCounts(planIdRef: String): PlanRelatedCountsTuple
}

package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SubscriptionEntity)

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(entity: SubscriptionEntity): Int

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions WHERE subscription_id = :subscriptionId LIMIT 1")
    suspend fun getBySubscriptionId(subscriptionId: String): SubscriptionEntity?

    @Query(
        "SELECT * FROM subscriptions WHERE product_id = :productId AND tenant_id = :tenantId ORDER BY valid_until DESC",
    )
    suspend fun getByProductAndTenant(productId: String, tenantId: String): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions ORDER BY created_at DESC")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<SubscriptionEntity?>

    @Query("SELECT * FROM subscriptions ORDER BY created_at DESC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT COUNT(*) FROM subscriptions")
    suspend fun count(): Int

    @Query("SELECT status, COUNT(*) AS count FROM subscriptions GROUP BY status")
    suspend fun countGroupedByStatus(): List<SubscriptionStatusCountTuple>
}

data class SubscriptionStatusCountTuple(
    val status: com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus,
    val count: Int,
)

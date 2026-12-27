package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SubscriptionEntity)

    @Query("SELECT * FROM subscriptions WHERE subscription_id = :subscriptionId LIMIT 1")
    suspend fun getBySubscriptionId(subscriptionId: String): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions ORDER BY created_at DESC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT COUNT(*) FROM subscriptions")
    suspend fun count(): Int
}

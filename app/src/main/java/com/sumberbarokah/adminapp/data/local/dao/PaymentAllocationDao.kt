package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentAllocationDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PaymentAllocationEntity)

    @Query("SELECT * FROM payment_allocations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PaymentAllocationEntity?

    @Query("SELECT * FROM payment_allocations WHERE payment_id_ref = :paymentIdRef ORDER BY created_at ASC")
    fun observeByPayment(paymentIdRef: String): Flow<List<PaymentAllocationEntity>>

    @Query("SELECT * FROM payment_allocations WHERE payment_id_ref = :paymentIdRef ORDER BY created_at ASC")
    suspend fun getByPayment(paymentIdRef: String): List<PaymentAllocationEntity>

    @Query(
        "SELECT * FROM payment_allocations " +
            "WHERE target_type = :targetType AND target_id = :targetId ORDER BY created_at ASC",
    )
    suspend fun getByTarget(
        targetType: PaymentAllocationTargetType,
        targetId: String,
    ): List<PaymentAllocationEntity>

    @Query("SELECT COALESCE(SUM(allocated_amount), 0) FROM payment_allocations WHERE payment_id_ref = :paymentIdRef")
    suspend fun getAllocatedTotalForPayment(paymentIdRef: String): Long

    @Query("SELECT COUNT(*) FROM payment_allocations")
    suspend fun count(): Int
}

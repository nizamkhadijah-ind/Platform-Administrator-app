package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PaymentEntity)

    @Query("SELECT * FROM payments WHERE payment_id = :paymentId LIMIT 1")
    suspend fun getByPaymentId(paymentId: String): PaymentEntity?

    @Query("SELECT * FROM payments ORDER BY created_at DESC")
    fun observeAll(): Flow<List<PaymentEntity>>

    @Query("SELECT COUNT(*) FROM payments")
    suspend fun count(): Int
}

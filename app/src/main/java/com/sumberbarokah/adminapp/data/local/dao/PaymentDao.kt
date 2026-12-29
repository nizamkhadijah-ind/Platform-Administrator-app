package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PaymentEntity)

    @Update
    suspend fun update(entity: PaymentEntity): Int

    @Query("SELECT * FROM payments WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PaymentEntity?

    @Query("SELECT * FROM payments WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<PaymentEntity?>

    @Query("SELECT * FROM payments WHERE payment_id = :paymentId LIMIT 1")
    suspend fun getByPaymentId(paymentId: String): PaymentEntity?

    @Query("SELECT * FROM payments ORDER BY created_at DESC")
    fun observeAll(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments ORDER BY created_at DESC")
    suspend fun getAll(): List<PaymentEntity>

    @Query("SELECT COUNT(*) FROM payments")
    suspend fun count(): Int

    @Query("SELECT status, COUNT(*) AS count FROM payments GROUP BY status")
    suspend fun countGroupedByStatus(): List<PaymentStatusCountTuple>
}

data class PaymentStatusCountTuple(
    val status: com.sumberbarokah.adminapp.data.local.entity.PaymentStatus,
    val count: Int,
)

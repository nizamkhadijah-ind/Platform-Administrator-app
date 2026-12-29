package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CreditLotDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CreditLotEntity)

    @Update
    suspend fun update(entity: CreditLotEntity): Int

    @Query("SELECT * FROM credit_lots WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CreditLotEntity?

    @Query("SELECT * FROM credit_lots WHERE lot_id = :lotId LIMIT 1")
    suspend fun getByLotId(lotId: String): CreditLotEntity?

    @Query("SELECT * FROM credit_lots WHERE tenant_id = :tenantId ORDER BY expires_at ASC, received_at ASC, id ASC")
    suspend fun getByTenant(tenantId: String): List<CreditLotEntity>

    @Query("SELECT * FROM credit_lots ORDER BY expires_at ASC, received_at ASC, id ASC")
    suspend fun getAll(): List<CreditLotEntity>

    @Query("SELECT * FROM credit_lots ORDER BY expires_at ASC, received_at ASC, id ASC")
    fun observeAll(): Flow<List<CreditLotEntity>>

    @Query("SELECT COUNT(*) FROM credit_lots")
    suspend fun count(): Int

    @Query("SELECT status, COUNT(*) AS count FROM credit_lots GROUP BY status")
    suspend fun countGroupedByStatus(): List<CreditLotStatusCountTuple>
}

data class CreditLotStatusCountTuple(
    val status: com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus,
    val count: Int,
)

package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CreditLedgerDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CreditLedgerEntity)

    @Query("SELECT * FROM credit_ledger WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CreditLedgerEntity?

    @Query("SELECT * FROM credit_ledger WHERE entry_id = :entryId LIMIT 1")
    suspend fun getByEntryId(entryId: String): CreditLedgerEntity?

    @Query("SELECT * FROM credit_ledger WHERE lot_id_ref = :lotIdRef ORDER BY occurred_at ASC, created_at ASC, id ASC")
    fun observeByLot(lotIdRef: String): Flow<List<CreditLedgerEntity>>

    @Query("SELECT * FROM credit_ledger WHERE lot_id_ref = :lotIdRef ORDER BY occurred_at ASC, created_at ASC, id ASC")
    suspend fun getByLot(lotIdRef: String): List<CreditLedgerEntity>

    @Query("SELECT * FROM credit_ledger WHERE source_reference = :sourceReference ORDER BY occurred_at ASC, created_at ASC, id ASC")
    suspend fun getBySourceReference(sourceReference: String): List<CreditLedgerEntity>

    @Query("SELECT * FROM credit_ledger ORDER BY occurred_at DESC, created_at DESC, id DESC")
    fun observeAll(): Flow<List<CreditLedgerEntity>>

    @Query("SELECT COUNT(*) FROM credit_ledger")
    suspend fun count(): Int
}

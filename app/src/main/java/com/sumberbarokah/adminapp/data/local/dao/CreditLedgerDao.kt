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

    @Query("SELECT * FROM credit_ledger WHERE entry_id = :entryId LIMIT 1")
    suspend fun getByEntryId(entryId: String): CreditLedgerEntity?

    @Query("SELECT * FROM credit_ledger WHERE lot_id_ref = :lotIdRef ORDER BY occurred_at ASC")
    fun observeByLot(lotIdRef: String): Flow<List<CreditLedgerEntity>>

    @Query("SELECT COUNT(*) FROM credit_ledger")
    suspend fun count(): Int
}

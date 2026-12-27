package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.BackupRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupRecordDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BackupRecordEntity)

    @Query("SELECT * FROM backup_records WHERE backup_id = :backupId LIMIT 1")
    suspend fun getByBackupId(backupId: String): BackupRecordEntity?

    @Query("SELECT * FROM backup_records ORDER BY created_at DESC")
    fun observeAll(): Flow<List<BackupRecordEntity>>

    @Query("SELECT COUNT(*) FROM backup_records")
    suspend fun count(): Int
}

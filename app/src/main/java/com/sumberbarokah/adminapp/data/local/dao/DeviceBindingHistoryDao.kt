package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceBindingHistoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DeviceBindingHistoryEntity)

    @Query("SELECT * FROM device_binding_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DeviceBindingHistoryEntity?

    @Query("SELECT * FROM device_binding_history ORDER BY occurred_at DESC")
    fun observeAll(): Flow<List<DeviceBindingHistoryEntity>>

    @Query("SELECT COUNT(*) FROM device_binding_history")
    suspend fun count(): Int
}

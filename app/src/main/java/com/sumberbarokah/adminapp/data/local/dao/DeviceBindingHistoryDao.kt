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

    @Query(
        """
        SELECT * FROM device_binding_history
        WHERE device_id_ref = :deviceIdRef OR related_device_id_ref = :deviceIdRef
        ORDER BY occurred_at DESC, id DESC
        """,
    )
    suspend fun getByDeviceRef(deviceIdRef: String): List<DeviceBindingHistoryEntity>

    @Query(
        """
        SELECT * FROM device_binding_history
        WHERE device_id_ref = :deviceIdRef OR related_device_id_ref = :deviceIdRef
        ORDER BY occurred_at DESC, id DESC
        """,
    )
    fun observeByDeviceRef(deviceIdRef: String): Flow<List<DeviceBindingHistoryEntity>>

    @Query("SELECT * FROM device_binding_history ORDER BY occurred_at DESC")
    fun observeAll(): Flow<List<DeviceBindingHistoryEntity>>

    @Query("SELECT COUNT(*) FROM device_binding_history")
    suspend fun count(): Int

    @Query(
        """
        SELECT COUNT(*) FROM device_binding_history
        WHERE related_device_id_ref = :deviceIdRef AND device_id_ref != :deviceIdRef
        """,
    )
    suspend fun countIncomingRelatedReferences(deviceIdRef: String): Int

    @Query("DELETE FROM device_binding_history WHERE device_id_ref = :deviceIdRef")
    suspend fun deleteByDeviceIdRef(deviceIdRef: String): Int
}

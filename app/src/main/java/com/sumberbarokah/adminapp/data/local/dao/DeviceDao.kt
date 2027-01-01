package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DeviceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: DeviceEntity): Long

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(entity: DeviceEntity): Int

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DeviceEntity?

    @Query(
        "SELECT * FROM devices WHERE product_id = :productId AND tenant_id = :tenantId AND device_id = :deviceId LIMIT 1",
    )
    suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE device_id = :deviceId ORDER BY created_at DESC")
    suspend fun getAllByDeviceId(deviceId: String): List<DeviceEntity>

    @Query(
        "SELECT * FROM devices WHERE product_id = :productId AND tenant_id = :tenantId ORDER BY created_at DESC",
    )
    suspend fun getByTenant(productId: String, tenantId: String): List<DeviceEntity>

    @Query(
        "SELECT COUNT(*) FROM devices WHERE product_id = :productId AND tenant_id = :tenantId AND status = :status",
    )
    suspend fun countByBindingAndStatus(productId: String, tenantId: String, status: DeviceStatus): Int

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<DeviceEntity?>

    @Query("SELECT * FROM devices ORDER BY created_at DESC")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT COUNT(*) FROM devices")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM devices WHERE status = :status")
    suspend fun countByStatus(status: DeviceStatus): Int

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteById(id: String): Int
}

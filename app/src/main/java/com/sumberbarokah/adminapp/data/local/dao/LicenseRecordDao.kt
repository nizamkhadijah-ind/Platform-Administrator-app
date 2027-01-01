package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface LicenseRecordDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: LicenseRecordEntity)

    @Query("UPDATE license_records SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: LicenseStatus): Int

    @Query("SELECT * FROM license_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LicenseRecordEntity?

    @Query("SELECT * FROM license_records WHERE license_id = :licenseId LIMIT 1")
    suspend fun getByLicenseId(licenseId: String): LicenseRecordEntity?

    @Query(
        "SELECT * FROM license_records WHERE tenant_id = :tenantId " +
            "ORDER BY issued_at DESC, license_sequence DESC",
    )
    suspend fun getByTenant(tenantId: String): List<LicenseRecordEntity>

    @Query(
        "SELECT * FROM license_records WHERE tenant_id = :tenantId AND device_id_ref = :deviceIdRef " +
            "ORDER BY issued_at DESC, license_sequence DESC",
    )
    suspend fun getByTenantAndDevice(tenantId: String, deviceIdRef: String): List<LicenseRecordEntity>

    @Query(
        "SELECT * FROM license_records WHERE tenant_id = :tenantId " +
            "ORDER BY issued_at DESC, license_sequence DESC",
    )
    fun observeByTenant(tenantId: String): Flow<List<LicenseRecordEntity>>

    @Query(
        "SELECT * FROM license_records WHERE tenant_id = :tenantId AND device_id_ref = :deviceIdRef " +
            "ORDER BY issued_at DESC, license_sequence DESC",
    )
    fun observeByTenantAndDevice(tenantId: String, deviceIdRef: String): Flow<List<LicenseRecordEntity>>

    @Query(
        "SELECT MAX(license_sequence) FROM license_records " +
            "WHERE product_id = :productId AND tenant_id = :tenantId AND device_id_ref = :deviceIdRef",
    )
    suspend fun getMaxSequenceForBinding(
        productId: String,
        tenantId: String,
        deviceIdRef: String,
    ): Long?

    @Query("SELECT * FROM license_records ORDER BY issued_at DESC, license_sequence DESC")
    fun observeAll(): Flow<List<LicenseRecordEntity>>

    @Query("SELECT COUNT(*) FROM license_records")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM license_records WHERE device_id_ref = :deviceIdRef")
    suspend fun countByDeviceIdRef(deviceIdRef: String): Int

    @Query("SELECT status, COUNT(*) AS count FROM license_records GROUP BY status")
    suspend fun countGroupedByStatus(): List<LicenseStatusCountTuple>
}

data class LicenseStatusCountTuple(
    val status: LicenseStatus,
    val count: Int,
)
